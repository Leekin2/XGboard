package io.github.leekin2.xgboard;

import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.Region;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.inputmethodservice.InputMethodService;
import android.os.Build;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOverlay;
import android.view.ViewParent;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import io.github.leekin2.xgboard.visual.GlassVisualRuntime;
import io.github.leekin2.xgboard.xiaomi.XiaomiArcMenu;
import io.github.leekin2.xgboard.xiaomi.XiaomiBarEngine;
import io.github.leekin2.xgboard.xiaomi.XiaomiEngineConfig;
import io.github.leekin2.xgboard.xiaomi.XiaomiGlassHelper;
import io.github.leekin2.xgboard.xiaomi.XiaomiHyperMaterial;
import io.github.libxposed.api.XposedInterface;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Slims HyperOS's bottom bar under the keyboard to the chosen height (30-55dp, 36dp default),
 * keeps it capsule-free and transparent over {@link XiaomiHyperMaterial}'s single-piece backdrop
 * when bar glass is active, protects the bar against white-toast / vivid-button color sampling
 * glitches, and stabilizes insets/padding across chat apps and landscape mode.
 */
public final class CompactBar implements View.OnLayoutChangeListener {
    /** Top margin for bottom bar buttons & badges in stock (non-slim) 55dp mode (matches v1.1). */
    private static final int STOCK_ICON_TOP_DP = 6;
    /** A keyboard in its place is taller than this, bottom bar included; the small voice bar is not. */
    private static final float SMALL_VOICE_BAR_MAX_DP = 160.0f;
    /** A top inset below every screen: the keyboard takes no room. */
    private static final int NO_ROOM_TOP_INSET = 1_000_000;
    /** How far the cursor slider is drawn above the bar's top edge. */
    private static final int LIFT_DP = 12;
    private static final String PHRASE = "com.miui.phrase";
    private static final String INPUT_VIEW_CLASS =
            "com.google.android.libraries.inputmethod.inputview.InputView";
    private static final String[] BUTTONS = {"input_bottom_button_left", "input_bottom_button_right"};
    private static final String[] SCALED = {
            "red_point_left", "red_point_right", "mec_logo",
            "input_bottom_seek_bar", "guide_rec_img", "guide_cir_img"
    };

    private static final int TAG_ORIG_MARGIN = 0x7e0a11b5;
    private static final int TAG_ORIG_HEIGHT = 0x7e0a11b6;
    private static final int CLIP_TAG = 0x7e0b5a10;
    private static final int LIFT_TAG = 0x7e0b5a11;
    private static final int OVERLAY_PAD_KEY = 0x7e0b5a12;
    private static final int INPUT_MIN_KEY = 0x7e0b5a13;
    private static final int PILL_ACTIVE_KEY = 0x7e0b5a14;
    private static final int WRAPPER_BG_TAG = 0x7e0b5a16;
    private static final int RECHECK_TAG = 0x7e0b5a18;
    private static final int TAG_LAST_USER_PAD = 0x7e0b5a19;

    private static final Map<ViewGroup, CompactBar> ATTACHED = new WeakHashMap<>();
    private static volatile WeakReference<View> liveBar = new WeakReference<>(null);
    private static volatile WeakReference<View> liveInputView = new WeakReference<>(null);
    private static volatile boolean compactDefault = true;
    private static final Map<View, Boolean> CLIPPED = new WeakHashMap<>();
    private static final AtomicBoolean REFRESH_POSTED = new AtomicBoolean(false);
    private static final int[] SCRATCH_LOC = new int[2];
    private static final Rect SCRATCH_RECT = new Rect();

    /** Matches ThemeData's @mg_base colours exactly so the bar blends seamlessly with the keyboard. */
    private static final int THEME_DARK = 0xFF202329;
    private static final int THEME_LIGHT = 0xFFF3F5F8;

    private boolean layoutUpdatePosted;

    private static View resolveLiveBar() {
        View bar = liveBar.get();
        if (bar != null && bar.isAttachedToWindow()) {
            return bar;
        }
        try {
            View fallback = XiaomiBarEngine.getLiveBottomView();
            if (fallback != null && fallback.isAttachedToWindow()) {
                liveBar = new WeakReference<>(fallback);
                return fallback;
            }
        } catch (Throwable ignored) { }
        return bar;
    }

    /** True when the HyperOS bottom bar is attached, visible, and laid out (used by GboardExtras). */
    public static boolean isBottomBarActive() {
        View bar = resolveLiveBar();
        return bar != null && bar.isAttachedToWindow() && bar.isShown() && bar.getHeight() > 0;
    }

    /** Independent opt-in toggle: removes the unresizable dead zone caused by a bottom display cutout. */
    private static boolean bottomCutoutOff() {
        try {
            return Prefs.isEffectiveEnabled(GlassPrefs.get(), Prefs.REMOVE_BOTTOM_CUTOUT, null);
        } catch (Throwable t) {
            return false;
        }
    }

    /** Current live HyperOS bottom bar height in pixels, or {@code 0} when unavailable. */
    public static int getLiveBarHeightPx() {
        View bar = resolveLiveBar();
        if (bar != null && bar.isAttachedToWindow() && bar.isShown()) {
            int h = bar.getHeight();
            if (h > 0) return h;
        }
        return 0;
    }

    /**
     * Forces an IME window traversal so {@code onComputeInsets} updates {@code touchableRegion}
     * immediately when a behind-bar popup opens or dismisses.
     */
    public static void requestImeInsetsRefresh() {
        View bar = resolveLiveBar();
        if (bar == null || !bar.isAttachedToWindow()) return;
        Runnable task = () -> {
            View live = resolveLiveBar();
            if (live == null || !live.isAttachedToWindow()) return;
            View root = live.getRootView();
            if (root != null) {
                root.requestLayout();
            } else {
                live.requestLayout();
            }
        };
        View root = bar.getRootView();
        if (bar.isInLayout() || (root != null && root.isInLayout())
                || android.os.Looper.myLooper() != android.os.Looper.getMainLooper()) {
            bar.post(task);
        } else {
            task.run();
        }
    }

    /** Immediately refreshes bar glass transparency on the main thread (used by popup/backdrop transitions). */
    public static void refreshBarNow() {
        View bar = resolveLiveBar();
        if (bar != null && bar.isAttachedToWindow()) {
            if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
                bar.invalidate();
            } else {
                bar.postInvalidate();
            }
        }
        refreshBar();
    }

    /**
     * Ultra-fast zero-allocation PreDraw guard invoked by {@link XiaomiHyperMaterial} when its own
     * PreDraw listener has already confirmed the backdrop is actively covering the bottom bar.
     */
    public static void ensureBarTransparentPreDrawFromBackdrop() {
        View bar = resolveLiveBar();
        if (bar == null || !bar.isAttachedToWindow() || !bar.isShown()) return;
        enforceBarTransparentPreDraw(bar);
    }

    /**
     * Ultra-fast zero-allocation PreDraw guard invoked while the single-piece backdrop covers the
     * bottom bar. Strips any opaque background HyperOS paints directly onto {@code input_bottom_view}
     * or its wrapper (e.g. when the Clipboard panel opens) BEFORE the frame hits the screen.
     */
    public static void ensureBarTransparentPreDraw() {
        View bar = resolveLiveBar();
        if (bar == null || !bar.isAttachedToWindow() || !bar.isShown()) return;
        if (!XiaomiHyperMaterial.isCoveringBar(bar) && !XiaomiGlassHelper.isPopupBehindBarActive()) return;
        enforceBarTransparentPreDraw(bar);
    }

    private static void enforceBarTransparentPreDraw(View bar) {
        Drawable bg = bar.getBackground();
        if (!(bg instanceof MiGlassBarMarker) || bar.getBackgroundTintList() != null
                || hasOpaqueWrapperBackground(bar)) {
            if (bar.getBackgroundTintList() != null) {
                bar.setBackgroundTintList(null);
            }
            clearWrapperBackgrounds(bar);
            Object root = viewRoot(bar);
            if (root != null) {
                boolean night = resolveAuthoritativeDark(bar);
                int fallbackColor = night ? THEME_DARK : THEME_LIGHT;
                if (!(bg instanceof MiGlassBarMarker)) {
                    bar.setBackground(new MiGlassBarMarker(fallbackColor, root));
                }
            }
            refreshBar();
        }
    }

    /** Hooks the HyperOS plugin loader to reach the bar manager inside the keyboard process. */
    static final class Hooks {
        private final XGboardModule module;
        private final XposedInterface xposed;
        private final boolean compact;

        Hooks(XGboardModule module, boolean compact) {
            this.module = module;
            this.xposed = module;
            this.compact = compact;
        }

        Hooks(XposedInterface xposed, boolean compact) {
            this.module = xposed instanceof XGboardModule m ? m : null;
            this.xposed = xposed;
            this.compact = compact;
        }

        private void doHook(Method method, XposedInterface.Hooker hooker) {
            if (module != null) {
                module.hook(method, hooker);
            } else if (xposed != null) {
                method.setAccessible(true);
                xposed.hook(method)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept(hooker);
            }
        }

        private void logInfo(String msg) {
            if (module != null) {
                module.info(msg);
            } else {
                Log.i(XGboardModule.TAG, msg);
                if (xposed != null) {
                    try { xposed.log(Log.INFO, XGboardModule.TAG, msg); } catch (Throwable ignored) { }
                }
            }
        }

        private void logError(String msg, Throwable t) {
            if (module != null) {
                module.error(msg, t);
            } else {
                Log.e(XGboardModule.TAG, msg, t);
                if (xposed != null) {
                    try { xposed.log(Log.ERROR, XGboardModule.TAG, msg + ": " + t); } catch (Throwable ignored) { }
                }
            }
        }

        void install(ClassLoader loader) throws Exception {
            DeviceCapabilities caps = DeviceCapabilities.of(null);
            if (!caps.supportsCompactBar) {
                logInfo("bottom bar skipped: unsupported on this device (" + caps.summary() + ")");
                return;
            }
            compactDefault = compact;
            ensurePrefsWatcher();
            SharedPreferences prefs = GlassPrefs.get();
            boolean compactNow = Prefs.isSlimBar(prefs, caps);
            boolean barGlassNow = Prefs.isEffectiveEnabled(prefs, Prefs.GLASS, caps)
                    && Prefs.isEffectiveEnabled(prefs, Prefs.BAR_GLASS, caps);
            try {
                XiaomiBarEngine.notifyCompactBar(compactNow);
                XiaomiBarEngine.notifyBarGlass(barGlassNow);
            } catch (Throwable ignored) { }

            Class<?> injector = Class.forName(
                    "android.inputmethodservice.InputMethodServiceInjector", false, loader);
            for (Method m : injector.getDeclaredMethods()) {
                if (!m.getName().equals("addMiuiBottomView")) continue;
                Class<?>[] types = m.getParameterTypes();
                int index = -1;
                for (int i = 0; i < types.length; i++) {
                    if (ViewGroup.class.isAssignableFrom(types[i])) index = i;
                }
                if (index < 0) continue;
                final int areaIndex = index;
                doHook(m, chain -> {
                    Object result = chain.proceed();
                    try {
                        if (chain.getArg(areaIndex) instanceof ViewGroup area) attach(area);
                    } catch (Throwable failure) {
                        logError("bottom bar skipped", failure);
                    }
                    return result;
                });
            }
            hookTabletLandscape(injector);
            hookBarRecolor(injector);
            hookManagerRecolor(loader);
            hookInputViewNavPadding(loader);
            if (Prefs.isEffectiveEnabled(prefs, Prefs.REMOVE_BOTTOM_CUTOUT, caps)) {
                hookDisplayCutoutBottom();
            }
            hookBarIconCopies();
            hookPopups();
            logInfo("bottom bar hooks ready");
        }

        private void hookInputViewNavPadding(ClassLoader loader) {
            try {
                Class<?> inputView = Class.forName(INPUT_VIEW_CLASS, false, loader);
                boolean hookedSpecificPadding = false;
                for (String name : new String[]{"setPadding", "setPaddingRelative"}) {
                    Method m = findNonFrameworkMethod(inputView, name, int.class, int.class, int.class, int.class);
                    if (m == null) continue;
                    hookedSpecificPadding = true;
                    doHook(m, chain -> {
                        if (chain.getThisObject() instanceof View v && inputView.isInstance(v)) {
                            liveInputView = new WeakReference<>(v);
                            if (chain.getArg(3) instanceof Integer bottom) {
                                View bar = resolveLiveBar();
                                if (bar != null && bar.isAttachedToWindow() && bar.isShown()) {
                                    float density = v.getResources().getDisplayMetrics().density;
                                    if (isTabletTaskbarActive(v, density)
                                            || isFloatingOrPhysicalKeyboard(v, density)) {
                                        return chain.proceed();
                                    }
                                    int want = desiredBottomPadding(density);
                                    int limit = navPaddingLimit(v, density);
                                    int lastWritten = v.getTag(TAG_LAST_USER_PAD) instanceof Integer lp ? lp : -1;
                                    boolean tracked = lastWritten > 0 && bottom == lastWritten;
                                    if (bottom == want && want > 0) {
                                        v.setTag(TAG_LAST_USER_PAD, want);
                                    } else if ((bottom > 0 && (bottom <= limit || tracked))
                                            || (bottom == 0 && want > 0)) {
                                        v.setTag(TAG_LAST_USER_PAD, want > 0 ? want : null);
                                        Object[] args = chain.getArgs().toArray();
                                        args[3] = want;
                                        return chain.proceed(args);
                                    }
                                }
                            }
                        }
                        return chain.proceed();
                    });
                }
                if (!hookedSpecificPadding) {
                    // InputView inherits android.view.View.setPadding; avoid a global View.setPadding hook
                    // by guarding directly on InputView's own declared onMeasure / onApplyWindowInsets.
                    Method onMeasure = findNonFrameworkMethod(inputView, "onMeasure", int.class, int.class);
                    if (onMeasure != null) {
                        doHook(onMeasure, chain -> {
                            if (chain.getThisObject() instanceof View v && inputView.isInstance(v)) {
                                liveInputView = new WeakReference<>(v);
                                applyInputViewPaddingIfNeeded(v);
                            }
                            return chain.proceed();
                        });
                    }
                    Method onInsets = findNonFrameworkMethod(inputView, "onApplyWindowInsets", WindowInsets.class);
                    if (onInsets != null) {
                        doHook(onInsets, chain -> {
                            Object r = chain.proceed();
                            if (chain.getThisObject() instanceof View v && inputView.isInstance(v)) {
                                liveInputView = new WeakReference<>(v);
                                applyInputViewPaddingIfNeeded(v);
                            }
                            return r;
                        });
                    }
                }
            } catch (Throwable failure) {
                logError("input view nav padding guard unavailable", failure);
            }
        }

        private static Method findNonFrameworkMethod(Class<?> cls, String name, Class<?>... params) {
            for (Class<?> c = cls; c != null; c = c.getSuperclass()) {
                String pkg = c.getName();
                if (pkg.startsWith("android.") || pkg.startsWith("java.")) {
                    return null;
                }
                try {
                    Method m = c.getDeclaredMethod(name, params);
                    if (!m.isSynthetic() && !m.isBridge()) {
                        return m;
                    }
                } catch (NoSuchMethodException ignored) { }
            }
            return null;
        }

        private static void applyInputViewPaddingIfNeeded(View v) {
            View bar = resolveLiveBar();
            if (bar == null || !bar.isAttachedToWindow() || !bar.isShown()) return;
            int want = computeTargetInputViewPadding(v);
            if (want >= 0 && v.getPaddingBottom() != want) {
                v.setTag(TAG_LAST_USER_PAD, want > 0 ? want : null);
                v.setPadding(v.getPaddingLeft(), v.getPaddingTop(), v.getPaddingRight(), want);
            }
        }

        private static int navBottomInset(View v) {
            if (v == null) return -1;
            try {
                WindowInsets wi = v.getRootWindowInsets();
                if (wi == null) return -1;
                return wi.getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars()).bottom;
            } catch (Throwable ignored) {
                return -1;
            }
        }

        private static int navPaddingLimit(View v, float density) {
            int nav = navBottomInset(v);
            int base = nav > 0 ? nav : Math.round(64f * density);
            return base + Math.round(8f * density);
        }

        private static int desiredBottomPadding(float density) {
            int dp;
            try { dp = Prefs.effectiveInt(GlassPrefs.get(), Prefs.BOTTOM_PADDING); }
            catch (Throwable t) { dp = 0; }
            return dp > 0 ? Math.round(dp * density) : 0;
        }

        /**
         * On Android 15+, Gboard (KeyboardPaddings) with auto_edge_to_edge_keyboard subtracts
         * navBarHeight from Display.getCutout().getSafeInsetBottom() to size keyboard_bottom_frame.
         * When a foldable or punch-hole device is rotated 180 degrees so the cutout sits at the
         * bottom, Gboard adds an extra unresizable gap (e.g. 140px) above HyperOS's bottom bar.
         * Return a copied DisplayCutout with zeroed bottom safe inset and bottom bounding rect from
         * Display.getCutout() and WindowInsets.getDisplayCutout() (zeroing the backing fields
         * bypasses ART inlining of getSafeInsetBottom()), while preserving top/left/right cutouts
         * and keeping edge-to-edge enabled.
         * Do not hook getSafeInsetBottom() directly, or the check below would short-circuit.
         */
        private static android.view.DisplayCutout stripBottomCutout(android.view.DisplayCutout orig) {
            if (orig == null) return null;
            int bottom = orig.getSafeInsetBottom();
            Rect bottomRect = orig.getBoundingRectBottom();
            if (bottom <= 0 && (bottomRect == null || bottomRect.isEmpty())) return orig;
            android.graphics.Insets safe = android.graphics.Insets.of(
                    orig.getSafeInsetLeft(), orig.getSafeInsetTop(), orig.getSafeInsetRight(), 0);
            return new android.view.DisplayCutout(
                    safe,
                    orig.getBoundingRectLeft(),
                    orig.getBoundingRectTop(),
                    orig.getBoundingRectRight(),
                    new Rect(),
                    orig.getWaterfallInsets());
        }

        private void hookDisplayCutoutBottom() {
            int hooked = 0;
            try {
                Method m = android.view.Display.class.getDeclaredMethod("getCutout");
                doHook(m, chain -> {
                    Object res = chain.proceed();
                    if (bottomCutoutOff() && res instanceof android.view.DisplayCutout dc) {
                        return stripBottomCutout(dc);
                    }
                    return res;
                });
                hooked++;
            } catch (Throwable failure) {
                logError("Display.getCutout guard unavailable", failure);
            }
            try {
                Method m = WindowInsets.class.getDeclaredMethod("getDisplayCutout");
                doHook(m, chain -> {
                    Object res = chain.proceed();
                    if (bottomCutoutOff() && res instanceof android.view.DisplayCutout dc) {
                        return stripBottomCutout(dc);
                    }
                    return res;
                });
                hooked++;
            } catch (Throwable failure) {
                logError("WindowInsets.getDisplayCutout guard unavailable", failure);
            }
            logInfo("display cutout bottom guard ready hooks=" + hooked);
        }

        /**
         * Blocks pixel-sampled vivid or white-toast color glitches (e.g. incognito/password voice
         * toast turning a dark bottom bar pure white with dark icons) before HyperOS applies them.
         */
        private void hookBarRecolor(Class<?> injector) {
            for (Method m : injector.getDeclaredMethods()) {
                if (!m.getName().equals("customizeBottomViewColor") || m.getReturnType() != void.class) continue;
                try {
                    doHook(m, chain -> {
                        if (shouldRejectColorUpdate(chain.getArgs())) {
                            refreshBar();
                            try { XiaomiBarEngine.refreshBarState(); } catch (Throwable ignored) { }
                            return null;
                        }
                        Object result = chain.proceed();
                        refreshBar();
                        return result;
                    });
                } catch (Throwable failure) {
                    logError("bar recolour watch unavailable", failure);
                }
            }
        }

        private void hookManagerRecolor(ClassLoader loader) {
            try {
                Class<?> modules = Class.forName("android.inputmethodservice.InputMethodModuleManager");
                Method load = modules.getDeclaredMethod("loadDex", ClassLoader.class, String.class);
                Set<ClassLoader> done = Collections.synchronizedSet(
                        Collections.newSetFromMap(new WeakHashMap<>()));
                tryHookLoadedManager(modules, loader, done);
                doHook(load, chain -> {
                    Object result = chain.proceed();
                    try {
                        if (result instanceof ClassLoader resCl) {
                            hookBottomManager(resCl, done);
                        }
                        if (!chain.getArgs().isEmpty() && chain.getArg(0) instanceof ClassLoader argCl) {
                            hookBottomManager(argCl, done);
                        }
                    } catch (Throwable failure) {
                        logError("bar manager recolour watch unavailable", failure);
                    }
                    return result;
                });
            } catch (Throwable failure) {
                logError("bar manager recolour watch unavailable", failure);
            }
        }

        private void tryHookLoadedManager(Class<?> modules, ClassLoader loader, Set<ClassLoader> done) {
            try { hookBottomManager(loader, done); } catch (Throwable ignored) { }
            try {
                ClassLoader tccl = Thread.currentThread().getContextClassLoader();
                if (tccl != null && tccl != loader) {
                    hookBottomManager(tccl, done);
                }
            } catch (Throwable ignored) { }
            try {
                for (Field f : modules.getDeclaredFields()) {
                    if (!Modifier.isStatic(f.getModifiers())) continue;
                    f.setAccessible(true);
                    Object v = f.get(null);
                    if (v instanceof ClassLoader cl) {
                        try { hookBottomManager(cl, done); } catch (Throwable ignored) { }
                    } else if (v instanceof Map<?, ?> map) {
                        for (Object val : map.values()) {
                            if (val instanceof ClassLoader cl) {
                                try { hookBottomManager(cl, done); } catch (Throwable ignored) { }
                            }
                        }
                    }
                }
            } catch (Throwable ignored) { }
        }

        private void hookBottomManager(ClassLoader cl, Set<ClassLoader> done) throws ClassNotFoundException {
            if (cl == null) return;
            Class<?> mgr = Class.forName("com.miui.inputmethod.InputMethodBottomManager", false, cl);
            if (!done.add(mgr.getClassLoader())) return;
            int hookedColor = 0, hookedInsets = 0;
            for (Method m : mgr.getDeclaredMethods()) {
                if (m.getName().equals("setBottomColor") && m.getReturnType() == void.class) {
                    doHook(m, c -> {
                        if (shouldRejectColorUpdate(c.getArgs())) {
                            refreshBar();
                            try { XiaomiBarEngine.refreshBarState(); } catch (Throwable ignored) { }
                            return null;
                        }
                        Object r = c.proceed();
                        refreshBar();
                        return r;
                    });
                    hookedColor++;
                } else if (m.getName().equals("afterComputeInsets") && m.getParameterCount() == 1
                        && m.getParameterTypes()[0] == InputMethodService.Insets.class) {
                    doHook(m, c -> {
                        if (!(c.getArg(0) instanceof InputMethodService.Insets insets)) {
                            return c.proceed();
                        }
                        boolean behindBar = XiaomiGlassHelper.isPopupBehindBarActive();
                        boolean smallVoiceBar = !behindBar && isSmallVoiceBar(mgr, insets);
                        boolean floating = !behindBar && !smallVoiceBar && isFloatingKeyboard(mgr, insets);
                        if (floating) {
                            return c.proceed();
                        }
                        int saved = insets.contentTopInsets;
                        // HyperOS hides its bar when the keyboard takes no room. The small voice bar
                        // still asks for a little, and the bar would cover its lower edge.
                        insets.contentTopInsets = smallVoiceBar ? NO_ROOM_TOP_INSET : 0;
                        try {
                            Object r = c.proceed();
                            if (behindBar) {
                                if (!restrictTouchableToBottomBar(insets)) {
                                    ensureBarTouchable(insets, false);
                                }
                            } else {
                                ensureBarTouchable(insets, false);
                            }
                            return r;
                        } finally {
                            insets.contentTopInsets = saved;
                        }
                    });
                    hookedInsets++;
                }
            }
            logInfo("bottom manager hooks ready: color=" + hookedColor + ", insets=" + hookedInsets);
        }

        /**
         * While a full-height {@code TYPE_APPLICATION_MEDIA_OVERLAY} popup ({@code mSubLayer = -1})
         * renders behind {@code sBottomView}, shrinks the IME window's touchable region to ONLY the
         * bottom bar strip so all taps/scrolls above {@code barTop} pass straight through to the
         * clipboard popup while bottom bar icon taps and long-press menus stay handled directly.
         */
        private static boolean restrictTouchableToBottomBar(InputMethodService.Insets insets) {
            if (insets == null || insets.touchableRegion == null) return false;
            View bar = resolveLiveBar();
            if (bar == null || !bar.isAttachedToWindow() || !bar.isShown()) return false;
            int w = bar.getWidth();
            int h = bar.getHeight();
            if (w <= 0 || h <= 0) return false;
            try {
                bar.getLocationInWindow(SCRATCH_LOC);
                int barTop = SCRATCH_LOC[1];
                if (barTop <= 0) return false;
                View rootView = bar.getRootView();
                int windowW = rootView != null && rootView.getWidth() > 0
                        ? rootView.getWidth()
                        : bar.getResources().getDisplayMetrics().widthPixels;
                int windowH = rootView != null && rootView.getHeight() > 0
                        ? rootView.getHeight()
                        : bar.getResources().getDisplayMetrics().heightPixels;
                int left = 0;
                int top = barTop;
                int right = Math.max(w, windowW);
                int bottom = Math.max(top + h, windowH);
                if (right > left && bottom > top) {
                    insets.touchableInsets = InputMethodService.Insets.TOUCHABLE_INSETS_REGION;
                    insets.touchableRegion.set(left, top, right, bottom);
                    return true;
                }
            } catch (Throwable ignored) { }
            return false;
        }

        /** Safely expands touchableRegion across the visible docked bottom bar (exact height). */
        private static void ensureBarTouchable(InputMethodService.Insets insets, boolean floating) {
            if (floating || insets == null
                    || insets.touchableInsets != InputMethodService.Insets.TOUCHABLE_INSETS_REGION
                    || insets.touchableRegion == null) {
                return;
            }
            View bar = resolveLiveBar();
            if (bar == null || !bar.isAttachedToWindow() || !bar.isShown()) {
                return;
            }
            int w = bar.getWidth();
            int h = bar.getHeight();
            if (w <= 0 || h <= 0) return;
            try {
                bar.getLocationInWindow(SCRATCH_LOC);
                int barTop = SCRATCH_LOC[1];
                if (barTop <= 0) return;
                View rootView = bar.getRootView();
                int windowW = rootView != null && rootView.getWidth() > 0
                        ? rootView.getWidth()
                        : bar.getResources().getDisplayMetrics().widthPixels;
                int left = 0;
                int top = barTop;
                int right = Math.max(w, windowW);
                int bottom = top + h;
                if (right > left && bottom > top) {
                    insets.touchableRegion.op(left, top, right, bottom, Region.Op.UNION);
                }
            } catch (Throwable ignored) { }
        }

        private static volatile Field bottomHelperField;
        private static volatile Field bottomImsField;

        private static InputMethodService serviceOf(Class<?> mgr) throws ReflectiveOperationException {
            Field hf = bottomHelperField;
            if (hf == null || hf.getDeclaringClass() != mgr) {
                hf = mgr.getDeclaredField("sBottomViewHelper");
                hf.setAccessible(true);
                bottomHelperField = hf;
            }
            Object helper = hf.get(null);
            if (helper == null) return null;
            Field imsField = bottomImsField;
            if (imsField == null || imsField.getDeclaringClass() != helper.getClass()) {
                imsField = helper.getClass().getDeclaredField("mInputMethodService");
                imsField.setAccessible(true);
                bottomImsField = imsField;
            }
            return imsField.get(helper) instanceof InputMethodService ims ? ims : null;
        }

        private static boolean isSmallVoiceBar(Class<?> mgr, InputMethodService.Insets insets) {
            try {
                InputMethodService ims = serviceOf(mgr);
                Window window = ims != null && ims.getWindow() != null ? ims.getWindow().getWindow() : null;
                View root = window != null ? window.peekDecorView() : null;
                if (root == null || root.getHeight() <= 0) return false;
                float density = ims.getResources().getDisplayMetrics().density;
                return root.getHeight() - insets.contentTopInsets <= SMALL_VOICE_BAR_MAX_DP * density
                        && GlassVisualRuntime.isMinimizedBarVisible(root);
            } catch (Throwable ignored) {
                return false;
            }
        }

        private static boolean isFloatingKeyboard(Class<?> mgr, InputMethodService.Insets insets) {
            if (insets.touchableInsets != InputMethodService.Insets.TOUCHABLE_INSETS_REGION
                    || insets.touchableRegion == null) {
                return false;
            }
            if (!insets.touchableRegion.getBounds(SCRATCH_RECT)) return false;
            int tbW = SCRATCH_RECT.width();
            int tbH = SCRATCH_RECT.height();
            int tbBottom = SCRATCH_RECT.bottom;
            if (tbW <= 0 || tbH <= 0) return false;
            try {
                InputMethodService ims = serviceOf(mgr);
                if (ims == null) return false;
                DisplayMetrics dm = ims.getResources().getDisplayMetrics();
                View bar = resolveLiveBar();
                View rootView = bar != null ? bar.getRootView() : null;
                int hostW = rootView != null && rootView.getWidth() > 0 ? rootView.getWidth() : dm.widthPixels;
                int hostH = rootView != null && rootView.getHeight() > 0 ? rootView.getHeight() : dm.heightPixels;
                int navInset = bar != null ? Math.max(0, navBottomInset(bar)) : 0;
                int bottomThreshold = navInset + Math.round(60.0f * dm.density);
                return hostW > 0 && hostH > 0
                        && tbW < hostW - 40
                        && tbBottom < hostH - bottomThreshold;
            } catch (Throwable ignored) {
                return false;
            }
        }

        private static boolean shouldRejectColorUpdate(List<Object> args) {
            if (args == null) return false;
            SharedPreferences prefs = GlassPrefs.get();
            boolean glassOn = prefs.getBoolean(Prefs.GLASS, true);
            boolean barGlassOn = glassOn && prefs.getBoolean(Prefs.BAR_GLASS, true);
            boolean glassTheme = prefs.getBoolean(Prefs.GLASS_THEME, true);
            boolean dark = resolveAuthoritativeDark(resolveLiveBar());

            // Only swallow setBottomColor completely when XiaomiBarEngine is installed to repaint icons;
            // when KASHI_BAR=false, let HyperOS update bar icon polarity and re-apply MiGlassBarMarker after.
            if (barGlassOn && KashiBridge.isXiaomiBarInstalled()) {
                return true;
            }
            for (Object a : args) {
                if (!(a instanceof Integer i)) continue;
                int c = i;
                if ((c >>> 24) >= 0x80) {
                    // Reject white/bright toast samples over dark keyboards even when bar glass is off.
                    if (dark && (Color.luminance(c | 0xFF000000) > 0.5f || !matchesTheme(c, true))) {
                        return true;
                    }
                    if ((glassOn || glassTheme) && (vivid(c) || !matchesTheme(c, dark))) {
                        return true;
                    }
                    return false;
                }
            }
            return false;
        }

        private void hookBarIconCopies() {
            try {
                Method add = ViewOverlay.class.getDeclaredMethod("add", Drawable.class);
                doHook(add, chain -> {
                    Object d = chain.getArg(0);
                    if (d != null && d.getClass().getName().endsWith("OfficialBarIcons")) return null;
                    return chain.proceed();
                });
            } catch (Throwable failure) {
                logError("bar icon copy fix unavailable", failure);
            }
        }

        private void hookTabletLandscape(Class<?> injector) {
            try {
                Method m = injector.getDeclaredMethod("getModuleContext", android.content.Context.class);
                doHook(m, chain -> {
                    Object result = chain.proceed();
                    try {
                        if (result instanceof android.content.Context ctx) {
                            DeviceCapabilities caps = DeviceCapabilities.of(ctx);
                            if (!caps.supportsCompactBar
                                    || (!KashiBridge.enabled(GlassPrefs.get(), ctx)
                                            && !KashiBridge.isClipFixFullscreenUnlockEnabled(caps))) {
                                return result;
                            }
                            Configuration c = ctx.getResources().getConfiguration();
                            if (c.orientation == Configuration.ORIENTATION_LANDSCAPE) {
                                Configuration portrait = new Configuration(c);
                                portrait.orientation = Configuration.ORIENTATION_PORTRAIT;
                                return ctx.createConfigurationContext(portrait);
                            }
                        }
                    } catch (Throwable failure) {
                        logError("tablet bar skipped", failure);
                    }
                    return result;
                });
            } catch (Throwable failure) {
                logError("tablet bar unavailable", failure);
            }
        }

        private void hookPopups() {
            for (Method m : PopupWindow.class.getDeclaredMethods()) {
                String n = m.getName();
                if (!n.equals("showAtLocation") && !n.equals("showAsDropDown")) continue;
                doHook(m, chain -> {
                    Object result = chain.proceed();
                    try {
                        if (chain.getThisObject() instanceof PopupWindow popup) watch(popup);
                    } catch (Throwable ignored) { }
                    return result;
                });
            }
        }
    }

    // ---- Popup Overlap Watching ----

    private static final long[] RECHECK_MS = {150, 450, 1100};

    static void watch(PopupWindow popup) {
        View content = popup.getContentView();
        if (content == null) return;
        View root = content.getRootView();
        if (XiaomiArcMenu.isArcMenuRoot(root)) return;
        synchronized (CLIPPED) {
            if (!CLIPPED.containsKey(root)) {
                CLIPPED.put(root, Boolean.FALSE);
                root.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> check(v));
                root.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                    @Override public void onViewAttachedToWindow(View v) { check(v); }
                    @Override public void onViewDetachedFromWindow(View v) {
                        cancelRechecks(v);
                        synchronized (CLIPPED) { CLIPPED.put(v, Boolean.FALSE); }
                        if (!popupOverBar()) {
                            panelColor = null;
                        }
                        refreshBar();
                    }
                });
            }
        }
        cancelRechecks(root);
        Runnable[] tasks = new Runnable[RECHECK_MS.length + 1];
        tasks[0] = () -> check(root);
        root.post(tasks[0]);
        for (int i = 0; i < RECHECK_MS.length; i++) {
            Runnable r = () -> check(root);
            tasks[i + 1] = r;
            root.postDelayed(r, RECHECK_MS[i]);
        }
        root.setTag(RECHECK_TAG, tasks);
        check(root);
    }

    private static void cancelRechecks(View root) {
        if (root == null) return;
        if (root.getTag(RECHECK_TAG) instanceof Runnable[] prev) {
            for (Runnable r : prev) {
                if (r != null) root.removeCallbacks(r);
            }
            root.setTag(RECHECK_TAG, null);
        }
    }

    /** Marks whether this popup currently covers the bar, then repaints the bar accordingly. */
    private static void check(View root) {
        if (root == null) return;
        if (XiaomiArcMenu.isArcMenuRoot(root)) return;
        View bar = resolveLiveBar();
        if (XiaomiGlassHelper.isBehindBarPopupRoot(root)) {
            clip(root, -1);
            lift(root, 0);
            Boolean was;
            synchronized (CLIPPED) { was = CLIPPED.put(root, Boolean.FALSE); }
            boolean repaint = Boolean.TRUE.equals(was);
            if (!popupOverBar() && panelColor != null) {
                panelColor = null;
                repaint = true;
            }
            if (!repaint && bar != null && bar.isAttachedToWindow()
                    && (!(bar.getBackground() instanceof MiGlassBarMarker)
                            || bar.getBackgroundTintList() != null
                            || hasOpaqueWrapperBackground(bar))) {
                repaint = true;
            }
            if (repaint) refreshBar();
            return;
        }
        boolean covers = false;
        int visible = 0;
        if (bar != null && bar.isAttachedToWindow() && bar.isShown()
                && root.isAttachedToWindow() && root.isShown() && root.getHeight() > 0) {
            bar.getLocationOnScreen(SCRATCH_LOC);
            int barTop = SCRATCH_LOC[1];
            root.getLocationOnScreen(SCRATCH_LOC);
            int rootTop = SCRATCH_LOC[1];
            covers = rootTop < barTop && rootTop + root.getHeight() > barTop + 1;
            visible = barTop - rootTop;
        }
        clip(root, covers ? visible : -1);
        boolean sharedHyper = bar != null && KashiBridge.isXiaomiBarInstalled()
                && XiaomiGlassHelper.isManagedPopupRoot(root)
                && XiaomiHyperMaterial.isCoveringBar(bar);
        boolean glassy = covers && (sharedHyper || glassPanel(root));
        Integer color = covers && !glassy ? panelColor(root) : null;
        lift(root, (covers && !sharedHyper && glassPanel(root)) ? root.getHeight() - visible : 0);
        Boolean was;
        synchronized (CLIPPED) { was = CLIPPED.put(root, covers); }
        boolean repaint = !Boolean.valueOf(covers).equals(was);
        if (covers && !Objects.equals(panelColor, color)) {
            panelColor = color;
            repaint = true;
        } else if (!covers && !popupOverBar() && panelColor != null) {
            panelColor = null;
            repaint = true;
        }
        if (covers && !repaint && bar != null && sharedHyper
                && (!(bar.getBackground() instanceof MiGlassBarMarker)
                        || bar.getBackgroundTintList() != null
                        || hasOpaqueWrapperBackground(bar))) {
            repaint = true;
        }
        if (repaint) refreshBar();
    }

    private static void lift(View root, int px) {
        if (!(root instanceof ViewGroup g) || g.getChildCount() == 0) return;
        View content = g.getChildAt(0);
        if (!(content.getLayoutParams() instanceof ViewGroup.MarginLayoutParams lp)) return;
        Object saved = content.getTag(LIFT_TAG);
        if (px <= 0 && saved == null) return;
        int base = saved instanceof Integer i ? i : lp.bottomMargin;
        int want = base + Math.max(0, px);
        if (px <= 0) content.setTag(LIFT_TAG, null);
        else content.setTag(LIFT_TAG, base);
        if (lp.bottomMargin != want) {
            if (root.isInLayout() || content.isInLayout()) {
                final int target = want;
                content.post(() -> {
                    if (content.getLayoutParams() instanceof ViewGroup.MarginLayoutParams cur
                            && cur.bottomMargin != target) {
                        cur.bottomMargin = target;
                        content.setLayoutParams(cur);
                    }
                });
            } else {
                lp.bottomMargin = want;
                content.setLayoutParams(lp);
            }
        }
    }

    private static void clip(View root, int height) {
        if (height > 0) {
            Rect r = root.getClipBounds();
            if (r == null || r.top != 0 || r.left != 0 || r.right != root.getWidth() || r.bottom != height) {
                root.setClipBounds(new Rect(0, 0, root.getWidth(), height));
            }
            root.setTag(CLIP_TAG, Boolean.TRUE);
        } else if (root.getTag(CLIP_TAG) != null) {
            root.setTag(CLIP_TAG, null);
            root.setClipBounds(null);
        }
    }

    private static volatile Integer panelColor;

    private static boolean glassPanel(View root) {
        if (!(root instanceof ViewGroup g) || g.getChildCount() == 0) return false;
        if (!(g.getChildAt(0).getBackground() instanceof LayerDrawable layers)) return false;
        for (int i = 0; i < layers.getNumberOfLayers(); i++) {
            Drawable d = layers.getDrawable(i);
            String n = d == null ? "" : d.getClass().getName();
            if (n.endsWith("TopEdgeHighlight") || n.contains("BlurDrawable")) return true;
        }
        return false;
    }

    private static Integer panelColor(View root) {
        View v = root;
        for (int depth = 0; depth < 5 && v != null; depth++) {
            Integer shown = shownColor(v.getBackground());
            if (shown != null) return shown;
            v = v instanceof ViewGroup g && g.getChildCount() > 0 ? g.getChildAt(0) : null;
        }
        return null;
    }

    private static final int SAMPLE = 16;
    private static final Bitmap PIXELS =
            Bitmap.createBitmap(SAMPLE, SAMPLE, Bitmap.Config.ARGB_8888);
    private static final Canvas PIXEL_CANVAS = new Canvas(PIXELS);

    private static Integer shownColor(Drawable bg) {
        if (!(bg instanceof ColorDrawable) && !(bg instanceof GradientDrawable)) return null;
        try {
            Drawable.ConstantState state = bg.getConstantState();
            Drawable copy = state == null ? null : state.newDrawable();
            if (copy == null) return null;
            copy.setBounds(0, 0, SAMPLE, SAMPLE);
            synchronized (PIXELS) {
                PIXELS.eraseColor(0);
                copy.draw(PIXEL_CANVAS);
                int c = PIXELS.getPixel(SAMPLE / 2, SAMPLE / 2);
                return (c >>> 24) == 0xff ? c : null;
            }
        } catch (Throwable t) {
            return null;
        }
    }

    private static boolean popupOverBar() {
        synchronized (CLIPPED) {
            for (Map.Entry<View, Boolean> e : CLIPPED.entrySet()) {
                if (Boolean.TRUE.equals(e.getValue()) && e.getKey().isAttachedToWindow()) return true;
            }
        }
        return false;
    }

    private static void refreshBar() {
        View bar = resolveLiveBar();
        if (bar == null || !bar.isAttachedToWindow()) return;
        if (!REFRESH_POSTED.compareAndSet(false, true)) return;
        bar.post(() -> {
            REFRESH_POSTED.set(false);
            View cur = resolveLiveBar();
            if (cur != null && cur.isAttachedToWindow()) {
                try { glass(cur); } catch (Throwable ignored) { }
            }
        });
    }

    // ---- Bar Slimming & Layout ----

    static void attach(ViewGroup area) {
        CompactBar bar;
        synchronized (ATTACHED) {
            bar = ATTACHED.get(area);
            if (bar == null) {
                bar = new CompactBar();
                ATTACHED.put(area, bar);
                area.addOnLayoutChangeListener(bar);
            }
        }
        bar.apply(area);
    }

    @Override
    public void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
        if (l == ol && t == ot && r == or && b == ob
                && lastCompactNotified != -1
                && v.getHeight() > 0) {
            View bar = liveBar.get();
            if (bar != null && bar.isAttachedToWindow() && bar.isShown()) {
                return;
            }
        }
        if (v instanceof ViewGroup area) apply(area);
    }

    private static volatile int lastCompactNotified = -1;

    private static boolean isSlimBarNow(DeviceCapabilities caps) {
        SharedPreferences prefs = GlassPrefs.get();
        return caps.supportsCompactBar
                && prefs.getBoolean(Prefs.COMPACT_BAR, compactDefault)
                && Prefs.effectiveInt(prefs, Prefs.COMPACT_BAR_DP) < Prefs.MAX_COMPACT_BAR_DP;
    }

    /** Idempotent & layout-safe: defers LayoutParams writes when called during layout traversal. */
    void apply(ViewGroup area) {
        if (area.getChildCount() == 0) return;
        View root = area.getChildAt(0);
        Resources res = root.getResources();
        float density = res.getDisplayMetrics().density;
        String pkg = root.getContext().getPackageName();
        int stock = dimen(res, pkg, "input_bottom_height");
        if (stock <= 0) {
            pkg = PHRASE;
            stock = dimen(res, pkg, "input_bottom_height");
        }
        DeviceCapabilities caps = DeviceCapabilities.of(root.getContext());
        boolean compactNow = isSlimBarNow(caps);
        int compactFlag = compactNow ? 1 : 0;
        if (lastCompactNotified != compactFlag) {
            lastCompactNotified = compactFlag;
            try { XiaomiBarEngine.notifyCompactBar(compactNow); } catch (Throwable ignored) { }
        }

        if (stock > 0) {
            if (area.isInLayout() || root.isInLayout()) {
                if (!layoutUpdatePosted) {
                    layoutUpdatePosted = true;
                    final String resolvedPkg = pkg;
                    final int resolvedStock = stock;
                    area.post(() -> {
                        layoutUpdatePosted = false;
                        if (area.isAttachedToWindow() && area.getChildCount() > 0) {
                            DeviceCapabilities liveCaps = DeviceCapabilities.of(area.getContext());
                            boolean liveCompact = isSlimBarNow(liveCaps);
                            int liveFlag = liveCompact ? 1 : 0;
                            if (lastCompactNotified != liveFlag) {
                                lastCompactNotified = liveFlag;
                                try { XiaomiBarEngine.notifyCompactBar(liveCompact); } catch (Throwable ignored) { }
                            }
                            applyBarDimensions(area, area.getChildAt(0), res, resolvedPkg,
                                    resolvedStock, density, liveCompact);
                        }
                    });
                }
            } else {
                applyBarDimensions(area, root, res, pkg, stock, density, compactNow);
            }
        }

        keepOverlaysAboveBar(area);
        View bar = find(root, res, pkg, "input_bottom_view");
        if (bar != null) liveBar = new WeakReference<>(bar);
        syncInputViewPadding(area);
        glass(bar);
    }

    /**
     * Trims any leaked nav-bar bottom padding that Gboard applied to {@code InputView} before the
     * HyperOS bottom bar attached or became visible, and syncs live {@link Prefs#BOTTOM_PADDING}.
     */
    private static void syncInputViewPadding(ViewGroup area) {
        View bar = resolveLiveBar();
        if (bar == null || !bar.isAttachedToWindow() || !bar.isShown()) return;
        View inputView = resolveInputView(area);
        if (inputView == null || !inputView.isAttachedToWindow()) return;
        int want = computeTargetInputViewPadding(inputView);
        if (want < 0) return;

        if (inputView.isInLayout() || (area != null && area.isInLayout())) {
            inputView.post(() -> {
                View liveB = resolveLiveBar();
                if (liveB == null || !liveB.isAttachedToWindow() || !liveB.isShown()
                        || !inputView.isAttachedToWindow()) {
                    return;
                }
                int deferredWant = computeTargetInputViewPadding(inputView);
                if (deferredWant >= 0) {
                    inputView.setTag(TAG_LAST_USER_PAD, deferredWant > 0 ? deferredWant : null);
                    inputView.setPadding(inputView.getPaddingLeft(), inputView.getPaddingTop(),
                            inputView.getPaddingRight(), deferredWant);
                }
            });
        } else {
            inputView.setTag(TAG_LAST_USER_PAD, want > 0 ? want : null);
            inputView.setPadding(inputView.getPaddingLeft(), inputView.getPaddingTop(),
                    inputView.getPaddingRight(), want);
        }
    }

    /**
     * Returns the new bottom padding to apply to {@code inputView}, or {@code -1} if no change
     * is needed or the current padding belongs to an unrelated Gboard offset above {@code limit}.
     */
    private static int computeTargetInputViewPadding(View inputView) {
        float density = inputView.getResources().getDisplayMetrics().density;
        if (isTabletTaskbarActive(inputView, density)
                || isFloatingOrPhysicalKeyboard(inputView, density)) {
            return -1;
        }
        int want = Hooks.desiredBottomPadding(density);
        int limit = Hooks.navPaddingLimit(inputView, density);
        int cur = inputView.getPaddingBottom();
        int lastWritten = inputView.getTag(TAG_LAST_USER_PAD) instanceof Integer lp ? lp : -1;
        boolean tracked = lastWritten > 0 && cur == lastWritten;
        if (cur == want && want > 0 && lastWritten != want) {
            inputView.setTag(TAG_LAST_USER_PAD, want);
        }
        boolean needsTrim = cur > want && (cur <= limit || tracked);
        boolean needsGrow = want > 0 && cur < want && (cur <= limit || tracked);
        return (needsTrim || needsGrow) ? want : -1;
    }

    private static boolean isFloatingOrPhysicalKeyboard(View inputView, float density) {
        if (inputView == null) return false;
        try {
            if (XiaomiHyperMaterial.isFloatingKeyboardActive()) {
                return true;
            }
            Configuration cfg = inputView.getResources().getConfiguration();
            int h = inputView.getHeight();
            if (cfg != null && cfg.hardKeyboardHidden == Configuration.HARDKEYBOARDHIDDEN_NO
                    && h > 0 && h < Math.round(120.0f * density)) {
                return true;
            }
            View floating = findVisibleFloatingKeyboardArea(inputView, 0);
            if (floating != null) {
                View root = inputView.getRootView();
                int rootW = root != null && root.getWidth() > 0
                        ? root.getWidth()
                        : inputView.getResources().getDisplayMetrics().widthPixels;
                int rootH = root != null && root.getHeight() > 0
                        ? root.getHeight()
                        : inputView.getResources().getDisplayMetrics().heightPixels;
                if (rootW > 0 && floating.getWidth() > 0 && floating.getWidth() < rootW * 0.85f) {
                    floating.getLocationInWindow(SCRATCH_LOC);
                    int fBottom = SCRATCH_LOC[1] + floating.getHeight();
                    int barH = getLiveBarHeightPx();
                    if (fBottom < rootH - barH - Math.round(24.0f * density)) {
                        return true;
                    }
                }
            }
        } catch (Throwable ignored) { }
        return false;
    }

    private static View findVisibleFloatingKeyboardArea(View v, int depth) {
        if (v == null || depth > 10 || v.getVisibility() != View.VISIBLE) return null;
        Object tag = v.getTag();
        if (tag instanceof String ts && ".keyboard-base-area".equals(ts)
                && v.getWidth() > 0 && v.getHeight() > 0) {
            return v;
        }
        if (v instanceof ViewGroup vg) {
            for (int i = 0; i < vg.getChildCount(); i++) {
                View hit = findVisibleFloatingKeyboardArea(vg.getChildAt(i), depth + 1);
                if (hit != null) return hit;
            }
        }
        return null;
    }

    /**
     * Protects HyperOS Pad & unfolded-foldable tall taskbars (>40dp) from having their bottom inset
     * stripped (conservatively waiting when insets are not yet attached), while preserving normal
     * gesture-bar trimming (~16dp on Xiaomi Pad 8 Pro) and all phone behavior.
     */
    private static boolean isTabletTaskbarActive(View v, float density) {
        if (v == null) return false;
        DeviceCapabilities caps = DeviceCapabilities.of(v.getContext());
        boolean largeScreen = caps.isTablet
                || v.getResources().getConfiguration().smallestScreenWidthDp >= 600;
        if (!largeScreen) return false;
        int nav = Hooks.navBottomInset(v);
        return nav < 0 || nav > Math.round(40.0f * density);
    }

    private static View resolveInputView(ViewGroup area) {
        View cached = liveInputView.get();
        if (cached != null && cached.isAttachedToWindow()) return cached;
        if (area != null && area.getParent() instanceof ViewGroup panel) {
            View inputArea = panel.findViewById(android.R.id.inputArea);
            View found = findByClassName(inputArea, INPUT_VIEW_CLASS, 0);
            if (found != null) {
                liveInputView = new WeakReference<>(found);
                return found;
            }
        }
        return null;
    }

    private static View findByClassName(View v, String clsName, int depth) {
        if (v == null || depth > 6) return null;
        if (clsName.equals(v.getClass().getName())) return v;
        if (v instanceof ViewGroup vg) {
            for (int i = 0; i < vg.getChildCount(); i++) {
                View hit = findByClassName(vg.getChildAt(i), clsName, depth + 1);
                if (hit != null) return hit;
            }
        }
        return null;
    }

    /** Share of growth from the 36dp slim default back toward the bar's natural height. */
    static float grownShare(int target, int natural, float density) {
        int base = Math.round(36 * density);
        if (natural <= base || target <= base) return 0.0f;
        if (target >= natural) return 1.0f;
        return (float) (target - base) / (float) (natural - base);
    }

    /**
     * Top margin for the side buttons: centered at or below 36dp, then smoothly interpolated
     * toward the stock 6dp top margin so extra height goes beneath the icons for the gesture bar.
     */
    static int slimIconTop(int target, int button, float grown, float density) {
        if (grown <= 0.0f) {
            return Math.max(0, (target - button) / 2);
        }
        float t = Math.min(1.0f, grown);
        int base = Math.round(36 * density);
        int slimTop = Math.max(0, (base - button) / 2);
        int stockTop = Math.round(STOCK_ICON_TOP_DP * density);
        return Math.max(0, Math.round(slimTop + (stockTop - slimTop) * t));
    }

    private static void applyBarDimensions(
            ViewGroup area,
            View root,
            Resources res,
            String pkg,
            int stock,
            float density,
            boolean compactNow) {
        ViewGroup.LayoutParams rootLp = root.getLayoutParams();
        if (rootLp == null) return;
        int target = Math.round(Prefs.effectiveInt(GlassPrefs.get(), Prefs.COMPACT_BAR_DP) * density);
        int natural;
        if (root.getTag(TAG_ORIG_HEIGHT) instanceof Integer savedOrig) {
            natural = savedOrig > 0 ? savedOrig : stock;
        } else {
            natural = rootLp.height > 0 ? rootLp.height : stock;
        }
        if (compactNow && target < natural) {
            boolean changed = false;
            if (root.getTag(TAG_ORIG_HEIGHT) == null) {
                root.setTag(TAG_ORIG_HEIGHT, rootLp.height);
            }
            if (rootLp.height != target) {
                rootLp.height = target;
                changed = true;
            }
            float grown = grownShare(target, natural, density);
            int button = dimen(res, pkg, "input_bottom_button_height");
            int buttonPx = button > 0 ? button : Math.round(30 * density);
            int buttonTop = slimIconTop(target, buttonPx, grown, density);
            for (String name : BUTTONS) {
                View view = find(root, res, pkg, name);
                if (view != null) {
                    saveOriginalTop(view);
                    changed |= setTop(view, buttonTop);
                }
            }
            int stockTop = dimen(res, pkg, "input_bottom_button_margin_top");
            for (String name : SCALED) {
                View view = find(root, res, pkg, name);
                if (view == null || !(view.getLayoutParams() instanceof ViewGroup.MarginLayoutParams)) continue;
                int original = saveOriginalTop(view);
                int scaled = name.startsWith("red_point") ? buttonTop - (stockTop - original)
                        : Math.round(original * (float) target / natural);
                if (name.equals("input_bottom_seek_bar")) {
                    scaled = Math.round(original * grown);
                    float lift = -LIFT_DP * density * (1.0f - grown);
                    if (view.getTranslationY() != lift) view.setTranslationY(lift);
                    ViewParent up = view.getParent();
                    for (int depth = 0; up instanceof ViewGroup group && depth < 8; depth++) {
                        if (group.getClipChildren()) group.setClipChildren(false);
                        if (group.getClipToPadding()) group.setClipToPadding(false);
                        if (group.getClipToOutline()) group.setClipToOutline(false);
                        if (group == area.getParent()) break;
                        up = group.getParent();
                    }
                }
                changed |= setTop(view, Math.max(0, scaled));
            }
            if (changed) root.requestLayout();
        } else {
            boolean changed = false;
            if (root.getTag(TAG_ORIG_HEIGHT) instanceof Integer origH) {
                root.setTag(TAG_ORIG_HEIGHT, null);
                int restoreH = origH > 0 ? origH : stock;
                if (rootLp.height != restoreH) {
                    rootLp.height = restoreH;
                    changed = true;
                }
            }
            // In stock 55dp mode, keep bar icons & badges 6dp from the top (matching v1.1 KashiIme).
            int stockIconTop = Math.round(STOCK_ICON_TOP_DP * density);
            for (String name : BUTTONS) {
                View view = find(root, res, pkg, name);
                if (view != null) {
                    saveOriginalTop(view);
                    changed |= setTop(view, stockIconTop);
                }
            }
            for (String name : SCALED) {
                View view = find(root, res, pkg, name);
                if (view == null) continue;
                if (name.startsWith("red_point")) {
                    saveOriginalTop(view);
                    changed |= setTop(view, stockIconTop);
                    continue;
                }
                if (name.equals("input_bottom_seek_bar") && view.getTranslationY() != 0.0f) {
                    view.setTranslationY(0.0f);
                }
                if (view.getTag(TAG_ORIG_MARGIN) instanceof Integer origTop) {
                    view.setTag(TAG_ORIG_MARGIN, null);
                    changed |= setTop(view, origTop);
                }
            }
            if (changed) root.requestLayout();
        }
    }

    private static int saveOriginalTop(View view) {
        if (view.getTag(TAG_ORIG_MARGIN) instanceof Integer saved) return saved;
        int cur = view.getLayoutParams() instanceof ViewGroup.MarginLayoutParams mlp ? mlp.topMargin : 0;
        view.setTag(TAG_ORIG_MARGIN, cur);
        return cur;
    }

    // ---- Glass Coordination (Capsule-Free, Single-Piece Backdrop) ----

    private static volatile boolean blurBroken;
    private static volatile int lastEngineStateBits = -1;
    private static volatile WeakReference<View> lastGlassBar;
    private static volatile boolean hyperCallbackRegistered;
    private static volatile Integer plainColor;
    private static volatile Method viewRootMethod;
    private static volatile Method blurSetRadiusMethod;
    private static volatile Method blurSetVisibleMethod;
    private static volatile Method createBlurMethod;
    private static volatile boolean systemBlur = true;
    private static volatile boolean blurWatched;
    private static volatile boolean prefsWatched;

    private static final SharedPreferences.OnSharedPreferenceChangeListener PREFS_LISTENER =
            (sp, key) -> {
                if (key == null || Prefs.GLASS.equals(key) || Prefs.BAR_GLASS.equals(key)
                        || Prefs.GLASS_OPACITY.equals(key) || Prefs.GLASS_BLUR.equals(key)
                        || Prefs.GLASS_THEME.equals(key) || Prefs.COMPACT_BAR.equals(key)
                        || Prefs.COMPACT_BAR_DP.equals(key)
                        || Prefs.BOTTOM_PADDING.equals(key)) {
                    boolean layoutChanged = key == null || Prefs.COMPACT_BAR.equals(key)
                            || Prefs.COMPACT_BAR_DP.equals(key)
                            || Prefs.BOTTOM_PADDING.equals(key);
                    refreshBar();
                    if (layoutChanged) {
                        List<Map.Entry<ViewGroup, CompactBar>> entries;
                        synchronized (ATTACHED) {
                            entries = new java.util.ArrayList<>(ATTACHED.entrySet());
                        }
                        if (entries.isEmpty()) {
                            View bar = liveBar.get();
                            if (bar != null && bar.isAttachedToWindow()) {
                                bar.post(() -> syncInputViewPadding(null));
                            }
                        } else {
                            for (Map.Entry<ViewGroup, CompactBar> e : entries) {
                                ViewGroup area = e.getKey();
                                CompactBar cb = e.getValue();
                                if (area != null && cb != null && area.isAttachedToWindow()) {
                                    area.post(() -> {
                                        if (area.isAttachedToWindow()) {
                                            try { cb.apply(area); } catch (Throwable ignored) { }
                                        }
                                    });
                                }
                            }
                        }
                    }
                }
            };

    private static void ensurePrefsWatcher() {
        if (prefsWatched) return;
        prefsWatched = true;
        try {
            GlassPrefs.get().registerOnSharedPreferenceChangeListener(PREFS_LISTENER);
        } catch (Throwable ignored) { }
    }

    private static void syncBarEngine(
            boolean glassEnabled,
            boolean glassTheme,
            boolean night,
            boolean barGlass,
            boolean opaquePopup) {
        try {
            int bits = (glassEnabled ? 1 : 0)
                    | (glassTheme ? 2 : 0)
                    | (night ? 4 : 0)
                    | (barGlass ? 8 : 0)
                    | (opaquePopup ? 16 : 0);
            if (lastEngineStateBits != bits) {
                lastEngineStateBits = bits;
                XiaomiBarEngine.notifyBarState(glassEnabled, glassTheme, barGlass, night, opaquePopup);
            }
        } catch (Throwable ignored) { }
    }

    private static void refreshHyperGlass() {
        WeakReference<View> ref = lastGlassBar;
        View bar = ref != null ? ref.get() : null;
        if (bar != null && bar.isAttachedToWindow()) {
            liveBar = new WeakReference<>(bar);
            refreshBar();
        }
    }

    private static boolean resolveAuthoritativeDark(View bar) {
        if (GlassPrefs.get().getBoolean(Prefs.GLASS, true)) {
            Boolean detected = XiaomiHyperMaterial.getDetectedDarkMode(bar);
            if (detected != null) return detected;
        }
        try {
            Resources res = bar != null && bar.getResources() != null
                    ? bar.getResources()
                    : Resources.getSystem();
            return (res.getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                    == Configuration.UI_MODE_NIGHT_YES;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static void glass(View bar) {
        if (bar == null || bar.getWidth() <= 0 || !bar.isAttachedToWindow()) return;
        lastGlassBar = new WeakReference<>(bar);
        ensurePrefsWatcher();
        if (!hyperCallbackRegistered) {
            hyperCallbackRegistered = true;
            XiaomiHyperMaterial.setOnActivatedCallback(CompactBar::refreshHyperGlass);
        }

        SharedPreferences prefs = GlassPrefs.get();
        DeviceCapabilities caps = DeviceCapabilities.of(bar.getContext());
        Integer panel = popupOverBar() ? panelColor : null;
        boolean glassEnabled = Prefs.isEffectiveEnabled(prefs, Prefs.GLASS, caps);
        boolean barGlassPref = Prefs.isEffectiveEnabled(prefs, Prefs.BAR_GLASS, caps);
        boolean on = glassEnabled && barGlassPref;
        boolean glassTheme = Prefs.isEffectiveEnabled(prefs, Prefs.GLASS_THEME, caps);
        boolean opaquePanel = !on && panel != null;
        Drawable bg = bar.getBackground();

        // Always update HyperMaterial BEFORE checking night/coverage so detected theme is fresh.
        if (glassEnabled) {
            XiaomiHyperMaterial.requestUpdate(bar);
        }

        boolean night = resolveAuthoritativeDark(bar);
        syncBarEngine(glassEnabled, glassTheme, night, on, opaquePanel);

        int themeColor = night ? THEME_DARK : THEME_LIGHT;
        int color;
        if ((glassEnabled && on && glassTheme) || (!on && glassTheme)) {
            color = themeColor;
            plainColor = themeColor;
        } else {
            if (bg instanceof GlassLayer layer) color = layer.color;
            else if (bg instanceof MiGlassBarMarker marker) color = marker.color;
            else if (bg instanceof PanelColor borrowed) color = borrowed.original;
            else if (bg instanceof ColorDrawable solid) color = solid.getColor();
            else {
                Integer sampled = shownColor(bg);
                color = sampled != null ? sampled : (plainColor != null ? plainColor : themeColor);
            }
            // Reject white-toast or vivid-button glitches on dark keyboards in ALL modes.
            boolean badColor = (night && (Color.luminance(color | 0xFF000000) > 0.5f || !matchesTheme(color, true)))
                    || ((glassEnabled || glassTheme) && (vivid(color) || !matchesTheme(color, night)));
            if (badColor) {
                color = (plainColor != null && matchesTheme(plainColor, night)) ? plainColor : themeColor;
            } else {
                plainColor = color;
            }
        }

        if (opaquePanel) {
            int safePanel = (night && Color.luminance(panel | 0xFF000000) > 0.5f) ? themeColor : panel;
            if (!(bg instanceof PanelColor shown) || shown.getColor() != safePanel) {
                bar.setBackground(new PanelColor(safePanel, color));
            }
            return;
        }

        if (!on) {
            restoreWrapperBackgrounds(bar);
            if (bg instanceof GlassLayer layer) {
                layer.release();
                bar.setBackground(new ColorDrawable(color));
            } else if (bg instanceof MiGlassBarMarker || bg instanceof PanelColor
                    || (bg instanceof ColorDrawable solid && solid.getColor() != color)
                    || bg == null) {
                bar.setBackground(new ColorDrawable(color));
            }
            return;
        }

        // Ensure hidden API access BEFORE calling View.getViewRootImpl().
        ensureHiddenApi();
        Object currentRoot = viewRoot(bar);
        if (currentRoot == null) return;
        watchBlur(bar);
        if (bar.getBackgroundTintList() != null) {
            bar.setBackgroundTintList(null);
        }
        clearWrapperBackgrounds(bar);

        if (XiaomiHyperMaterial.isCoveringBar(bar) || XiaomiGlassHelper.isPopupBehindBarActive()) {
            // Single-piece decorView HyperMaterial backdrop (or full-height behind-bar popup glass)
            // covers keyboard/clipboard + bar seamlessly; keep the bar itself completely transparent.
            boolean foreignBg = bg != null && !(bg instanceof MiGlassBarMarker)
                    && !(bg instanceof GlassLayer) && !(bg instanceof PanelColor);
            if (bg instanceof GlassLayer layer) {
                layer.release();
            }
            if (!(bg instanceof MiGlassBarMarker marker) || !marker.sameRoot(currentRoot)
                    || marker.color != color) {
                bar.setBackground(new MiGlassBarMarker(color, currentRoot));
            } else {
                bar.invalidate();
            }
            if (foreignBg) {
                try { XiaomiBarEngine.refreshBarState(); } catch (Throwable ignored) { }
            }
            return;
        }

        int blurStrength = Math.max(0, Math.min(100, parse(prefs.getString(Prefs.GLASS_BLUR, "20"), 20)));
        int opacityPct = Math.max(0, Math.min(100, prefs.getInt(Prefs.GLASS_OPACITY, 40)));
        int radius = XiaomiHyperMaterial.computeBlurRadiusPx(bar.getContext(), blurStrength);
        boolean blurOn = !blurBroken && radius > 0 && systemBlur;
        int tint = XiaomiHyperMaterial.computeBackdropTintColor(night, opacityPct, blurOn);

        if (blurBroken || !blurOn) {
            if (bg instanceof GlassLayer layer) {
                layer.release();
            }
            if (!(bg instanceof ColorDrawable cd) || bg instanceof MiGlassBarMarker
                    || bg instanceof PanelColor || cd.getColor() != tint) {
                bar.setBackground(new ColorDrawable(tint));
            }
            return;
        }

        if (bg instanceof GlassLayer layer) {
            if (layer.sameRoot(currentRoot)) {
                layer.update(color, tint, radius, true);
                bar.invalidate();
                return;
            }
            layer.release();
        }

        try {
            Method create = createBlurMethod;
            if (create == null || create.getDeclaringClass() != currentRoot.getClass()) {
                create = currentRoot.getClass().getDeclaredMethod("createBackgroundBlurDrawable");
                create.setAccessible(true);
                createBlurMethod = create;
            }
            Drawable blur = (Drawable) create.invoke(currentRoot);
            if (blur == null) {
                bar.setBackground(new ColorDrawable(
                        XiaomiHyperMaterial.computeBackdropTintColor(night, opacityPct, false)));
                return;
            }
            ensureBlurMethods(blur);
            if (blurSetRadiusMethod != null) blurSetRadiusMethod.invoke(blur, radius);
            if (blurSetVisibleMethod != null) blurSetVisibleMethod.invoke(blur, true, false);
            bar.setBackground(new GlassLayer(blur, tint, color, radius, true, currentRoot));
            bar.postOnAnimation(() -> {
                if (bar.isAttachedToWindow()) bar.invalidate();
            });
        } catch (Throwable failure) {
            if (failure instanceof NoSuchMethodException || failure instanceof NoSuchFieldException) {
                blurBroken = true;
            }
            Log.w(XGboardModule.TAG, "bar glass unavailable: " + failure);
            bar.setBackground(new ColorDrawable(
                    XiaomiHyperMaterial.computeBackdropTintColor(night, opacityPct, false)));
        }
    }

    private static void ensureHiddenApi() {
        XiaomiEngineConfig.ensureHiddenApi();
    }

    private static void ensureBlurMethods(Drawable blur) {
        if (blur == null) return;
        if (blurSetRadiusMethod == null) {
            try {
                Method m = blur.getClass().getDeclaredMethod("setBlurRadius", int.class);
                m.setAccessible(true);
                blurSetRadiusMethod = m;
            } catch (Throwable ignored) { }
        }
        if (blurSetVisibleMethod == null) {
            try {
                Method m = blur.getClass().getDeclaredMethod("setVisible", boolean.class, boolean.class);
                m.setAccessible(true);
                blurSetVisibleMethod = m;
            } catch (Throwable ignored) { }
        }
    }

    private static boolean isInputPanelContainer(ViewParent parent) {
        if (!(parent instanceof LinearLayout panel)) return false;
        int n = panel.getChildCount();
        for (int i = 0; i < n; i++) {
            View child = panel.getChildAt(i);
            if (child != null && child.getId() == android.R.id.inputArea) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasOpaqueWrapperBackground(View bar) {
        if (bar == null) return false;
        ViewParent p = bar.getParent();
        for (int depth = 0; p instanceof View v && depth < 6; depth++) {
            if (v instanceof LinearLayout && v.getId() == android.R.id.content) break;
            if (v.getBackground() != null || v.getBackgroundTintList() != null) {
                return true;
            }
            if (isInputPanelContainer(v.getParent())) {
                break;
            }
            p = v.getParent();
        }
        return false;
    }

    private static void clearWrapperBackgrounds(View bar) {
        if (bar.getElevation() != 0f) bar.setElevation(0f);
        if (bar.getBackgroundTintList() != null) bar.setBackgroundTintList(null);
        ViewParent p = bar.getParent();
        for (int depth = 0; p instanceof View v && depth < 6; depth++) {
            if (v instanceof LinearLayout && v.getId() == android.R.id.content) break;
            if (v.getElevation() != 0f) v.setElevation(0f);
            if (v.getBackgroundTintList() != null) v.setBackgroundTintList(null);
            Drawable bg = v.getBackground();
            if (bg != null) {
                if (v.getTag(WRAPPER_BG_TAG) == null) v.setTag(WRAPPER_BG_TAG, bg);
                v.setBackground(null);
            }
            if (isInputPanelContainer(v.getParent())) {
                break;
            }
            p = v.getParent();
        }
    }

    private static void restoreWrapperBackgrounds(View bar) {
        ViewParent p = bar.getParent();
        for (int depth = 0; p instanceof View v && depth < 6; depth++) {
            if (v.getTag(WRAPPER_BG_TAG) instanceof Drawable orig) {
                v.setTag(WRAPPER_BG_TAG, null);
                if (v.getBackground() == null) v.setBackground(orig);
            }
            if (isInputPanelContainer(v.getParent())) {
                break;
            }
            p = v.getParent();
        }
    }

    private static boolean vivid(int c) {
        int r = (c >> 16) & 0xff, g = (c >> 8) & 0xff, b = c & 0xff;
        return Math.max(r, Math.max(g, b)) - Math.min(r, Math.min(g, b)) > 40;
    }

    private static boolean matchesTheme(int c, boolean night) {
        int r = (c >> 16) & 0xff, g = (c >> 8) & 0xff, b = c & 0xff;
        int luma = (r * 299 + g * 587 + b * 114) / 1000;
        return night ? luma < 140 : luma > 110;
    }

    private static Object viewRoot(View view) {
        ensureHiddenApi();
        try {
            Method m = viewRootMethod;
            if (m == null) {
                m = View.class.getDeclaredMethod("getViewRootImpl");
                m.setAccessible(true);
                viewRootMethod = m;
            }
            return m.invoke(view);
        } catch (Throwable t) {
            return null;
        }
    }

    private static void watchBlur(View bar) {
        if (blurWatched || bar == null || Build.VERSION.SDK_INT < 31) return;
        blurWatched = true;
        try {
            WindowManager wm = bar.getContext().getSystemService(WindowManager.class);
            if (wm == null) return;
            systemBlur = wm.isCrossWindowBlurEnabled();
            wm.addCrossWindowBlurEnabledListener(enabled -> {
                if (systemBlur != enabled) {
                    systemBlur = enabled;
                    refreshBar();
                }
            });
        } catch (Throwable t) {
            Log.w(XGboardModule.TAG, "blur state unavailable: " + t);
        }
    }

    private static int parse(String value, int def) {
        if (value == null) return def;
        try { return Integer.parseInt(value.trim()); } catch (Throwable t) { return def; }
    }

    // ---- Drawables ----

    private static final class PanelColor extends ColorDrawable {
        int original;
        private final boolean built;

        PanelColor(int color, int original) {
            super(color);
            this.original = original;
            built = true;
        }

        @Override public void setColor(int color) {
            if (built) original = color;
            else super.setColor(color);
        }
    }

    /** Transparent marker on the bar when XiaomiHyperMaterial renders the single-piece backdrop. */
    private static final class MiGlassBarMarker extends ColorDrawable {
        int color;
        private final WeakReference<Object> rootRef;
        private final boolean built;

        MiGlassBarMarker(int color, Object root) {
            super(0);
            this.color = color;
            this.rootRef = new WeakReference<>(root);
            built = true;
        }

        boolean sameRoot(Object root) {
            Object held = rootRef.get();
            return held != null && held == root;
        }

        @Override public void setColor(int nextColor) {
            if (built) {
                boolean night = resolveAuthoritativeDark(liveBar.get());
                if (night && (Color.luminance(nextColor | 0xFF000000) > 0.5f || !matchesTheme(nextColor, true))) {
                    try { XiaomiBarEngine.refreshBarState(); } catch (Throwable ignored) { }
                    return;
                }
                this.color = nextColor;
                refreshBar();
            } else {
                super.setColor(nextColor);
            }
        }

        @Override public void draw(Canvas canvas) {
            // Single-piece XiaomiHyperMaterial backdrop already draws behind the bar.
            XiaomiBarEngine.drawBehindBarShortcutCircles(canvas, getCallback(), getBounds());
        }
    }

    /** Fallback blur + airy tint layer when XiaomiHyperMaterial is not covering the bar. */
    private static final class GlassLayer extends LayerDrawable {
        final Drawable blur;
        final ColorDrawable tint;
        int color;
        int radius;
        private final WeakReference<Object> rootRef;
        private boolean blurVisible;
        private boolean blurDrawBroken;

        GlassLayer(Drawable blur, int tintColor, int original, int radius, boolean blurVisible, Object root) {
            super(new Drawable[]{blur, new ColorDrawable(tintColor)});
            this.blur = blur;
            this.tint = (ColorDrawable) getDrawable(1);
            this.color = original;
            this.radius = radius;
            this.blurVisible = blurVisible;
            this.rootRef = new WeakReference<>(root);
        }

        boolean sameRoot(Object root) {
            Object held = rootRef.get();
            return held != null && held == root;
        }

        void update(int original, int tintColor, int nextRadius, boolean visible) {
            this.color = original;
            if (tint.getColor() != tintColor) tint.setColor(tintColor);
            ensureBlurMethods(blur);
            if (this.radius != nextRadius && blurSetRadiusMethod != null) {
                try {
                    blurSetRadiusMethod.invoke(blur, Math.max(0, nextRadius));
                    this.radius = nextRadius;
                } catch (Throwable ignored) { }
            }
            if (this.blurVisible != visible && blurSetVisibleMethod != null) {
                this.blurVisible = visible;
                try { blurSetVisibleMethod.invoke(blur, visible, false); } catch (Throwable ignored) { }
            }
            invalidateSelf();
        }

        void release() {
            this.blurVisible = false;
            ensureBlurMethods(blur);
            if (blurSetVisibleMethod != null) {
                try { blurSetVisibleMethod.invoke(blur, false, false); } catch (Throwable ignored) { }
            }
        }

        @Override public void draw(Canvas canvas) {
            if (blurVisible && !blurDrawBroken && blur != null && canvas.isHardwareAccelerated()) {
                int save = canvas.save();
                try {
                    blur.draw(canvas);
                } catch (Throwable t) {
                    blurDrawBroken = true;
                } finally {
                    canvas.restoreToCount(save);
                }
            }
            tint.draw(canvas);
        }
    }

    // ---- Voice Pill Overlay Guard (Layout-Safe) ----

    private static void keepOverlaysAboveBar(ViewGroup area) {
        if (!(area.getParent() instanceof LinearLayout panel)) return;
        if (!(panel.getParent() instanceof ViewGroup content)) return;
        int barHeight = area.getVisibility() == View.VISIBLE ? area.getHeight() : 0;
        View input = panel.findViewById(android.R.id.inputArea);
        boolean inLayout = area.isInLayout() || (input != null && input.isInLayout());
        if (barHeight <= 0) {
            if (input instanceof ViewGroup inputArea) {
                if (inputArea.getTag(INPUT_MIN_KEY) instanceof Integer baseMin) {
                    inputArea.setTag(PILL_ACTIVE_KEY, Boolean.FALSE);
                    if (Math.abs(inputArea.getMinimumHeight() - baseMin) > 2) {
                        if (inLayout) {
                            final int targetMin = baseMin;
                            inputArea.post(() -> {
                                if (Math.abs(inputArea.getMinimumHeight() - targetMin) > 2) {
                                    inputArea.setMinimumHeight(targetMin);
                                }
                            });
                        } else {
                            inputArea.setMinimumHeight(baseMin);
                        }
                    }
                }
            }
            for (int i = 0; i < content.getChildCount(); i++) {
                View child = content.getChildAt(i);
                if (child == panel || !(child instanceof ViewGroup)) continue;
                if (child.getTag(OVERLAY_PAD_KEY) instanceof Integer base && child.getPaddingBottom() != base) {
                    if (inLayout || child.isInLayout()) {
                        final int targetPad = base;
                        child.post(() -> {
                            if (child.getPaddingBottom() != targetPad) {
                                child.setPadding(child.getPaddingLeft(), child.getPaddingTop(),
                                        child.getPaddingRight(), targetPad);
                            }
                        });
                    } else {
                        child.setPadding(child.getPaddingLeft(), child.getPaddingTop(),
                                child.getPaddingRight(), base);
                    }
                }
            }
            return;
        }
        if (!(input instanceof ViewGroup inputArea) || inputArea == area
                || inputArea.getVisibility() != View.VISIBLE) {
            return;
        }
        int h = inputArea.getHeight();
        int baseMin = inputArea.getTag(INPUT_MIN_KEY) instanceof Integer saved
                ? saved : inputArea.getMinimumHeight();
        inputArea.setTag(INPUT_MIN_KEY, baseMin);
        boolean hasVisibleOverlay = false;
        for (int i = 0; i < content.getChildCount(); i++) {
            View child = content.getChildAt(i);
            if (child != panel && child instanceof ViewGroup
                    && child.getVisibility() == View.VISIBLE && child.isShown()
                    && child.getHeight() > barHeight * 2) {
                hasVisibleOverlay = true;
                break;
            }
        }
        boolean physicalKeyboard = false;
        try {
            Configuration cfg = inputArea.getResources().getConfiguration();
            physicalKeyboard = cfg != null && cfg.hardKeyboardHidden == Configuration.HARDKEYBOARDHIDDEN_NO;
        } catch (Throwable ignored) { }
        boolean wasPill = Boolean.TRUE.equals(inputArea.getTag(PILL_ACTIVE_KEY));
        boolean pill = false;
        if (h > 0 && inputArea.isShown() && hasVisibleOverlay && !physicalKeyboard) {
            int natural = wasPill ? Math.max(0, h - barHeight) : h;
            int enterLimit = barHeight * 2;
            int exitLimit = barHeight * 3;
            pill = wasPill ? (natural > 0 && natural < exitLimit) : (natural > 0 && natural < enterLimit);
        }
        inputArea.setTag(PILL_ACTIVE_KEY, pill);
        int wantMin = pill
                ? Math.max(baseMin, (wasPill ? Math.max(0, h - barHeight) : h) + barHeight)
                : baseMin;
        if (Math.abs(inputArea.getMinimumHeight() - wantMin) > 2) {
            if (inLayout) {
                final int targetMin = wantMin;
                inputArea.post(() -> {
                    if (Math.abs(inputArea.getMinimumHeight() - targetMin) > 2) {
                        inputArea.setMinimumHeight(targetMin);
                    }
                });
            } else {
                inputArea.setMinimumHeight(wantMin);
            }
        }
        for (int i = 0; i < content.getChildCount(); i++) {
            View child = content.getChildAt(i);
            if (child == panel || !(child instanceof ViewGroup)) continue;
            int base = child.getTag(OVERLAY_PAD_KEY) instanceof Integer saved
                    ? saved : child.getPaddingBottom();
            child.setTag(OVERLAY_PAD_KEY, base);
            boolean canLift = pill && child.getVisibility() == View.VISIBLE
                    && child.isShown() && child.getHeight() > barHeight * 2;
            int want = base + (canLift ? barHeight : 0);
            if (child.getPaddingBottom() != want) {
                if (inLayout || child.isInLayout()) {
                    final int targetPad = want;
                    child.post(() -> {
                        if (child.getPaddingBottom() != targetPad) {
                            child.setPadding(child.getPaddingLeft(), child.getPaddingTop(),
                                    child.getPaddingRight(), targetPad);
                        }
                    });
                } else {
                    child.setPadding(child.getPaddingLeft(), child.getPaddingTop(),
                            child.getPaddingRight(), want);
                }
            }
        }
    }

    private static boolean setTop(View view, int top) {
        if (!(view.getLayoutParams() instanceof ViewGroup.MarginLayoutParams mlp) || mlp.topMargin == top) {
            return false;
        }
        mlp.topMargin = top;
        view.setLayoutParams(mlp);
        return true;
    }

    private static final WeakHashMap<Resources, ConcurrentHashMap<String, Integer>> IDS =
            new WeakHashMap<>();

    private static int id(Resources res, String pkg, String type, String name) {
        if (res == null || pkg == null || type == null || name == null) return 0;
        ConcurrentHashMap<String, Integer> map;
        synchronized (IDS) {
            map = IDS.get(res);
            if (map == null) {
                map = new ConcurrentHashMap<>();
                IDS.put(res, map);
            }
        }
        String key = pkg + ':' + type + '/' + name;
        Integer id = map.get(key);
        if (id != null && id != 0) {
            return id;
        }
        int resolved = res.getIdentifier(name, type, pkg);
        if (resolved != 0) {
            map.put(key, resolved);
        }
        return resolved;
    }

    private static View find(View root, Resources res, String pkg, String name) {
        int id = id(res, pkg, "id", name);
        return id == 0 ? null : root.findViewById(id);
    }

    private static int dimen(Resources res, String pkg, String name) {
        try {
            int id = id(res, pkg, "dimen", name);
            return id == 0 ? 0 : res.getDimensionPixelSize(id);
        } catch (Throwable ignored) {
            return 0;
        }
    }
}
