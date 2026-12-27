package io.github.leekin2.xgboard.xiaomi;

import android.app.Dialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.inputmethodservice.InputMethodService;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.ImageView;
import android.widget.ListView;
import android.widget.PopupWindow;
import android.widget.RelativeLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import io.github.leekin2.xgboard.CompactBar;
import io.github.leekin2.xgboard.DeviceCapabilities;
import io.github.leekin2.xgboard.GlassPrefs;
import io.github.leekin2.xgboard.Prefs;
import io.github.libxposed.api.XposedInterface;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.IntSupplier;

/**
 * Main pure-Java engine for the HyperOS bottom bar, Settings unlock, slot stabilization,
 * radial arc menu, and single-piece glass / panel color coordination.
 */
public final class XiaomiBarEngine {
    private static final String INJECTOR_CLASS = "android.inputmethodservice.InputMethodServiceInjector";
    private static final String MODULES_CLASS = "android.inputmethodservice.InputMethodModuleManager";
    private static final String SETTINGS_UTILS_CLASS = "com.android.settings.inputmethod.InputMethodFunctionSelectUtils";
    private static final String PHRASE_PKG = "com.miui.phrase";

    private static final int ICON_DARK_UNPRESSED = 0xE6FFFFFF;
    private static final int ICON_DARK_PRESSED = 0x80FFFFFF;
    private static final int ICON_LIGHT_UNPRESSED = 0xCC1C1E22;
    private static final int ICON_LIGHT_PRESSED = 0x7A1C1E22;

    private static final int BEHIND_BAR_CIRCLE_DARK_FILL = 0xE62E3036;
    private static final int BEHIND_BAR_CIRCLE_LIGHT_FILL = 0xF0FFFFFF;
    private static final int BEHIND_BAR_CIRCLE_DARK_RIM = 0x44FFFFFF;
    private static final int BEHIND_BAR_CIRCLE_LIGHT_RIM = 0x9EFFFFFF;
    private static final int BEHIND_BAR_CIRCLE_LIGHT_OUTER = 0x1A000000;
    private static final Paint BEHIND_BAR_CIRCLE_FILL_PAINT = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Paint BEHIND_BAR_CIRCLE_RIM_PAINT = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final float[] BEHIND_BAR_CIRCLE_CENTER = new float[2];
    private static final int[] BEHIND_BAR_LOCATION = new int[2];
    private static volatile Class<?> sCachedBtnMgrClass;
    private static volatile Field sCachedLeftBtnField;
    private static volatile Field sCachedRightBtnField;
    private static volatile int sCachedLeftBtnResId = Integer.MIN_VALUE;
    private static volatile int sCachedRightBtnResId = Integer.MIN_VALUE;

    static {
        BEHIND_BAR_CIRCLE_FILL_PAINT.setStyle(Paint.Style.FILL);
        BEHIND_BAR_CIRCLE_RIM_PAINT.setStyle(Paint.Style.STROKE);
    }

    private static final int[][] DEFAULT_ICON_STATES = {
            new int[]{-android.R.attr.state_pressed},
            new int[]{android.R.attr.state_pressed}
    };

    private static final int TAG_SHEET_HOOKED = 0x7A5A2101;
    private static final int TAG_CARD_CACHED = 0x7A5A2102;
    private static final int TAG_SHEET_LAST_COLOR = 0x7A5A2103;
    private static final int TAG_INSETS_HOOKED = 0x7A5A2104;
    private static final int TAG_FIX_POSTED = 0x7A5A2105;
    private static final int TAG_BAR_WRAPPER_BG = 0x7A5A2106;
    private static final int TAG_CLIP_SURFACE_WATCHED = 0x7A5A2107;
    private static final int TAG_ORIG_CLIP_HEIGHT = 0x7A5A2108;
    private static final int TAG_ORIG_LIST_PAD_BOTTOM = 0x7A5A2109;
    private static final int TAG_ORIG_CONTAINER_PAD_BOTTOM = 0x7A5A210A;
    private static final int TAG_ORIG_CONTAINER_MARGIN_BOTTOM = 0x7A5A210B;
    private static final int TAG_ORIG_SPACER_HEIGHT = 0x7A5A210C;
    private static final int TAG_CLIP_POPUP_REF = 0x7A5A210D;
    private static final int TAG_LIST_TOP_CLIP_WATCHED = 0x7A5A210E;
    private static final int TAG_ORIG_LIST_CLIP_TO_PADDING = 0x7A5A210F;
    private static final int TAG_EXTEND_POSTED = 0x7A5A2110;
    /** Hidden framework constant {@code WindowManager.LayoutParams.TYPE_APPLICATION_MEDIA_OVERLAY} (mSubLayer = -1). */
    private static final int TYPE_APPLICATION_MEDIA_OVERLAY = 1004;
    private static final long[] POPUP_BAR_GUARD_DELAYS_MS = {0L, 60L, 180L, 360L};

    private static final int TRIM_PADDING = 0;
    private static final int TRIM_MARGIN = 1;
    private static final int TRIM_SPACER = 2;
    private static final int MAX_TRIM_DEPTH = 6;
    private static final String GBOARD_INPUT_VIEW =
            "com.google.android.libraries.inputmethod.inputview.InputView";
    private static final Set<String> XIAOMI_IMES = Set.of(
            "com.iflytek.inputmethod.miui",
            "com.sohu.inputmethod.sogou.xiaomi",
            "com.baidu.input_mi",
            "com.iflytek.inputmethod.blackshark",
            "com.baidu.input_heisha",
            "com.xiaomi.type",
            "com.miui.inputmethod",
            "com.miui.catcherpatch"
    );

    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());
    private static final int[] SCRATCH_LOC = new int[2];

    private static final Set<ClassLoader> HOOKED_LOADERS =
            Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));
    private static final WeakHashMap<Resources, ConcurrentHashMap<Integer, String>> VIEW_ID_NAMES =
            new WeakHashMap<>();
    private static final WeakHashMap<View, int[]> sTrimmed = new WeakHashMap<>();
    private static final WeakHashMap<Object, BehindBarState> BEHIND_BAR_STATES = new WeakHashMap<>();

    private static volatile Boolean sHyperOsAvailable;
    private static volatile Boolean sPhraseInstalled;
    private static volatile ClassLoader sActivePhraseCl;
    private static volatile Class<?> sClipPopupClass;
    private static volatile boolean sPopupWindowHooksInstalled;
    private static volatile boolean sBehindBarRejected;
    private static volatile boolean sInSyncBar;
    private static WeakReference<ViewGroup> sInsetsFrameRef = new WeakReference<>(null);
    private static View.OnLayoutChangeListener sFrameLayoutListener;
    private static Runnable sPendingFixRunnable;
    private static Runnable[] sPendingBarGuardRunnables;
    private static boolean sNavStripped;
    private static boolean sInFixPadding;

    private XiaomiBarEngine() { }

    // ---- Public Integration Entrypoints ----

    /**
     * Installs all framework, HyperOS bottom bar, slot-stability, arc-menu, color/glass
     * coordination, and clipboard hooks in the keyboard process.
     */
    public static void installKeyboard(
            XposedInterface xposed,
            boolean compactBar,
            boolean glassActive,
            boolean glassTheme,
            boolean barGlass,
            IntSupplier clipboardLimitSupplier) {
        if (xposed == null) return;
        XiaomiEngineConfig.ensureHiddenApi();
        DeviceCapabilities caps = DeviceCapabilities.of(null);
        if (!caps.supportsXiaomiBottomBar) {
            XiaomiEngineConfig.info(xposed, "bar engine: keyboard hooks skipped (" + caps.summary() + ")");
            return;
        }
        XiaomiEngineConfig.configure(compactBar, glassActive, glassTheme, barGlass, clipboardLimitSupplier);

        ClassLoader fwCl = InputMethodService.class.getClassLoader();
        hookFrameworkInjector(xposed, fwCl);
        hookHideImeNavButtons(xposed, fwCl);
        hookModuleDexLoader(xposed, fwCl);
        XiaomiEngineConfig.info(xposed, "bar engine: framework & dex loader hooks ready");
    }

    /**
     * Installs Settings app hook keeping the enhanced keyboard bar configuration section unlocked.
     */
    public static void installSettings(XposedInterface xposed, ClassLoader settingsCl) {
        if (xposed == null || settingsCl == null) return;
        XiaomiEngineConfig.ensureHiddenApi();
        DeviceCapabilities caps = DeviceCapabilities.of(null);
        if (!caps.supportsXiaomiBottomBar) {
            XiaomiEngineConfig.info(xposed, "bar engine: settings unlock skipped (" + caps.summary() + ")");
            return;
        }
        Class<?> utilsCls = XiaomiEngineConfig.findClass(SETTINGS_UTILS_CLASS, settingsCl);
        if (utilsCls == null) return;
        Method isFullScreen = XiaomiEngineConfig.findMethod(utilsCls, "isFullScreenDevice");
        for (Method m : XiaomiEngineConfig.findMethodsByName(utilsCls, "isMiuiImeBottomSupport")) {
            XiaomiEngineConfig.hook(xposed, m, chain -> {
                Object res = chain.proceed();
                if (Boolean.TRUE.equals(res)) {
                    return res;
                }
                DeviceCapabilities runtimeCaps = DeviceCapabilities.of(currentApplicationContext());
                if (!runtimeCaps.supportsXiaomiBottomBar || !isPhrasePackageInstalled()) {
                    return res;
                }
                return isFullScreen != null ? isFullScreen.invoke(null) : Boolean.TRUE;
            });
        }
        XiaomiEngineConfig.info(xposed, "bar engine: settings unlocked");
        try {
            XiaomiSettingsPage.install(xposed, settingsCl, utilsCls);
        } catch (Throwable t) {
            XiaomiEngineConfig.error(xposed, "bar engine: settings page shortcuts unavailable", t);
        }
    }

    /**
     * Atomically updates live glass, bar-glass, night-mode, and opaque-popup state from CompactBar.
     */
    public static void notifyBarState(
            boolean glassActive,
            boolean glassTheme,
            boolean barGlass,
            boolean isNight,
            boolean opaqueCovering) {
        XiaomiEngineConfig.syncBarState(glassActive, glassTheme, barGlass, isNight, opaqueCovering);
        postSyncBarAppearance();
    }

    /** Returns the live HyperOS bottom bar view ({@code sBottomView}) if currently available. */
    public static View getLiveBottomView() {
        ClassLoader cl = sActivePhraseCl;
        return cl != null ? resolveBottomView(cl) : null;
    }

    /**
     * Updates live single-piece glass / theme state from the host UI or CompactBar and refreshes
     * bottom bar icons and transparency immediately on the main thread.
     */
    public static void notifyGlassState(boolean glassActive, boolean glassTheme, boolean isNight) {
        XiaomiEngineConfig.syncGlassState(glassActive, glassTheme, isNight);
        postSyncBarAppearance();
    }

    public static void notifyCompactBar(boolean compactBar) {
        XiaomiEngineConfig.setCompactBar(compactBar);
        ClassLoader cl = sActivePhraseCl;
        if (cl == null) return;
        runOnMain(() -> {
            fixPadding(cl);
            syncBarAppearance(cl);
        });
    }

    public static void notifyBarGlass(boolean barGlass) {
        XiaomiEngineConfig.notifyBarGlass(barGlass);
        postSyncBarAppearance();
    }

    public static void notifyOpaquePopupCoveringBar(boolean covering) {
        XiaomiEngineConfig.setOpaquePopupCoveringBar(covering);
        postSyncBarAppearance();
    }

    /** Returns the active dark/light panel theme color (#202329 / #F3F5F8 or current bar color). */
    public static int getAuthoritativeBarColor() {
        return XiaomiEngineConfig.getEffectiveThemeColor();
    }

    /** Forces an immediate refresh of bar icon tint, transparency, padding, and left/right slot hitboxes. */
    public static void refreshBarState() {
        ClassLoader cl = sActivePhraseCl;
        if (cl == null) return;
        runOnMain(() -> {
            XiaomiSlotActions.stabilizeSlots(cl);
            fixPadding(cl);
            syncBarAppearance(cl);
        });
    }

    private static void postSyncBarAppearance() {
        ClassLoader cl = sActivePhraseCl;
        if (cl == null) return;
        runOnMain(() -> syncBarAppearance(cl));
    }

    private static void runOnMain(Runnable task) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            task.run();
        } else {
            MAIN_HANDLER.post(task);
        }
    }

    // ---- Framework Hooks ----

    private static void hookFrameworkInjector(XposedInterface xposed, ClassLoader fwCl) {
        Class<?> injector = XiaomiEngineConfig.findClass(INJECTOR_CLASS, fwCl);
        if (injector == null) return;

        for (Method m : XiaomiEngineConfig.findMethodsByName(injector, "isImeSupport")) {
            if (m.getReturnType() == boolean.class && Modifier.isStatic(m.getModifiers())) {
                XiaomiEngineConfig.hook(xposed, m, chain -> {
                    Context ctx = !chain.getArgs().isEmpty() && chain.getArg(0) instanceof Context c ? c : null;
                    if (isHyperOsBarAvailable(ctx)) return Boolean.TRUE;
                    return chain.proceed();
                });
            }
        }

        for (Method m : XiaomiEngineConfig.findMethodsByName(injector, "addMiuiBottomView")) {
            if (!Modifier.isStatic(m.getModifiers())) {
                XiaomiEngineConfig.hook(xposed, m, chain -> {
                    List<Object> args = chain.getArgs();
                    Context ctx = args.isEmpty() ? null
                            : (args.get(args.size() - 1) instanceof Context c ? c : null);
                    if (isHyperOsBarAvailable(ctx)) {
                        XiaomiEngineConfig.setStaticBoolean(injector, "sIsMiuiBottomSupport", true);
                    }
                    return chain.proceed();
                });
            }
        }

        for (Method m : XiaomiEngineConfig.findMethodsByName(injector, "customizeBottomViewColor")) {
            XiaomiEngineConfig.hook(xposed, m, chain -> handleCustomizeBottomViewColor(chain, sActivePhraseCl));
        }

        Class<?> switchListener = XiaomiEngineConfig.findClass(
                INJECTOR_CLASS + "$MiuiSwitchInputMethodListener", fwCl);
        if (switchListener != null) {
            for (Method m : XiaomiEngineConfig.findMethodsByName(switchListener, "deleteNotSupportIme")) {
                XiaomiEngineConfig.hook(xposed, m, chain -> null);
            }
        }
    }

    private static void hookHideImeNavButtons(XposedInterface xposed, ClassLoader fwCl) {
        Class<?> imsCls = XiaomiEngineConfig.findClass("android.inputmethodservice.InputMethodService", fwCl);
        if (imsCls == null) return;
        for (Method m : XiaomiEngineConfig.findMethodsByName(imsCls, "hideImeRenderGesturalNavButtons")) {
            XiaomiEngineConfig.hook(xposed, m, chain -> {
                Boolean available = sHyperOsAvailable;
                if (available == null) {
                    Context ctx = chain.getThisObject() instanceof Context c ? c : null;
                    if (ctx == null) ctx = XiaomiSlotActions.currentIms();
                    if (ctx == null) ctx = currentApplicationContext();
                    if (ctx != null) {
                        available = isHyperOsBarAvailable(ctx);
                    }
                }
                if (Boolean.TRUE.equals(available)) {
                    return Boolean.TRUE;
                }
                return chain.proceed();
            });
        }
    }

    private static void hookModuleDexLoader(XposedInterface xposed, ClassLoader fwCl) {
        Class<?> modMgr = XiaomiEngineConfig.findClass(MODULES_CLASS, fwCl);
        if (modMgr == null) return;

        // Attach immediately if the HyperOS plugin DEX was already loaded before installKeyboard ran.
        tryAttachAlreadyLoadedPlugin(xposed, modMgr, fwCl);

        Method loadDex = XiaomiEngineConfig.findMethod(modMgr, "loadDex", ClassLoader.class, String.class);
        if (loadDex == null) return;

        XiaomiEngineConfig.hook(xposed, loadDex, chain -> {
            Object res = chain.proceed();
            if (res instanceof ClassLoader resCl) {
                onPluginClassLoaderReady(xposed, resCl);
            }
            if (!chain.getArgs().isEmpty() && chain.getArg(0) instanceof ClassLoader argCl) {
                onPluginClassLoaderReady(xposed, argCl);
            }
            return res;
        });
    }

    private static void tryAttachAlreadyLoadedPlugin(XposedInterface xposed, Class<?> modMgr, ClassLoader fwCl) {
        onPluginClassLoaderReady(xposed, fwCl);
        try {
            ClassLoader tccl = Thread.currentThread().getContextClassLoader();
            if (tccl != null && tccl != fwCl) {
                onPluginClassLoaderReady(xposed, tccl);
            }
        } catch (Throwable ignored) { }
        try {
            for (Field f : modMgr.getDeclaredFields()) {
                if (!Modifier.isStatic(f.getModifiers())) continue;
                f.setAccessible(true);
                Object v = f.get(null);
                if (v instanceof ClassLoader cl) {
                    onPluginClassLoaderReady(xposed, cl);
                } else if (v instanceof Map<?, ?> map) {
                    for (Object val : map.values()) {
                        if (val instanceof ClassLoader cl) {
                            onPluginClassLoaderReady(xposed, cl);
                        }
                    }
                }
            }
        } catch (Throwable ignored) { }
    }

    private static void onPluginClassLoaderReady(XposedInterface xposed, ClassLoader cl) {
        if (cl == null) return;
        // Verify InputMethodBottomManager actually lives in this ClassLoader BEFORE marking it hooked,
        // so unrelated module DEX loads never lock out future com.miui.phrase loads.
        Class<?> mgrCls = XiaomiEngineConfig.findClass("com.miui.inputmethod.InputMethodBottomManager", cl);
        if (mgrCls == null) return;
        ClassLoader ownerCl = mgrCls.getClassLoader();
        if (ownerCl == null) ownerCl = cl;
        if (!HOOKED_LOADERS.add(ownerCl)) return;

        sActivePhraseCl = ownerCl;
        XiaomiSlotActions.bindClassLoader(ownerCl);
        hookPluginClasses(xposed, ownerCl, mgrCls);
        XiaomiClipboardEngine.installKeyboard(xposed, ownerCl, null);
        XiaomiEngineConfig.info(xposed, "bar engine: plugin hooks attached");
    }

    // ---- Plugin ClassLoader Hooks (com.miui.inputmethod.*) ----

    private static void hookPluginClasses(XposedInterface xposed, ClassLoader cl, Class<?> mgrCls) {
        Class<?> utilCls = XiaomiEngineConfig.findClass("com.miui.inputmethod.InputMethodUtil", cl);
        Class<?> settingsPopupCls = XiaomiEngineConfig.findClass(
                "com.miui.inputmethod.InputMethodBottomIconSettingsView", cl);
        Class<?> longClickCls = XiaomiEngineConfig.findClass(
                "com.miui.inputmethod.SwitchFunctionLongClickListener", cl);
        Class<?> clipPopupCls = XiaomiEngineConfig.findClass(
                "com.miui.inputmethod.InputMethodClipboardPhrasePopupView", cl);
        Class<?> switchPopupCls = XiaomiEngineConfig.findClass(
                "com.miui.inputmethod.InputMethodSwitchPopupView", cl);

        // 1) Support checks & third-party IME enablement
        for (Method m : XiaomiEngineConfig.findMethodsByName(mgrCls, "isImeSupport")) {
            if (m.getReturnType() == boolean.class) {
                XiaomiEngineConfig.hook(xposed, m, chain -> Boolean.TRUE);
            }
        }
        for (Method m : XiaomiEngineConfig.findMethodsByName(mgrCls, "getSupportIme")) {
            XiaomiEngineConfig.hook(xposed, m, chain -> {
                Object helper = XiaomiEngineConfig.getStaticField(mgrCls, "sBottomViewHelper");
                Object immObj = XiaomiEngineConfig.getObjectField(helper, "mImm");
                if (immObj instanceof InputMethodManager imm) {
                    List<InputMethodInfo> enabled = imm.getEnabledInputMethodList();
                    if (enabled != null && !enabled.isEmpty()) {
                        return enabled;
                    }
                }
                return chain.proceed();
            });
        }
        for (Method m : XiaomiEngineConfig.findMethodsByName(mgrCls, "isXiaoAiEnable")) {
            if (m.getReturnType() == boolean.class) {
                XiaomiEngineConfig.hook(xposed, m, chain -> {
                    InputMethodService ims = XiaomiSlotActions.currentIms();
                    if (ims != null && !XiaomiGboardBridge.GBOARD_PKG.equals(ims.getPackageName())) {
                        return chain.proceed();
                    }
                    return ims != null ? Boolean.FALSE : chain.proceed();
                });
            }
        }
        Class<?> switchListener = XiaomiEngineConfig.findClass(
                "com.miui.inputmethod.InputMethodBottomManager$MiuiSwitchInputMethodListener", cl);
        if (switchListener != null) {
            for (Method m : XiaomiEngineConfig.findMethodsByName(switchListener, "deleteNotSupportIme")) {
                XiaomiEngineConfig.hook(xposed, m, chain -> null);
            }
        }

        // 2) Lifecycle: pre-init function titles, restore custom slots, stabilize slots, fix nav padding, sync glass/tint
        for (Method m : XiaomiEngineConfig.findMethodsByName(mgrCls, "addMiuiBottomViewInner")) {
            XiaomiEngineConfig.hook(xposed, m, chain -> {
                XiaomiArcMenu.dismissImmediate();
                Context ctx = !chain.getArgs().isEmpty() && chain.getArg(0) instanceof Context c ? c : null;
                ensureUtilInitialized(utilCls, ctx);
                Object res = chain.proceed();
                XiaomiSlotActions.refreshCustomSlots(ctx, cl);
                XiaomiSlotActions.stabilizeSlots(cl);
                fixPadding(cl);
                syncBarAppearance(cl);
                return res;
            });
        }
        for (Method m : XiaomiEngineConfig.findMethodsByName(mgrCls, "onWindowShown")) {
            XiaomiEngineConfig.hook(xposed, m, chain -> {
                Object res = chain.proceed();
                Object clipWin = XiaomiEngineConfig.getStaticField(mgrCls, "sClipboardWindow");
                if (!(clipWin instanceof PopupWindow pw) || !pw.isShowing()) {
                    clearAllBehindBarPopups();
                    XiaomiGlassHelper.restoreAllHiddenKeyboards();
                }
                Context ctx = resolveContext(mgrCls);
                ensureUtilInitialized(utilCls, ctx);
                XiaomiSlotActions.refreshCustomSlots(ctx, cl);
                XiaomiSlotActions.stabilizeSlots(cl);
                fixPadding(cl);
                syncBarAppearance(cl);
                return res;
            });
        }
        for (Method m : XiaomiEngineConfig.findMethodsByName(mgrCls, "onWindowHidden")) {
            XiaomiEngineConfig.hook(xposed, m, chain -> {
                XiaomiArcMenu.dismissImmediate();
                try {
                    return chain.proceed();
                } finally {
                    cancelPendingFixPadding();
                    cancelPendingBarTransparencyGuard();
                    XiaomiSlotActions.cancelPendingDimWatchers();
                    Object clipWin = XiaomiEngineConfig.getStaticField(mgrCls, "sClipboardWindow");
                    if (clipWin instanceof PopupWindow pw && pw.isShowing()) {
                        BehindBarState st = getBehindBarState(pw);
                        if (st != null && st.active) {
                            try { pw.dismiss(); } catch (Throwable ignored) { }
                        }
                    }
                    clearAllBehindBarPopups();
                    XiaomiGlassHelper.restoreAllHiddenKeyboards();
                    XiaomiEngineConfig.setOpaquePopupCoveringBar(false);
                }
            });
        }
        for (Method m : XiaomiEngineConfig.findMethodsByName(mgrCls, "setFunctionChanged")) {
            XiaomiEngineConfig.hook(xposed, m, chain -> {
                Object res = chain.proceed();
                if (!chain.getArgs().isEmpty() && chain.getArg(0) instanceof Context ctx) {
                    XiaomiSlotActions.afterFunctionChanged(ctx);
                } else {
                    XiaomiSlotActions.refreshCustomSlots(resolveContext(mgrCls), cl);
                    XiaomiSlotActions.stabilizeSlots(cl);
                }
                syncBarAppearance(cl);
                return res;
            });
        }

        // 3) Voice input & Gboard language switch
        for (Method m : XiaomiEngineConfig.findMethodsByName(mgrCls, "voiceInput")) {
            XiaomiEngineConfig.hook(xposed, m, chain -> {
                if (XiaomiSlotActions.thirdPartyVoice()) return null;
                return chain.proceed();
            });
        }
        Class<?> voiceListener = XiaomiEngineConfig.findClass(
                "com.miui.inputmethod.InputMethodBottomManager$MiuiVoiceInputListener", cl);
        if (voiceListener != null) {
            for (Method m : XiaomiEngineConfig.findMethodsByName(voiceListener, "onClick")) {
                XiaomiEngineConfig.hook(xposed, m, chain -> {
                    if (XiaomiSlotActions.thirdPartyVoice()) return null;
                    return chain.proceed();
                });
            }
        }
        for (Method m : XiaomiEngineConfig.findMethodsByName(mgrCls, "switchKeyboardLanguage")) {
            XiaomiEngineConfig.hook(xposed, m, chain -> {
                if (XiaomiSlotActions.thirdPartyLanguage()) return null;
                return chain.proceed();
            });
        }
        Class<?> langListener = XiaomiEngineConfig.findClass(
                "com.miui.inputmethod.InputMethodBottomManager$MiuiSwitchKeyboardLanguageListener", cl);
        if (langListener != null) {
            for (Method m : XiaomiEngineConfig.findMethodsByName(langListener, "onClick")) {
                XiaomiEngineConfig.hook(xposed, m, chain -> {
                    if (XiaomiSlotActions.thirdPartyLanguage()) return null;
                    return chain.proceed();
                });
            }
        }

        // 4) Bottom margin guard (touchableRegion expansion is owned solely by CompactBar)
        for (Method m : XiaomiEngineConfig.findMethodsByName(mgrCls, "setMiuiBottomMargin")) {
            XiaomiEngineConfig.hook(xposed, m, chain -> {
                Context ctx = !chain.getArgs().isEmpty() && chain.getArg(0) instanceof Context c ? c : null;
                if (XiaomiSlotActions.handleSetBottomMargin(ctx, cl)) {
                    return null;
                }
                return chain.proceed();
            });
        }

        // 5) Long-press arc menu + shared listener press-state reset
        if (longClickCls != null) {
            for (Method m : XiaomiEngineConfig.findMethodsByName(longClickCls, "onLongClick")) {
                XiaomiEngineConfig.hook(xposed, m, chain -> {
                    if (!chain.getArgs().isEmpty() && chain.getArg(0) instanceof View v) {
                        ensureUtilInitialized(utilCls, v.getContext());
                        if (XiaomiArcMenu.onLongClick(v, cl)) {
                            return Boolean.TRUE;
                        }
                    }
                    return chain.proceed();
                });
            }
            for (Method m : XiaomiEngineConfig.findMethodsByName(longClickCls, "onTouch")) {
                XiaomiEngineConfig.hook(xposed, m, chain -> {
                    if (chain.getArgs().size() >= 2
                            && chain.getArg(0) instanceof View v
                            && chain.getArg(1) instanceof MotionEvent ev) {
                        XiaomiSlotActions.resetListenerOnTouch(chain.getThisObject(), ev);
                        if (XiaomiArcMenu.onTouch(v, ev)) {
                            int action = ev.getActionMasked();
                            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                                v.setPressed(false);
                                XiaomiSlotActions.resetListenerOnTouch(chain.getThisObject(), ev);
                                return Boolean.FALSE;
                            }
                            return Boolean.TRUE;
                        }
                    }
                    return chain.proceed();
                });
            }
        }

        // 6) Functions list + 4-column grid picker
        if (utilCls != null) {
            for (Method m : XiaomiEngineConfig.findMethodsByName(utilCls, "initBottomFunctionRes")) {
                XiaomiEngineConfig.hook(xposed, m, chain -> {
                    Object res = chain.proceed();
                    if (!chain.getArgs().isEmpty() && chain.getArg(0) instanceof Context ctx) {
                        XiaomiSlotActions.extendFunctionList(ctx);
                    }
                    return res;
                });
            }
            for (Method m : XiaomiEngineConfig.findMethodsByName(utilCls, "getLeftBottomSelectValue")) {
                XiaomiEngineConfig.hook(xposed, m, chain -> {
                    Object res = chain.proceed();
                    return res instanceof String s ? XiaomiSlotActions.filterLeft(s) : res;
                });
            }
            for (Method m : XiaomiEngineConfig.findMethodsByName(utilCls, "getRightBottomSelectValue")) {
                XiaomiEngineConfig.hook(xposed, m, chain -> {
                    Object res = chain.proceed();
                    return res instanceof String s ? XiaomiSlotActions.filterRight(s) : res;
                });
            }
        }
        if (settingsPopupCls != null) {
            for (Method m : XiaomiEngineConfig.findMethodsByName(settingsPopupCls, "initPopupWindow")) {
                XiaomiEngineConfig.hook(xposed, m, chain -> {
                    Object res = chain.proceed();
                    if (chain.getThisObject() instanceof PopupWindow pw) {
                        ListView lv = findFirstListView(pw.getContentView());
                        if (lv != null) {
                            XiaomiSlotActions.fitFunctionList(lv, pw);
                            if (XiaomiGlassHelper.isGlassModeOn() && lv.getParent() instanceof View inside) {
                                XiaomiGlassHelper.applyFloatingPopupGlass(
                                        pw, inside, isActiveDarkMode(inside.getContext()), 22.0f);
                            }
                        }
                    }
                    return res;
                });
            }
        }

        // 7) Bar color / single-piece glass protection (incl. white-toast pixel-sampling guard) + popups
        hookColorAndPopups(xposed, cl, mgrCls, clipPopupCls, switchPopupCls);
    }

    private static Object handleCustomizeBottomViewColor(
            XposedInterface.Chain chain, ClassLoader cl) throws Throwable {
        if (XiaomiEngineConfig.shouldKeepBarTransparent()) {
            if (cl != null) {
                syncBarAppearance(cl);
            }
            return null;
        }
        Class<?> mgrCls = cl != null
                ? XiaomiEngineConfig.findClass("com.miui.inputmethod.InputMethodBottomManager", cl) : null;
        boolean dark = resolveDarkMode(mgrCls);
        List<Object> args = chain.getArgs();
        if (args != null && !args.isEmpty()) {
            int unpressed = dark ? ICON_DARK_UNPRESSED : ICON_LIGHT_UNPRESSED;
            int pressed = dark ? ICON_DARK_PRESSED : ICON_LIGHT_PRESSED;
            if (args.size() >= 4 && args.get(0) instanceof Boolean) {
                int bg = args.get(1) instanceof Integer i ? i : 0;
                int icon = args.get(2) instanceof Integer i ? i : 0;
                boolean bgBad = bg != 0 && isArgbColor(bg) && isMismatchedBarColor(bg, dark);
                boolean iconBad = icon != 0 && isArgbColor(icon) && (XiaomiEngineConfig.isDarkColor(icon) == dark);
                if (bgBad || iconBad) {
                    int panelColor = XiaomiEngineConfig.getEffectiveThemeColor(resolveContext(mgrCls), dark) | 0xFF000000;
                    Object[] patched = args.toArray();
                    patched[0] = Boolean.TRUE;
                    patched[1] = bgBad ? panelColor : bg;
                    patched[2] = unpressed;
                    patched[3] = pressed;
                    syncPhraseThemeFollow(mgrCls, dark);
                    return chain.proceed(patched);
                }
            } else {
                Object[] patched = args.toArray();
                int panelColor = XiaomiEngineConfig.getEffectiveThemeColor(resolveContext(mgrCls), dark) | 0xFF000000;
                int colorSlot = 0;
                boolean needsPatch = false;
                for (int idx = 0; idx < patched.length; idx++) {
                    if (patched[idx] instanceof Integer c && isArgbColor(c)) {
                        if (colorSlot == 0) {
                            if (isMismatchedBarColor(c, dark)) {
                                patched[idx] = panelColor;
                                needsPatch = true;
                            }
                        } else if (XiaomiEngineConfig.isDarkColor(c) == dark) {
                            patched[idx] = (colorSlot == 1) ? unpressed : pressed;
                            needsPatch = true;
                        }
                        colorSlot++;
                    }
                }
                if (needsPatch) {
                    syncPhraseThemeFollow(mgrCls, dark);
                    Object res = chain.proceed(patched);
                    if (cl != null) applyAuthoritativeIcons(cl, mgrCls, dark);
                    return res;
                }
            }
        }
        return chain.proceed();
    }

    private static void hookColorAndPopups(
            XposedInterface xposed,
            ClassLoader cl,
            Class<?> mgrCls,
            Class<?> clipPopupCls,
            Class<?> switchPopupCls) {
        for (Method m : XiaomiEngineConfig.findMethodsByName(mgrCls, "setBottomColor")) {
            XiaomiEngineConfig.hook(xposed, m, chain -> {
                boolean dark = resolveDarkMode(mgrCls);
                if (XiaomiEngineConfig.shouldKeepBarTransparent()) {
                    applyTransparentGlassBarColors(cl);
                    return null;
                }

                List<Object> args = chain.getArgs();
                if (args.size() < 4) {
                    // Guard 1..3-arg overloads: first ARGB arg is background, subsequent ARGB args are icons.
                    boolean bad = false;
                    Object[] patched = args.toArray();
                    int panelColor = XiaomiEngineConfig.getEffectiveThemeColor(resolveContext(mgrCls), dark) | 0xFF000000;
                    int unpressedColor = dark ? ICON_DARK_UNPRESSED : ICON_LIGHT_UNPRESSED;
                    int pressedColor = dark ? ICON_DARK_PRESSED : ICON_LIGHT_PRESSED;
                    int colorSlot = 0;
                    for (int i = 0; i < patched.length; i++) {
                        if (patched[i] instanceof Integer c && isArgbColor(c)) {
                            if (colorSlot == 0) {
                                if (isMismatchedBarColor(c, dark)) {
                                    patched[i] = panelColor;
                                    bad = true;
                                }
                            } else if (XiaomiEngineConfig.isDarkColor(c) == dark) {
                                patched[i] = (colorSlot == 1) ? unpressedColor : pressedColor;
                                bad = true;
                            }
                            colorSlot++;
                        }
                    }
                    syncPhraseThemeFollow(mgrCls, dark);
                    if (bad) {
                        Object res = chain.proceed(patched);
                        applyAuthoritativeIcons(cl, mgrCls, dark);
                        return res;
                    }
                    return chain.proceed();
                }

                int bg = args.get(1) instanceof Integer i ? i : 0;
                int unpressed = args.get(2) instanceof Integer i ? i : 0;
                int pressed = args.get(3) instanceof Integer i ? i : 0;

                boolean bgMismatched = bg != 0 && isMismatchedBarColor(bg, dark);
                boolean iconsMismatched = unpressed != 0 && (XiaomiEngineConfig.isDarkColor(unpressed) == dark);

                if (bg != 0 && !bgMismatched && !XiaomiEngineConfig.isGlassTheme()) {
                    XiaomiEngineConfig.setActivePanelColor(bg);
                }

                if (XiaomiEngineConfig.isOpaquePopupCoveringBar()
                        || bgMismatched
                        || iconsMismatched
                        || XiaomiEngineConfig.isGlassTheme()) {
                    int panelColor = XiaomiEngineConfig.getEffectiveThemeColor(resolveContext(mgrCls), dark) | 0xFF000000;
                    Object[] patched = args.toArray();
                    patched[0] = Boolean.TRUE;
                    patched[1] = panelColor;
                    patched[2] = dark ? ICON_DARK_UNPRESSED : ICON_LIGHT_UNPRESSED;
                    patched[3] = dark ? ICON_DARK_PRESSED : ICON_LIGHT_PRESSED;
                    syncPhraseThemeFollow(mgrCls, dark);
                    return chain.proceed(patched);
                }

                syncPhraseThemeFollow(mgrCls, dark);
                return chain.proceed();
            });
        }

        for (Method m : XiaomiEngineConfig.findMethodsByName(mgrCls, "customizeBottomViewColor")) {
            XiaomiEngineConfig.hook(xposed, m, chain -> handleCustomizeBottomViewColor(chain, cl));
        }

        // Guard any other HyperOS bottom-view color/background mutators (e.g. phrase-panel dark fill).
        for (Method m : mgrCls.getDeclaredMethods()) {
            if (m.isSynthetic() || m.isBridge()) continue;
            String name = m.getName();
            if ("setBottomColor".equals(name) || "customizeBottomViewColor".equals(name)) continue;
            String lower = name.toLowerCase(Locale.ROOT);
            if (lower.startsWith("get") || lower.startsWith("is")) continue;
            if (lower.contains("bottomcolor")
                    || lower.contains("bottomviewcolor")
                    || lower.contains("bottombackground")
                    || lower.contains("bottomviewbackground")
                    || lower.contains("phrasepanelbottom")
                    || lower.contains("phrasebottom")) {
                XiaomiEngineConfig.hook(xposed, m, chain -> {
                    Object res = chain.proceed();
                    if (XiaomiEngineConfig.shouldKeepBarTransparent()) {
                        applyTransparentGlassBarColors(cl);
                    }
                    return res;
                });
            }
        }

        // Guard HyperOS's custom InputMethodBottomView background overrides (never global android.view.View).
        Class<?> bottomViewCls = XiaomiEngineConfig.findClass("com.miui.inputmethod.InputMethodBottomView", cl);
        if (bottomViewCls != null) {
            for (Method m : bottomViewCls.getDeclaredMethods()) {
                if (m.isSynthetic() || m.isBridge() || Modifier.isStatic(m.getModifiers())) continue;
                String name = m.getName();
                if ("setBackgroundColor".equals(name) || "setBackgroundResource".equals(name)) {
                    XiaomiEngineConfig.hook(xposed, m, chain -> {
                        if (XiaomiEngineConfig.shouldKeepBarTransparent()) {
                            applyTransparentGlassBarColors(cl);
                            return null;
                        }
                        return chain.proceed();
                    });
                } else if ("setBackground".equals(name) || "setBackgroundDrawable".equals(name)) {
                    XiaomiEngineConfig.hook(xposed, m, chain -> {
                        if (XiaomiEngineConfig.shouldKeepBarTransparent()) {
                            Object arg0 = !chain.getArgs().isEmpty() ? chain.getArg(0) : null;
                            if (!(arg0 instanceof Drawable d && isProtectedGlassBarDrawable(d))) {
                                Object self = chain.getThisObject();
                                if (self instanceof View v && isProtectedGlassBarDrawable(v.getBackground())) {
                                    return null;
                                }
                                Object[] patched = chain.getArgs().toArray();
                                if (patched.length > 0) {
                                    patched[0] = new TransparentBarGuardDrawable(cl);
                                    return chain.proceed(patched);
                                }
                                return null;
                            }
                        }
                        return chain.proceed();
                    });
                }
            }
        }

        for (Method m : XiaomiEngineConfig.findMethodsByName(mgrCls, "setMiuiPhraseThemeFollowInputMethod")) {
            XiaomiEngineConfig.hook(xposed, m, chain -> {
                if (!chain.getArgs().isEmpty()) {
                    Object[] patched = chain.getArgs().toArray();
                    patched[0] = resolveDarkMode(mgrCls) ? 2 : 1;
                    return chain.proceed(patched);
                }
                return chain.proceed();
            });
        }

        for (Method m : XiaomiEngineConfig.findMethodsByName(mgrCls, "createPhraseFollowThemeContext")) {
            XiaomiEngineConfig.hook(xposed, m, chain -> {
                syncPhraseThemeFollow(mgrCls, resolveDarkMode(mgrCls));
                return chain.proceed();
            });
        }

        String[] popupOpeners = {"clickBottomIconSetting", "clickSwitchIme", "showClipBoard"};
        for (String opener : popupOpeners) {
            for (Method m : XiaomiEngineConfig.findMethodsByName(mgrCls, opener)) {
                XiaomiEngineConfig.hook(xposed, m, chain -> {
                    syncPhraseThemeFollow(mgrCls, resolveDarkMode(mgrCls));
                    Object res = chain.proceed();
                    if (XiaomiGlassHelper.isGlassModeOn()) {
                        XiaomiEngineConfig.setOpaquePopupCoveringBar(false);
                        syncBarAppearance(cl);
                        schedulePopupBarTransparencyGuard(cl);
                    }
                    return res;
                });
            }
        }

        if (clipPopupCls != null) {
            sClipPopupClass = clipPopupCls;
            hookPopupWindowForBehindBar(xposed);
            for (Method m : XiaomiEngineConfig.findMethodsByName(clipPopupCls, "initPopupWindow")) {
                XiaomiEngineConfig.hook(xposed, m, chain -> {
                    Object res = chain.proceed();
                    onPopupShown(chain.getThisObject(), cl);
                    return res;
                });
            }
            for (Method m : clipPopupCls.getDeclaredMethods()) {
                if (m.isSynthetic() || m.isBridge() || Modifier.isStatic(m.getModifiers())) continue;
                String name = m.getName();
                if ("showAsDropDown".equals(name)
                        || "show".equals(name)
                        || "showPopupWindow".equals(name)
                        || "onShow".equals(name)) {
                    XiaomiEngineConfig.hook(xposed, m, chain -> {
                        Object self = chain.getThisObject();
                        if (XiaomiGlassHelper.isGlassModeOn()) {
                            XiaomiGlassHelper.hideKeyboardForPopup(self, cl);
                        }
                        Object res = chain.proceed();
                        if (XiaomiGlassHelper.isGlassModeOn()) {
                            XiaomiEngineConfig.setOpaquePopupCoveringBar(false);
                            View surface = extractPopupSurface(self);
                            if (surface != null) {
                                XiaomiGlassHelper.applyClipboardPopupGlass(
                                        self, surface, isActiveDarkMode(surface.getContext()), cl);
                                watchClipboardSurfaceBarTransparency(self, surface, cl);
                            }
                            syncBarAppearance(cl);
                            schedulePopupBarTransparencyGuard(cl);
                        }
                        return res;
                    });
                }
            }
            for (Method m : XiaomiEngineConfig.findMethodsByName(clipPopupCls, "setPhraseBackgroundDarkTheme")) {
                XiaomiEngineConfig.hook(xposed, m, chain -> {
                    Object res;
                    if (!chain.getArgs().isEmpty()) {
                        Object[] patched = chain.getArgs().toArray();
                        patched[0] = resolveDarkMode(mgrCls) ? 2 : 1;
                        res = chain.proceed(patched);
                    } else {
                        res = chain.proceed();
                    }
                    if (XiaomiGlassHelper.isGlassModeOn()) {
                        XiaomiEngineConfig.setOpaquePopupCoveringBar(false);
                        XiaomiGlassHelper.hideKeyboardForPopup(chain.getThisObject(), cl);
                        View surface = extractPopupSurface(chain.getThisObject());
                        if (surface != null) {
                            XiaomiGlassHelper.applyClipboardPopupGlass(
                                    chain.getThisObject(), surface, isActiveDarkMode(surface.getContext()), cl);
                            watchClipboardSurfaceBarTransparency(chain.getThisObject(), surface, cl);
                        }
                        syncBarAppearance(cl);
                        schedulePopupBarTransparencyGuard(cl);
                    } else {
                        applySheetTint(chain.getThisObject());
                    }
                    return res;
                });
            }
            for (Method m : XiaomiEngineConfig.findMethodsByName(clipPopupCls, "dismiss")) {
                XiaomiEngineConfig.hook(xposed, m, chain -> {
                    Object self = chain.getThisObject();
                    releaseBehindBarPopup(self, false);
                    Object res = chain.proceed();
                    if (self instanceof PopupWindow pw) {
                        restoreClipboardViewsFromBehindBar(pw);
                    }
                    XiaomiGlassHelper.restoreKeyboardForPopup(self);
                    XiaomiEngineConfig.setOpaquePopupCoveringBar(false);
                    syncBarAppearance(cl);
                    if (XiaomiEngineConfig.shouldKeepBarTransparent()) {
                        schedulePopupBarTransparencyGuard(cl);
                    }
                    return res;
                });
            }
        }

        if (switchPopupCls != null) {
            for (Method m : XiaomiEngineConfig.findMethodsByName(switchPopupCls, "initPopupWindow")) {
                XiaomiEngineConfig.hook(xposed, m, chain -> {
                    Object res = chain.proceed();
                    styleSwitchPopup(chain.getThisObject());
                    return res;
                });
            }
            for (Method m : XiaomiEngineConfig.findMethodsByName(switchPopupCls, "dismiss")) {
                XiaomiEngineConfig.hook(xposed, m, chain -> {
                    Object res = chain.proceed();
                    XiaomiGlassHelper.restoreKeyboardForPopup(chain.getThisObject());
                    XiaomiEngineConfig.setOpaquePopupCoveringBar(false);
                    syncBarAppearance(cl);
                    return res;
                });
            }
        }
    }

    private static boolean isArgbColor(int value) {
        return (value >>> 24) >= 0x80;
    }

    private static boolean isMismatchedBarColor(int color, boolean dark) {
        if (XiaomiEngineConfig.isDarkColor(color) != dark) {
            return true;
        }
        return (XiaomiEngineConfig.isGlassActive() || XiaomiEngineConfig.isGlassTheme())
                && XiaomiEngineConfig.isVividColor(color);
    }

    private static void onPopupShown(Object popup, ClassLoader cl) {
        boolean glassOn = XiaomiGlassHelper.isGlassModeOn();
        XiaomiEngineConfig.setOpaquePopupCoveringBar(!glassOn);
        syncBarAppearance(cl);
        if (glassOn) {
            XiaomiGlassHelper.hideKeyboardForPopup(popup, cl);
            View surface = extractPopupSurface(popup);
            if (surface != null) {
                XiaomiGlassHelper.applyClipboardPopupGlass(
                        popup, surface, isActiveDarkMode(surface.getContext()), cl);
                watchClipboardSurfaceBarTransparency(popup, surface, cl);
            }
            syncBarAppearance(cl);
            schedulePopupBarTransparencyGuard(cl);
        } else {
            applySheetTint(popup);
        }
    }

    private static void watchClipboardSurfaceBarTransparency(Object popup, View surface, ClassLoader cl) {
        if (surface == null || cl == null) return;
        if (popup != null) {
            surface.setTag(TAG_CLIP_POPUP_REF, new WeakReference<>(popup));
        }
        if (surface.getTag(TAG_CLIP_SURFACE_WATCHED) != null) return;
        surface.setTag(TAG_CLIP_SURFACE_WATCHED, Boolean.TRUE);
        surface.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(View v) {
                Object ref = v.getTag(TAG_CLIP_POPUP_REF);
                Object curPopup = ref instanceof WeakReference<?> wr ? wr.get() : null;
                if (XiaomiGlassHelper.isGlassModeOn()) {
                    XiaomiEngineConfig.setOpaquePopupCoveringBar(false);
                    syncBarAppearance(cl);
                    schedulePopupBarTransparencyGuard(cl);
                    if (curPopup instanceof PopupWindow pw) {
                        BehindBarState st = getBehindBarState(pw);
                        if (st != null && st.active) {
                            verifyBehindBarWindowLayout(pw, v, st);
                            extendClipboardViewsForBehindBar(pw, st.origPopupHeight, st.targetFullHeight, st.barHeight);
                            CompactBar.requestImeInsetsRefresh();
                        }
                    }
                }
            }

            @Override
            public void onViewDetachedFromWindow(View v) {
                Object ref = v.getTag(TAG_CLIP_POPUP_REF);
                Object curPopup = ref instanceof WeakReference<?> wr ? wr.get() : null;
                if (curPopup != null) {
                    releaseBehindBarPopup(curPopup, true);
                }
            }
        });
        surface.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (!v.isAttachedToWindow()) return;
            boolean sizeChanged = (r - l) != (or - ol) || (b - t) != (ob - ot);
            if (!sizeChanged) return;
            if (XiaomiEngineConfig.shouldKeepBarTransparent()) {
                syncBarAppearance(cl);
            }
            Object ref = v.getTag(TAG_CLIP_POPUP_REF);
            Object curPopup = ref instanceof WeakReference<?> wr ? wr.get() : null;
            if (curPopup instanceof PopupWindow pw) {
                BehindBarState st = getBehindBarState(pw);
                if (st != null && st.active) {
                    if (v.isInLayout()) {
                        if (!Boolean.TRUE.equals(v.getTag(TAG_EXTEND_POSTED))) {
                            v.setTag(TAG_EXTEND_POSTED, Boolean.TRUE);
                            v.post(() -> {
                                v.setTag(TAG_EXTEND_POSTED, null);
                                BehindBarState live = getBehindBarState(pw);
                                if (live != null && live.active && v.isAttachedToWindow()) {
                                    extendClipboardViewsForBehindBar(
                                            pw, live.origPopupHeight, live.targetFullHeight, live.barHeight);
                                }
                            });
                        }
                    } else {
                        extendClipboardViewsForBehindBar(pw, st.origPopupHeight, st.targetFullHeight, st.barHeight);
                    }
                }
            }
        });
    }

    // ---- Full-Height Behind-Bottom-Bar Clipboard Popup (TYPE_APPLICATION_MEDIA_OVERLAY) ----

    private static boolean isClipboardPopupInstance(Object obj) {
        Class<?> cls = sClipPopupClass;
        return cls != null && obj != null && cls.isInstance(obj);
    }

    private static boolean isFloatingClipboardPopup(Object popup) {
        int clipType = XiaomiEngineConfig.getIntField(popup, "isClipBoardType", -1);
        return clipType == 3 || XiaomiEngineConfig.getBooleanField(popup, "isHiddenFloatImeService", false);
    }

    private static boolean shouldUseBehindBarClipboard(Object popup, ClassLoader cl) {
        if (sBehindBarRejected || !(popup instanceof PopupWindow)) return false;
        if (!XiaomiGlassHelper.isGlassModeOn()) return false;
        if (isFloatingClipboardPopup(popup)) return false;
        return resolveLiveBarHeightPx(cl) > 0;
    }

    private static int resolveLiveBarHeightPx(ClassLoader cl) {
        int h = 0;
        try {
            h = CompactBar.getLiveBarHeightPx();
        } catch (Throwable ignored) { }
        View bar = cl != null ? resolveBottomView(cl) : null;
        if (bar != null && bar.isAttachedToWindow() && bar.isShown() && bar.getHeight() > 0) {
            if (h <= 0) h = bar.getHeight();
            try {
                int navInset = resolveNavInset(bar);
                boolean tallTaskbar = isLargeTabletTaskbar(bar, navInset);
                bar.getLocationOnScreen(SCRATCH_LOC);
                int barTop = SCRATCH_LOC[1];
                View root = bar.getRootView();
                if (root != null && root.getHeight() > 0) {
                    int rootBottom = screenBottom(root);
                    int effectiveBottom = tallTaskbar ? Math.max(barTop + h, rootBottom - navInset) : rootBottom;
                    int geom = effectiveBottom - barTop;
                    float density = bar.getResources().getDisplayMetrics().density;
                    if (geom > h && geom <= Math.round(120.0f * density)) {
                        h = geom;
                    }
                }
            } catch (Throwable ignored) { }
        }
        return h;
    }

    private static int resolveNavInsetForBar(ClassLoader cl) {
        View bar = cl != null ? resolveBottomView(cl) : null;
        if (bar != null) {
            int inset = resolveNavInset(bar);
            if (inset > 0) return inset;
        }
        ViewGroup frame = cl != null ? resolveInputFrame(cl) : null;
        return frame != null ? resolveNavInset(frame) : 0;
    }

    private static int resolveBehindBarTargetY(ClassLoader cl, int navInset) {
        View bar = cl != null ? resolveBottomView(cl) : null;
        if (bar != null && isLargeTabletTaskbar(bar, navInset)) {
            return navInset;
        }
        return 0;
    }

    private static int readScreenHeightPx(ClassLoader cl) {
        View bar = cl != null ? resolveBottomView(cl) : null;
        try {
            Resources res = bar != null ? bar.getResources() : Resources.getSystem();
            return res != null ? res.getDisplayMetrics().heightPixels : 0;
        } catch (Throwable ignored) {
            return 0;
        }
    }

    private static int readScreenOrientation(ClassLoader cl) {
        View bar = cl != null ? resolveBottomView(cl) : null;
        try {
            Resources res = bar != null ? bar.getResources() : Resources.getSystem();
            return res != null ? res.getConfiguration().orientation : Configuration.ORIENTATION_UNDEFINED;
        } catch (Throwable ignored) {
            return Configuration.ORIENTATION_UNDEFINED;
        }
    }

    private static int readFullScreenHeightPx(ClassLoader cl) {
        View bar = cl != null ? resolveBottomView(cl) : null;
        if (Build.VERSION.SDK_INT >= 30 && bar != null) {
            try {
                WindowManager wm = bar.getContext().getSystemService(WindowManager.class);
                if (wm != null) {
                    int h = wm.getMaximumWindowMetrics().getBounds().height();
                    if (h > 0) return h;
                }
            } catch (Throwable ignored) { }
        }
        return readScreenHeightPx(cl);
    }

    private static int computeBehindBarFullHeight(
            ClassLoader cl, int baseHeight, int extraBottom, int targetY) {
        if (baseHeight <= 0) return baseHeight;
        int kbHeight = XiaomiHyperMaterial.getDockedKeyboardHeightFromScreenBottomPx();
        int screenH = readFullScreenHeightPx(cl);
        int desired;
        if (kbHeight > 0 && screenH > 0
                && kbHeight >= Math.round(screenH * 0.20f)
                && kbHeight <= Math.round(screenH * 0.75f)) {
            int adjusted = kbHeight - Math.max(0, targetY);
            desired = adjusted > 0 ? adjusted : (baseHeight + extraBottom);
        } else {
            desired = baseHeight + extraBottom;
        }
        return clampBehindBarPopupHeight(cl, desired, targetY);
    }

    private static int clampBehindBarPopupHeight(ClassLoader cl, int desiredHeight, int targetY) {
        if (desiredHeight <= 0) return desiredHeight;
        View bar = cl != null ? resolveBottomView(cl) : null;
        if (bar != null) {
            try {
                int screenH = bar.getResources().getDisplayMetrics().heightPixels;
                float density = bar.getResources().getDisplayMetrics().density;
                int maxH = screenH - Math.max(0, targetY) - Math.round(48.0f * density);
                if (maxH > 0 && desiredHeight > maxH) {
                    return maxH;
                }
            } catch (Throwable ignored) { }
        }
        return desiredHeight;
    }

    private static BehindBarState getBehindBarState(Object popup) {
        if (popup == null) return null;
        synchronized (BEHIND_BAR_STATES) {
            return BEHIND_BAR_STATES.get(popup);
        }
    }

    private static BehindBarState getOrCreateBehindBarState(Object popup) {
        synchronized (BEHIND_BAR_STATES) {
            BehindBarState st = BEHIND_BAR_STATES.get(popup);
            if (st == null) {
                st = new BehindBarState();
                BEHIND_BAR_STATES.put(popup, st);
            }
            return st;
        }
    }

    private static void hookPopupWindowForBehindBar(XposedInterface xposed) {
        if (sPopupWindowHooksInstalled || xposed == null) return;
        sPopupWindowHooksInstalled = true;

        Method showAtLoc = XiaomiEngineConfig.findMethod(
                PopupWindow.class, "showAtLocation", View.class, int.class, int.class, int.class);
        if (showAtLoc != null) {
            XiaomiEngineConfig.hook(xposed, showAtLoc, chain -> handleClipboardShowAtLocation(chain));
        }

        Method invokePopup = XiaomiEngineConfig.findMethod(
                PopupWindow.class, "invokePopup", WindowManager.LayoutParams.class);
        if (invokePopup != null) {
            XiaomiEngineConfig.hook(xposed, invokePopup, chain -> handleClipboardInvokePopup(chain));
        }

        Method update5 = XiaomiEngineConfig.findMethod(
                PopupWindow.class, "update", int.class, int.class, int.class, int.class, boolean.class);
        if (update5 != null) {
            XiaomiEngineConfig.hook(xposed, update5, chain -> {
                Object self = chain.getThisObject();
                if (isClipboardPopupInstance(self) && self instanceof PopupWindow pw) {
                    BehindBarState st = getBehindBarState(pw);
                    if (st != null && st.active && !st.inUpdate) {
                        st.inUpdate = true;
                        try {
                            ClassLoader cl = sActivePhraseCl;
                            Object[] args = chain.getArgs().toArray();
                            boolean patched = false;
                            int curScreenH = readScreenHeightPx(cl);
                            int curOrient = readScreenOrientation(cl);
                            boolean screenChanged = (curScreenH > 0 && st.screenHeight > 0 && curScreenH != st.screenHeight)
                                    || (curOrient != Configuration.ORIENTATION_UNDEFINED
                                            && st.orientation != Configuration.ORIENTATION_UNDEFINED
                                            && curOrient != st.orientation);
                            int incomingH = args.length >= 4 && args[3] instanceof Integer ih ? ih : -1;
                            boolean isNewHeight = incomingH > 0
                                    && incomingH != st.targetFullHeight
                                    && incomingH != st.lastAppliedFullHeight
                                    && incomingH != st.origPopupHeight;
                            if (screenChanged || isNewHeight) {
                                if (screenChanged) {
                                    restoreClipboardViewsFromBehindBar(pw);
                                }
                                int barHeight = resolveLiveBarHeightPx(cl);
                                int navInset = resolveNavInsetForBar(cl);
                                int targetY = resolveBehindBarTargetY(cl, navInset);
                                int baseH = isNewHeight ? incomingH : st.origPopupHeight;
                                int extraBottom = computeBehindBarExtraBottom(st.origShowY, navInset, barHeight, targetY);
                                int fullHeight = computeBehindBarFullHeight(cl, baseH, extraBottom, targetY);
                                if (barHeight > 0) st.barHeight = barHeight;
                                st.origPopupHeight = baseH;
                                st.extraBottom = extraBottom;
                                st.targetY = targetY;
                                st.targetFullHeight = fullHeight;
                                st.lastAppliedFullHeight = fullHeight;
                                st.screenHeight = curScreenH;
                                st.orientation = curOrient;
                                extendClipboardViewsForBehindBar(pw, baseH, fullHeight, st.barHeight);
                            }
                            if (args.length >= 2 && args[1] instanceof Integer y && y != st.targetY) {
                                args[1] = st.targetY;
                                patched = true;
                            }
                            if (st.targetX >= 0 && st.targetWidth > 0 && args.length >= 3) {
                                if (screenChanged) {
                                    int[] span = resolveImeHorizontalSpan();
                                    if (span != null) {
                                        st.targetX = span[0];
                                        st.targetWidth = span[1];
                                    }
                                }
                                if (args[0] instanceof Integer x && x != st.targetX) {
                                    args[0] = st.targetX;
                                    patched = true;
                                }
                                if (args[2] instanceof Integer w && w >= 0 && w != st.targetWidth) {
                                    args[2] = st.targetWidth;
                                    patched = true;
                                }
                            }
                            if (args.length >= 4 && args[3] instanceof Integer h
                                    && h > 0 && st.targetFullHeight > 0 && h != st.targetFullHeight) {
                                args[3] = st.targetFullHeight;
                                patched = true;
                            }
                            return patched ? chain.proceed(args) : chain.proceed();
                        } finally {
                            st.inUpdate = false;
                        }
                    }
                }
                return chain.proceed();
            });
        }

        Method dismissM = XiaomiEngineConfig.findMethod(PopupWindow.class, "dismiss");
        if (dismissM != null) {
            XiaomiEngineConfig.hook(xposed, dismissM, chain -> {
                Object self = chain.getThisObject();
                if (isClipboardPopupInstance(self)) {
                    releaseBehindBarPopup(self, false);
                }
                Object res = chain.proceed();
                if (isClipboardPopupInstance(self) && self instanceof PopupWindow pw) {
                    restoreClipboardViewsFromBehindBar(pw);
                }
                return res;
            });
        }
    }

    private static int computeBehindBarExtraBottom(int origY, int navInset, int barHeight, int targetY) {
        if (targetY > 0) {
            // Tablet tall taskbar protected at bottom: popup starts above taskbar (y = targetY),
            // so only grow downward across the HyperOS bottom bar height.
            return origY > 0 ? Math.max(origY, barHeight) : 0;
        }
        int origOffsetFromBottom = navInset + Math.max(0, origY);
        if (origY > 0) {
            return Math.abs(origOffsetFromBottom - barHeight) <= 20
                    ? barHeight
                    : Math.max(origOffsetFromBottom, barHeight);
        }
        return navInset > 0 ? navInset : 0;
    }

    private static Object handleClipboardShowAtLocation(XposedInterface.Chain chain) throws Throwable {
        Object self = chain.getThisObject();
        if (!isClipboardPopupInstance(self) || !(self instanceof PopupWindow pw)) {
            return chain.proceed();
        }
        ClassLoader cl = sActivePhraseCl;
        if (XiaomiGlassHelper.isGlassModeOn()) {
            XiaomiGlassHelper.hideKeyboardForPopup(pw, cl);
        }
        int gravity = chain.getArgs().size() >= 2 && chain.getArg(1) instanceof Integer g ? g : Gravity.NO_GRAVITY;
        int origY = chain.getArgs().size() >= 4 && chain.getArg(3) instanceof Integer y ? y : 0;
        boolean bottomDockedGravity = (gravity & Gravity.VERTICAL_GRAVITY_MASK) == Gravity.BOTTOM;

        if (!bottomDockedGravity || !shouldUseBehindBarClipboard(pw, cl)) {
            BehindBarState prev = getBehindBarState(pw);
            if (prev != null) {
                prev.active = false;
                restorePopupWindowDefaults(pw, prev);
                restoreClipboardViewsFromBehindBar(pw);
            }
            XiaomiGlassHelper.setPopupBehindBar(pw, false);
            return chain.proceed();
        }

        int barHeight = resolveLiveBarHeightPx(cl);
        int curHeight = pw.getHeight();
        int curScreenH = readScreenHeightPx(cl);
        int curOrient = readScreenOrientation(cl);
        BehindBarState st = getOrCreateBehindBarState(pw);
        if (!st.initialized) {
            st.origWindowType = pw.getWindowLayoutType();
            st.origClippingEnabled = pw.isClippingEnabled();
            st.origLaidOutInScreen = pw.isLaidOutInScreen();
            st.origClippedToScreen = pw.isClippedToScreen();
            st.origPopupHeight = curHeight;
            st.initialized = true;
        } else if (curHeight > 0 && curHeight != st.lastAppliedFullHeight
                && curHeight != st.targetFullHeight) {
            st.origPopupHeight = curHeight;
        }

        // Reset any stale layout tags from a previous orientation before re-extending.
        if (st.screenHeight > 0 && curScreenH > 0 && st.screenHeight != curScreenH) {
            restoreClipboardViewsFromBehindBar(pw);
        }

        int baseHeight = st.origPopupHeight > 0 ? st.origPopupHeight : curHeight;
        int navInset = resolveNavInsetForBar(cl);
        int targetY = resolveBehindBarTargetY(cl, navInset);
        int extraBottom = computeBehindBarExtraBottom(origY, navInset, barHeight, targetY);
        int fullHeight = computeBehindBarFullHeight(cl, baseHeight, extraBottom, targetY);

        st.origShowY = origY;
        st.barHeight = barHeight;
        st.extraBottom = extraBottom;
        st.targetY = targetY;
        st.targetFullHeight = fullHeight;
        st.lastAppliedFullHeight = fullHeight;
        st.screenHeight = curScreenH;
        st.orientation = curOrient;
        st.active = true;

        try {
            pw.setWindowLayoutType(TYPE_APPLICATION_MEDIA_OVERLAY);
            pw.setClippingEnabled(false);
            pw.setIsLaidOutInScreen(true);
            pw.setIsClippedToScreen(false);
            if (fullHeight > 0) {
                pw.setHeight(fullHeight);
            }
        } catch (Throwable ignored) { }

        extendClipboardViewsForBehindBar(pw, baseHeight, fullHeight, barHeight);
        XiaomiGlassHelper.setPopupBehindBar(pw, true);

        Object[] patched = chain.getArgs().toArray();
        if (patched.length >= 4) {
            patched[3] = targetY;
        }
        int[] span = resolveImeHorizontalSpan();
        if (span != null && patched.length >= 4) {
            if (!st.widthOverridden) {
                st.origWidth = pw.getWidth();
                st.widthOverridden = true;
            }
            pw.setWidth(span[1]);
            patched[1] = (gravity & Gravity.VERTICAL_GRAVITY_MASK) | Gravity.LEFT;
            patched[2] = span[0];
            st.targetX = span[0];
            st.targetWidth = span[1];
        } else {
            if (st.widthOverridden) {
                pw.setWidth(st.origWidth);
                st.widthOverridden = false;
            }
            st.targetX = -1;
            st.targetWidth = -1;
        }
        try {
            Object res = chain.proceed(patched);
            if (!pw.isShowing() || sBehindBarRejected || !st.active) {
                st.active = false;
                restorePopupWindowDefaults(pw, st);
                restoreClipboardViewsFromBehindBar(pw);
                XiaomiGlassHelper.setPopupBehindBar(pw, false);
                if (!pw.isShowing()) {
                    return chain.proceed();
                }
                return res;
            }
            extendClipboardViewsForBehindBar(pw, baseHeight, fullHeight, barHeight);
            CompactBar.requestImeInsetsRefresh();
            if (cl != null) {
                syncBarAppearance(cl);
                schedulePopupBarTransparencyGuard(cl);
            }
            return res;
        } catch (Throwable t) {
            Log.w(XiaomiEngineConfig.TAG, "behind-bar clipboard showAtLocation rejected; falling back: " + t);
            st.active = false;
            if (pw.isShowing()) {
                try { pw.dismiss(); } catch (Throwable ignored) { }
            }
            restorePopupWindowDefaults(pw, st);
            restoreClipboardViewsFromBehindBar(pw);
            XiaomiGlassHelper.setPopupBehindBar(pw, false);
            Object fallbackRes = chain.proceed();
            if (!(t instanceof WindowManager.BadTokenException)) {
                sBehindBarRejected = true;
            }
            return fallbackRes;
        }
    }

    private static Object handleClipboardInvokePopup(XposedInterface.Chain chain) throws Throwable {
        Object self = chain.getThisObject();
        if (!isClipboardPopupInstance(self) || !(self instanceof PopupWindow pw)) {
            return chain.proceed();
        }
        BehindBarState st = getBehindBarState(pw);
        if (st == null || !st.active || sBehindBarRejected) {
            return chain.proceed();
        }
        if (chain.getArgs().isEmpty() || !(chain.getArg(0) instanceof WindowManager.LayoutParams p)) {
            return chain.proceed();
        }

        int savedFlags = p.flags;
        int savedFit = p.getFitInsetsTypes();
        int savedHeight = p.height;
        int savedFormat = p.format;

        p.type = TYPE_APPLICATION_MEDIA_OVERLAY;
        p.flags |= WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS;
        p.setFitInsetsTypes(0);
        p.format = PixelFormat.TRANSLUCENT;
        p.y = st.targetY;
        if (st.targetFullHeight > 0) {
            p.height = st.targetFullHeight;
        }

        try {
            return chain.proceed();
        } catch (Throwable t) {
            Log.w(XiaomiEngineConfig.TAG, "behind-bar invokePopup rejected; restoring panel type: " + t);
            st.active = false;
            p.type = st.origWindowType;
            int restoredFlags = savedFlags & ~WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS;
            if (!st.origLaidOutInScreen) {
                restoredFlags &= ~WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;
            }
            p.flags = restoredFlags;
            p.setFitInsetsTypes(savedFit);
            p.y = st.origShowY;
            p.height = st.origPopupHeight > 0 ? st.origPopupHeight : savedHeight;
            p.format = savedFormat;
            restorePopupWindowDefaults(pw, st);
            restoreClipboardViewsFromBehindBar(pw);
            XiaomiGlassHelper.setPopupBehindBar(pw, false);
            Object fallbackRes = chain.proceed();
            if (!(t instanceof WindowManager.BadTokenException)) {
                sBehindBarRejected = true;
            }
            return fallbackRes;
        }
    }

    private static void verifyBehindBarWindowLayout(PopupWindow pw, View surface, BehindBarState st) {
        if (pw == null || surface == null || st == null || !st.active) return;
        try {
            View root = surface.getRootView();
            if (root == null || !root.isAttachedToWindow()) return;
            ViewGroup.LayoutParams rawLp = root.getLayoutParams();
            if (!(rawLp instanceof WindowManager.LayoutParams lp)) return;
            boolean needsUpdate = lp.getFitInsetsTypes() != 0
                    || lp.y != st.targetY
                    || (st.targetFullHeight > 0 && lp.height > 0 && lp.height != st.targetFullHeight)
                    || (lp.flags & WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS) == 0;
            if (needsUpdate) {
                lp.flags |= WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS;
                lp.setFitInsetsTypes(0);
                lp.y = st.targetY;
                if (st.targetFullHeight > 0) {
                    lp.height = st.targetFullHeight;
                }
                WindowManager wm = surface.getContext().getSystemService(WindowManager.class);
                if (wm != null) {
                    wm.updateViewLayout(root, lp);
                }
            }
        } catch (Throwable ignored) { }
    }

    private static void releaseBehindBarPopup(Object popup, boolean restoreViews) {
        if (popup == null) return;
        BehindBarState st;
        synchronized (BEHIND_BAR_STATES) {
            st = BEHIND_BAR_STATES.get(popup);
        }
        boolean wasActive = st != null && st.active;
        if (st != null) {
            st.active = false;
            if (popup instanceof PopupWindow pw) {
                restorePopupWindowDefaults(pw, st);
                if (restoreViews) {
                    restoreClipboardViewsFromBehindBar(pw);
                }
            }
        }
        if (wasActive || XiaomiGlassHelper.isPopupBehindBarActive()) {
            XiaomiGlassHelper.setPopupBehindBar(popup, false);
        }
    }

    private static void clearAllBehindBarPopups() {
        List<Object> activePopups = null;
        synchronized (BEHIND_BAR_STATES) {
            if (!BEHIND_BAR_STATES.isEmpty()) {
                for (Map.Entry<Object, BehindBarState> e : BEHIND_BAR_STATES.entrySet()) {
                    Object popup = e.getKey();
                    BehindBarState st = e.getValue();
                    if (popup != null && st != null && st.active) {
                        st.active = false;
                        if (popup instanceof PopupWindow pw) {
                            restorePopupWindowDefaults(pw, st);
                            if (!pw.isShowing()) {
                                restoreClipboardViewsFromBehindBar(pw);
                            }
                        }
                        if (activePopups == null) {
                            activePopups = new java.util.ArrayList<>(2);
                        }
                        activePopups.add(popup);
                    }
                }
            }
        }
        if (activePopups != null) {
            for (Object popup : activePopups) {
                XiaomiGlassHelper.setPopupBehindBar(popup, false);
            }
        } else if (XiaomiGlassHelper.isPopupBehindBarActive()) {
            XiaomiGlassHelper.clearAllBehindBarPopups();
        }
    }

    private static void restorePopupWindowDefaults(PopupWindow pw, BehindBarState st) {
        if (pw == null || st == null || !st.initialized) return;
        try {
            pw.setWindowLayoutType(st.origWindowType);
            pw.setClippingEnabled(st.origClippingEnabled);
            pw.setIsLaidOutInScreen(st.origLaidOutInScreen);
            pw.setIsClippedToScreen(st.origClippedToScreen);
            if (st.origPopupHeight > 0) {
                pw.setHeight(st.origPopupHeight);
            }
            if (st.widthOverridden) {
                pw.setWidth(st.origWidth);
                st.widthOverridden = false;
            }
            st.targetX = -1;
            st.targetWidth = -1;
        } catch (Throwable ignored) { }
    }

    private static void extendClipboardViewsForBehindBar(
            PopupWindow pw, int origPopupHeight, int fullHeight, int barHeight) {
        if (pw == null || barHeight <= 0) return;
        try {
            View content = pw.getContentView();
            View surface = extractPopupSurface(pw);
            if (content != null) {
                stretchPopupRootContainer(content, origPopupHeight, fullHeight);
            }
            if (surface != null && surface != content) {
                stretchPopupRootContainer(surface, origPopupHeight, fullHeight);
            }
            View scanRoot = surface != null ? surface : content;
            if (scanRoot == null) return;

            float density = scanRoot.getResources().getDisplayMetrics().density;
            int listExtraPadBottom = barHeight + Math.round(8.0f * density);
            int windowDelta = (fullHeight > 0 && origPopupHeight > 0)
                    ? (fullHeight - origPopupHeight) : 0;

            Object rvObj = XiaomiEngineConfig.getObjectField(pw, "mRecyclerView");
            if (rvObj instanceof View rv) {
                configureScrollableListForBehindBar(
                        rv, scanRoot, origPopupHeight, windowDelta, barHeight, listExtraPadBottom, density);
            }
            extendAllScrollableLists(
                    scanRoot, scanRoot, origPopupHeight, windowDelta, barHeight, listExtraPadBottom, density, 0);
        } catch (Throwable ignored) { }
    }

    private static void stretchPopupRootContainer(View v, int origPopupHeight, int fullHeight) {
        if (v == null) return;
        ViewGroup.LayoutParams lp = v.getLayoutParams();
        if (lp != null) {
            if (v.getTag(TAG_ORIG_CLIP_HEIGHT) == null) {
                v.setTag(TAG_ORIG_CLIP_HEIGHT, lp.height);
            }
            if (lp.height != ViewGroup.LayoutParams.MATCH_PARENT) {
                lp.height = ViewGroup.LayoutParams.MATCH_PARENT;
                v.setLayoutParams(lp);
            }
        }
        clearContainerBottomPad(v);
        clearContainerBottomMargin(v);
    }

    private static void extendAllScrollableLists(
            View view,
            View scanRoot,
            int origPopupHeight,
            int windowGrowth,
            int barHeight,
            int listExtraPadBottom,
            float density,
            int depth) {
        if (view == null || depth > 12) return;
        if (isScrollableListView(view)) {
            configureScrollableListForBehindBar(
                    view, scanRoot, origPopupHeight, windowGrowth, barHeight, listExtraPadBottom, density);
            return;
        }
        if (view instanceof ViewGroup vg) {
            for (int i = 0; i < vg.getChildCount(); i++) {
                extendAllScrollableLists(
                        vg.getChildAt(i), scanRoot, origPopupHeight, windowGrowth, barHeight,
                        listExtraPadBottom, density, depth + 1);
            }
        }
    }

    private static boolean isScrollableListView(View v) {
        if (v instanceof ListView || v instanceof ScrollView) return true;
        for (Class<?> c = v.getClass(); c != null && c != View.class && c != Object.class; c = c.getSuperclass()) {
            String n = c.getName();
            if (n.endsWith("RecyclerView") || n.endsWith("NestedScrollView")) {
                return true;
            }
        }
        return false;
    }

    private static void configureScrollableListForBehindBar(
            View list,
            View scanRoot,
            int origPopupHeight,
            int windowGrowth,
            int barHeight,
            int listExtraPadBottom,
            float density) {
        if (list == null) return;
        // Keep intermediate list wrappers (rv_scroll_view / SpringBackLayout, list_view_layout)
        // strictly clipping their children at their top edge so cards NEVER bleed onto the 58dp
        // clipboard_title_bar when scrolling or overscrolling.
        ViewParent p = list.getParent();
        View prevChild = list;
        for (int depth = 0; p instanceof View anc && depth < 8; depth++) {
            if (anc instanceof ViewGroup ag) {
                if (anc != scanRoot) {
                    if (!ag.getClipChildren()) ag.setClipChildren(true);
                    if (!ag.getClipToPadding()) ag.setClipToPadding(true);
                }
                collapseBottomSpacerSibling(ag, prevChild, barHeight, density);
            }
            clearContainerBottomPad(anc);
            clearContainerBottomMargin(anc);
            if (anc != scanRoot) {
                growFixedContainerHeight(anc, origPopupHeight, windowGrowth);
            }
            if (anc == scanRoot) break;
            prevChild = anc;
            p = anc.getParent();
        }

        if (list instanceof ViewGroup vg) {
            if (list.getTag(TAG_ORIG_LIST_CLIP_TO_PADDING) == null) {
                list.setTag(TAG_ORIG_LIST_CLIP_TO_PADDING, vg.getClipToPadding());
            }
            if (vg.getClipToPadding()) {
                vg.setClipToPadding(false);
            }
        }
        clearContainerBottomMargin(list);
        growFixedContainerHeight(list, origPopupHeight, windowGrowth);

        int origPadBottom;
        if (list.getTag(TAG_ORIG_LIST_PAD_BOTTOM) instanceof Integer saved) {
            origPadBottom = saved;
        } else {
            origPadBottom = list.getPaddingBottom();
            list.setTag(TAG_ORIG_LIST_PAD_BOTTOM, origPadBottom);
        }
        int wantPadBottom = origPadBottom + listExtraPadBottom;
        if (list.getPaddingBottom() != wantPadBottom) {
            list.setPadding(list.getPaddingLeft(), list.getPaddingTop(), list.getPaddingRight(), wantPadBottom);
        }
        // Never enable vertical fading edges (draws dark band across top card on dark glass).
        if (list.isVerticalFadingEdgeEnabled()) {
            list.setVerticalFadingEdgeEnabled(false);
        }
        applyListTopClipGuard(list);
        if (list.getTag(TAG_LIST_TOP_CLIP_WATCHED) == null) {
            list.setTag(TAG_LIST_TOP_CLIP_WATCHED, Boolean.TRUE);
            list.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
                if (v.getTag(TAG_ORIG_LIST_PAD_BOTTOM) != null) {
                    applyListTopClipGuard(v);
                }
            });
        }
    }

    private static void applyListTopClipGuard(View list) {
        if (list == null) return;
        int padTop = list.getPaddingTop();
        int w = list.getWidth();
        int h = list.getHeight();
        if (padTop > 0 && w > 0 && h > padTop) {
            Rect cur = list.getClipBounds();
            if (cur == null || cur.left != 0 || cur.top != padTop || cur.right != w || cur.bottom != h) {
                list.setClipBounds(new Rect(0, padTop, w, h));
            }
        } else if (list.getClipBounds() != null) {
            list.setClipBounds(null);
        }
    }

    private static void growFixedContainerHeight(View v, int origPopupHeight, int deltaHeight) {
        ViewGroup.LayoutParams lp = v.getLayoutParams();
        if (lp == null) return;
        int origH;
        if (v.getTag(TAG_ORIG_CLIP_HEIGHT) instanceof Integer saved) {
            origH = saved;
        } else {
            origH = lp.height;
            v.setTag(TAG_ORIG_CLIP_HEIGHT, origH);
        }
        if (origH > 0 && (origPopupHeight <= 0 || origH >= origPopupHeight / 3)) {
            int minH = Math.max(1, origH / 4);
            int wantH = Math.max(minH, origH + deltaHeight);
            if (lp.height != wantH) {
                lp.height = wantH;
                v.setLayoutParams(lp);
            }
        }
    }

    private static void collapseBottomSpacerSibling(
            ViewGroup parent, View listBranch, int barHeight, float density) {
        int idx = parent.indexOfChild(listBranch);
        if (idx < 0 || idx >= parent.getChildCount() - 1) return;
        int maxSpacerPx = barHeight + Math.round(24.0f * density);
        for (int i = idx + 1; i < parent.getChildCount(); i++) {
            View sib = parent.getChildAt(i);
            if (sib == null || sib.getVisibility() == View.GONE) continue;
            if (sib instanceof TextView || sib instanceof ImageView || sib.isClickable()) continue;
            if (sib instanceof ViewGroup sg && sg.getChildCount() > 0) continue;
            ViewGroup.LayoutParams lp = sib.getLayoutParams();
            if (lp != null && lp.height > 0 && lp.height <= maxSpacerPx) {
                if (sib.getTag(TAG_ORIG_SPACER_HEIGHT) == null) {
                    sib.setTag(TAG_ORIG_SPACER_HEIGHT, lp.height);
                }
                lp.height = 0;
                sib.setLayoutParams(lp);
            }
        }
    }

    private static void clearContainerBottomPad(View v) {
        if (v == null) return;
        if (v.getTag(TAG_ORIG_CONTAINER_PAD_BOTTOM) == null) {
            v.setTag(TAG_ORIG_CONTAINER_PAD_BOTTOM, v.getPaddingBottom());
        }
        if (v.getPaddingBottom() != 0) {
            v.setPadding(v.getPaddingLeft(), v.getPaddingTop(), v.getPaddingRight(), 0);
        }
    }

    private static void clearContainerBottomMargin(View v) {
        if (v == null || !(v.getLayoutParams() instanceof ViewGroup.MarginLayoutParams mlp)) return;
        if (v.getTag(TAG_ORIG_CONTAINER_MARGIN_BOTTOM) == null) {
            v.setTag(TAG_ORIG_CONTAINER_MARGIN_BOTTOM, mlp.bottomMargin);
        }
        if (mlp.bottomMargin != 0) {
            mlp.bottomMargin = 0;
            v.setLayoutParams(mlp);
        }
    }

    private static void restoreClipboardViewsFromBehindBar(PopupWindow pw) {
        if (pw == null) return;
        try {
            View content = pw.getContentView();
            if (content != null) {
                restoreBehindBarViewTree(content, 0);
            }
            View surface = extractPopupSurface(pw);
            if (surface != null && surface != content) {
                restoreBehindBarViewTree(surface, 0);
            }
        } catch (Throwable ignored) { }
    }

    private static void restoreBehindBarViewTree(View v, int depth) {
        if (v == null || depth > 14) return;
        if (v.getTag(TAG_ORIG_CLIP_HEIGHT) instanceof Integer origH) {
            v.setTag(TAG_ORIG_CLIP_HEIGHT, null);
            ViewGroup.LayoutParams lp = v.getLayoutParams();
            if (lp != null && lp.height != origH) {
                lp.height = origH;
                v.setLayoutParams(lp);
            }
        }
        if (v.getTag(TAG_ORIG_SPACER_HEIGHT) instanceof Integer origSp) {
            v.setTag(TAG_ORIG_SPACER_HEIGHT, null);
            ViewGroup.LayoutParams lp = v.getLayoutParams();
            if (lp != null && lp.height != origSp) {
                lp.height = origSp;
                v.setLayoutParams(lp);
            }
        }
        if (v.getTag(TAG_ORIG_LIST_PAD_BOTTOM) instanceof Integer origListPad) {
            v.setTag(TAG_ORIG_LIST_PAD_BOTTOM, null);
            if (v.getPaddingBottom() != origListPad) {
                v.setPadding(v.getPaddingLeft(), v.getPaddingTop(), v.getPaddingRight(), origListPad);
            }
            if (v.getClipBounds() != null) {
                v.setClipBounds(null);
            }
            v.setVerticalFadingEdgeEnabled(false);
        }
        if (v instanceof ViewGroup vg && v.getTag(TAG_ORIG_LIST_CLIP_TO_PADDING) instanceof Boolean origClip) {
            v.setTag(TAG_ORIG_LIST_CLIP_TO_PADDING, null);
            if (vg.getClipToPadding() != origClip) {
                vg.setClipToPadding(origClip);
            }
        }
        if (v.getTag(TAG_ORIG_CONTAINER_PAD_BOTTOM) instanceof Integer origPad) {
            v.setTag(TAG_ORIG_CONTAINER_PAD_BOTTOM, null);
            if (v.getPaddingBottom() != origPad) {
                v.setPadding(v.getPaddingLeft(), v.getPaddingTop(), v.getPaddingRight(), origPad);
            }
        }
        if (v.getTag(TAG_ORIG_CONTAINER_MARGIN_BOTTOM) instanceof Integer origM
                && v.getLayoutParams() instanceof ViewGroup.MarginLayoutParams mlp) {
            v.setTag(TAG_ORIG_CONTAINER_MARGIN_BOTTOM, null);
            if (mlp.bottomMargin != origM) {
                mlp.bottomMargin = origM;
                v.setLayoutParams(mlp);
            }
        }
        if (v instanceof ViewGroup vg) {
            for (int i = 0; i < vg.getChildCount(); i++) {
                restoreBehindBarViewTree(vg.getChildAt(i), depth + 1);
            }
        }
    }

    private static final class BehindBarState {
        boolean initialized;
        boolean active;
        boolean inUpdate;
        int origWindowType = WindowManager.LayoutParams.TYPE_APPLICATION_PANEL;
        boolean origClippingEnabled = true;
        boolean origLaidOutInScreen;
        boolean origClippedToScreen;
        int origShowY;
        int origPopupHeight;
        int lastAppliedFullHeight;
        int targetY;
        int targetFullHeight;
        int barHeight;
        int extraBottom;
        int screenHeight;
        int orientation = Configuration.ORIENTATION_UNDEFINED;
        int origWidth;
        boolean widthOverridden;
        int targetX = -1;
        int targetWidth = -1;
    }

    /**
     * Horizontal span of the IME window on screen, or null when it already spans the full screen.
     * In landscape the IME window is inset by the display cutout, while a laid-out-in-screen popup
     * would otherwise start at x=0 and slide under the cutout.
     */
    private static int[] resolveImeHorizontalSpan() {
        try {
            View bar = getLiveBottomView();
            if (bar == null || !bar.isAttachedToWindow()) return null;
            View root = bar.getRootView();
            int w = root != null ? root.getWidth() : 0;
            if (w <= 0) return null;
            int[] loc = new int[2];
            root.getLocationOnScreen(loc);
            WindowManager wm = root.getContext().getSystemService(WindowManager.class);
            int screenW = wm != null ? wm.getMaximumWindowMetrics().getBounds().width() : 0;
            if (loc[0] <= 0 && (screenW <= 0 || w >= screenW)) return null;
            return new int[]{Math.max(0, loc[0]), w};
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static void schedulePopupBarTransparencyGuard(ClassLoader cl) {
        if (cl == null || !XiaomiEngineConfig.shouldKeepBarTransparent()) return;
        cancelPendingBarTransparencyGuard();
        Runnable[] tasks = new Runnable[POPUP_BAR_GUARD_DELAYS_MS.length];
        for (int i = 0; i < POPUP_BAR_GUARD_DELAYS_MS.length; i++) {
            Runnable r = () -> {
                if (XiaomiEngineConfig.shouldKeepBarTransparent()) {
                    syncBarAppearance(cl);
                }
            };
            tasks[i] = r;
            long delay = POPUP_BAR_GUARD_DELAYS_MS[i];
            if (delay <= 0L) {
                MAIN_HANDLER.post(r);
            } else {
                MAIN_HANDLER.postDelayed(r, delay);
            }
        }
        sPendingBarGuardRunnables = tasks;
    }

    private static void cancelPendingBarTransparencyGuard() {
        Runnable[] tasks = sPendingBarGuardRunnables;
        sPendingBarGuardRunnables = null;
        if (tasks != null) {
            for (Runnable r : tasks) {
                if (r != null) {
                    MAIN_HANDLER.removeCallbacks(r);
                }
            }
        }
    }

    private static void syncBarAppearance(ClassLoader cl) {
        if (sInSyncBar || cl == null) return;
        Class<?> mgrCls = XiaomiEngineConfig.findClass("com.miui.inputmethod.InputMethodBottomManager", cl);
        if (mgrCls == null) return;
        sInSyncBar = true;
        try {
            if (XiaomiEngineConfig.shouldKeepBarTransparent()) {
                applyTransparentGlassBarColors(cl);
                return;
            }
            boolean dark = resolveDarkMode(mgrCls);
            int color = XiaomiEngineConfig.getEffectiveThemeColor(resolveContext(mgrCls), dark) | 0xFF000000;
            int unpressed = dark ? ICON_DARK_UNPRESSED : ICON_LIGHT_UNPRESSED;
            int pressed = dark ? ICON_DARK_PRESSED : ICON_LIGHT_PRESSED;
            Object bottom = XiaomiEngineConfig.getStaticField(mgrCls, "sBottomView");
            if (bottom instanceof RelativeLayout rl) {
                if (rl.getBackground() instanceof TransparentBarGuardDrawable) {
                    rl.setBackground(null);
                }
                restoreBottomWrapperBackgrounds(rl, resolveBottomArea(cl), resolveInputFrame(cl));
                if (rl.isAttachedToWindow()) {
                    rl.post(() -> {
                        if (!rl.isAttachedToWindow() || XiaomiEngineConfig.shouldKeepBarTransparent()) return;
                        XiaomiEngineConfig.callStaticMethod(mgrCls, "setBottomColor", true, color, unpressed, pressed);
                    });
                }
            }
        } finally {
            sInSyncBar = false;
        }
    }

    private static void applyTransparentGlassBarColors(ClassLoader cl) {
        Class<?> mgrCls = XiaomiEngineConfig.findClass("com.miui.inputmethod.InputMethodBottomManager", cl);
        if (mgrCls == null) return;
        boolean dark = resolveDarkMode(mgrCls);
        int targetUnpressed = dark ? ICON_DARK_UNPRESSED : ICON_LIGHT_UNPRESSED;
        int targetPressed = dark ? ICON_DARK_PRESSED : ICON_LIGHT_PRESSED;

        Object bottomObj = XiaomiEngineConfig.getStaticField(mgrCls, "sBottomView");
        ViewGroup inputFrame = resolveInputFrame(cl);
        if (bottomObj instanceof RelativeLayout rl) {
            Drawable existing = rl.getBackground();
            // Keep CompactBar's transparent marker / blur layer and our guard drawable intact;
            // replace any opaque HyperOS ColorDrawable / GradientDrawable / resource background
            // (including phrase-panel dark fills) with a transparent setColor-swallowing guard.
            if (!isProtectedGlassBarDrawable(existing)) {
                rl.setBackground(new TransparentBarGuardDrawable(cl));
            } else {
                rl.invalidate();
            }
            if (rl.getBackgroundTintList() != null) {
                rl.setBackgroundTintList(null);
            }
            if (rl.getElevation() != 0.0f) {
                rl.setElevation(0.0f);
            }
            clearBottomWrapperBackgrounds(rl, resolveBottomArea(cl), inputFrame);
        }

        clearImeNavigationBarBackdrop();

        XiaomiEngineConfig.setStaticInt(mgrCls, "currentBottomViewColor", Color.TRANSPARENT);
        XiaomiEngineConfig.setStaticInt(mgrCls, "sDefBottomViewColor", Color.TRANSPARENT);
        XiaomiEngineConfig.setStaticInt(mgrCls, "sPhrasePanelBottomViewColorBackup", Color.TRANSPARENT);
        XiaomiEngineConfig.setStaticInt(mgrCls, "sDefIconColorUnpressed", targetUnpressed);
        XiaomiEngineConfig.setStaticInt(mgrCls, "sDefIconColorPressed", targetPressed);

        applyAuthoritativeIcons(cl, mgrCls, dark);
        syncPhraseThemeFollow(mgrCls, dark);
    }

    private static boolean isProtectedGlassBarDrawable(Drawable d) {
        if (d == null) return false;
        if (d instanceof TransparentBarGuardDrawable) return true;
        String name = d.getClass().getName();
        return name.startsWith("io.github.leekin2.xgboard.CompactBar$")
                && !name.endsWith("$PanelColor");
    }

    private static void clearBottomWrapperBackgrounds(View bar, View bottomArea, ViewGroup inputFrame) {
        ViewParent p = bar != null ? bar.getParent() : null;
        for (int depth = 0; p instanceof View v && depth < 6; depth++) {
            if (v == inputFrame || v.getId() == android.R.id.content) break;
            clearSingleWrapperBg(v);
            if (v == bottomArea) break;
            p = v.getParent();
        }
        if (bottomArea != null && bottomArea != inputFrame) {
            clearSingleWrapperBg(bottomArea);
        }
    }

    private static void clearSingleWrapperBg(View v) {
        if (v == null) return;
        Drawable bg = v.getBackground();
        if (bg != null && !isProtectedGlassBarDrawable(bg)
                && !(bg instanceof ColorDrawable cd && cd.getColor() == Color.TRANSPARENT)) {
            if (v.getTag(TAG_BAR_WRAPPER_BG) == null) {
                v.setTag(TAG_BAR_WRAPPER_BG, bg);
            }
            v.setBackground(null);
        }
        if (v.getBackgroundTintList() != null) {
            v.setBackgroundTintList(null);
        }
        if (v.getElevation() != 0.0f) {
            v.setElevation(0.0f);
        }
    }

    private static void restoreBottomWrapperBackgrounds(View bar, View bottomArea, ViewGroup inputFrame) {
        ViewParent p = bar != null ? bar.getParent() : null;
        for (int depth = 0; p instanceof View v && depth < 6; depth++) {
            if (v == inputFrame || v.getId() == android.R.id.content) break;
            restoreSingleWrapperBg(v);
            if (v == bottomArea) break;
            p = v.getParent();
        }
        if (bottomArea != null && bottomArea != inputFrame) {
            restoreSingleWrapperBg(bottomArea);
        }
    }

    private static void restoreSingleWrapperBg(View v) {
        if (v == null) return;
        if (v.getTag(TAG_BAR_WRAPPER_BG) instanceof Drawable orig) {
            v.setTag(TAG_BAR_WRAPPER_BG, null);
            if (v.getBackground() == null) {
                v.setBackground(orig);
            }
        }
    }

    private static void clearImeNavigationBarBackdrop() {
        try {
            InputMethodService ims = XiaomiSlotActions.currentIms();
            if (ims == null) return;
            Dialog dlg = ims.getWindow();
            Window win = dlg != null ? dlg.getWindow() : null;
            if (win == null) return;
            if (win.getNavigationBarColor() != Color.TRANSPARENT) {
                win.setNavigationBarColor(Color.TRANSPARENT);
            }
            if (win.isNavigationBarContrastEnforced()) {
                win.setNavigationBarContrastEnforced(false);
            }
            View decor = win.getDecorView();
            if (decor != null) {
                View navBg = decor.findViewById(android.R.id.navigationBarBackground);
                if (navBg != null && navBg.getBackground() != null
                        && !(navBg.getBackground() instanceof ColorDrawable cd && cd.getColor() == Color.TRANSPARENT)) {
                    navBg.setBackground(null);
                }
            }
        } catch (Throwable ignored) { }
    }

    /**
     * Transparent {@link ColorDrawable} guard installed on {@code sBottomView} while bar glass is
     * active so direct {@code View.setBackgroundColor(int)} calls from HyperOS phrase/clipboard
     * panels route into {@link #setColor(int)} and stay transparent without global View hooks.
     */
    private static final class TransparentBarGuardDrawable extends ColorDrawable {
        private final WeakReference<ClassLoader> clRef;
        private final boolean ready;

        TransparentBarGuardDrawable(ClassLoader phraseCl) {
            super(Color.TRANSPARENT);
            this.clRef = new WeakReference<>(phraseCl);
            this.ready = true;
        }

        @Override
        public void setColor(int color) {
            if (!ready) {
                super.setColor(color);
                return;
            }
            if (XiaomiEngineConfig.shouldKeepBarTransparent()) {
                ClassLoader cl = clRef.get();
                if (cl != null) {
                    MAIN_HANDLER.post(() -> {
                        if (XiaomiEngineConfig.shouldKeepBarTransparent()) {
                            syncBarAppearance(cl);
                        }
                    });
                }
                return;
            }
            super.setColor(color);
        }

        @Override
        public void draw(Canvas canvas) {
            if (!XiaomiEngineConfig.shouldKeepBarTransparent()) {
                super.draw(canvas);
            } else {
                drawBehindBarShortcutCircles(canvas, getCallback(), getBounds());
            }
        }
    }

    /**
     * Draws translucent-but-legible circular glass badges directly onto the bottom bar background
     * behind the left and right shortcut icons while a behind-bar clipboard popup is scrolling
     * underneath. Zero-allocation draw path; draws nothing when the keyboard is shown normally.
     */
    public static void drawBehindBarShortcutCircles(
            Canvas canvas, Drawable.Callback callback, Rect bounds) {
        if (canvas == null || bounds == null || bounds.isEmpty()) return;
        if (!XiaomiGlassHelper.isPopupBehindBarActive()) return;
        try {
            View bar = callback instanceof View v ? v : getLiveBottomView();
            if (bar == null || !bar.isAttachedToWindow() || !bar.isShown()) return;
            float density = bar.getResources().getDisplayMetrics().density;
            if (density <= 0f) return;

            Boolean detected = XiaomiHyperMaterial.getDetectedDarkMode(bar);
            boolean dark = detected != null ? detected : isActiveDarkMode(bar.getContext());

            View leftBtn = resolveBottomShortcutButton(bar, true);
            View rightBtn = resolveBottomShortcutButton(bar, false);
            if (leftBtn == null && rightBtn == null) return;

            drawSingleShortcutCircle(canvas, bar, leftBtn, bounds, density, dark);
            if (rightBtn != leftBtn) {
                drawSingleShortcutCircle(canvas, bar, rightBtn, bounds, density, dark);
            }
        } catch (Throwable ignored) { }
    }

    private static View resolveBottomShortcutButton(View bar, boolean left) {
        ClassLoader cl = sActivePhraseCl;
        if (cl != null) {
            Class<?> mgrCls = sCachedBtnMgrClass;
            if (mgrCls == null || mgrCls.getClassLoader() != cl) {
                mgrCls = XiaomiEngineConfig.findClass("com.miui.inputmethod.InputMethodBottomManager", cl);
                sCachedBtnMgrClass = mgrCls;
                sCachedLeftBtnField = null;
                sCachedRightBtnField = null;
            }
            if (mgrCls != null) {
                try {
                    Field f = left ? sCachedLeftBtnField : sCachedRightBtnField;
                    if (f == null) {
                        f = mgrCls.getDeclaredField(left ? "sLeftButton" : "sRightButton");
                        f.setAccessible(true);
                        if (left) sCachedLeftBtnField = f;
                        else sCachedRightBtnField = f;
                    }
                    Object obj = f.get(null);
                    if (obj instanceof View v) return v;
                } catch (Throwable ignored) { }
            }
        }
        int id = left ? sCachedLeftBtnResId : sCachedRightBtnResId;
        if (id == Integer.MIN_VALUE) {
            id = 0;
            try {
                Resources res = bar.getResources();
                if (res != null) {
                    id = res.getIdentifier(
                            left ? "input_bottom_button_left" : "input_bottom_button_right",
                            "id",
                            PHRASE_PKG);
                }
            } catch (Throwable ignored) { }
            if (left) sCachedLeftBtnResId = id;
            else sCachedRightBtnResId = id;
        }
        return id != 0 ? bar.findViewById(id) : null;
    }

    private static void drawSingleShortcutCircle(
            Canvas canvas, View bar, View btn, Rect bounds, float density, boolean dark) {
        if (!computeCenterRelativeToBar(bar, btn, BEHIND_BAR_CIRCLE_CENTER)) return;
        float cx = BEHIND_BAR_CIRCLE_CENTER[0];
        float cy = BEHIND_BAR_CIRCLE_CENTER[1];
        float strokePx = Math.max(1.0f, density);
        float pad = strokePx * 0.5f + 1.0f;
        float maxR = Math.min(
                Math.min(cy - (bounds.top + pad), (bounds.bottom - pad) - cy),
                Math.min(cx - (bounds.left + pad), (bounds.right - pad) - cx));
        float radius = Math.min(18.0f * density, maxR);
        if (radius <= 2.0f) return;

        BEHIND_BAR_CIRCLE_FILL_PAINT.setColor(
                dark ? BEHIND_BAR_CIRCLE_DARK_FILL : BEHIND_BAR_CIRCLE_LIGHT_FILL);
        canvas.drawCircle(cx, cy, radius, BEHIND_BAR_CIRCLE_FILL_PAINT);

        BEHIND_BAR_CIRCLE_RIM_PAINT.setStrokeWidth(strokePx);
        if (!dark) {
            BEHIND_BAR_CIRCLE_RIM_PAINT.setColor(BEHIND_BAR_CIRCLE_LIGHT_OUTER);
            canvas.drawCircle(cx, cy, radius, BEHIND_BAR_CIRCLE_RIM_PAINT);
            BEHIND_BAR_CIRCLE_RIM_PAINT.setColor(BEHIND_BAR_CIRCLE_LIGHT_RIM);
            canvas.drawCircle(cx, cy, Math.max(1.0f, radius - strokePx * 0.5f), BEHIND_BAR_CIRCLE_RIM_PAINT);
        } else {
            BEHIND_BAR_CIRCLE_RIM_PAINT.setColor(BEHIND_BAR_CIRCLE_DARK_RIM);
            canvas.drawCircle(cx, cy, radius, BEHIND_BAR_CIRCLE_RIM_PAINT);
        }
    }

    /** The shortcut buttons live in a sibling of the bar view, so compare window positions. */
    private static boolean computeCenterRelativeToBar(View bar, View btn, float[] outXY) {
        if (btn == null || btn == bar || !btn.isShown() || btn.getAlpha() <= 0.01f) return false;
        int bw = btn.getWidth();
        int bh = btn.getHeight();
        if (bw <= 0 || bh <= 0 || btn.getRootView() != bar.getRootView()) return false;
        btn.getLocationInWindow(BEHIND_BAR_LOCATION);
        int x = BEHIND_BAR_LOCATION[0];
        int y = BEHIND_BAR_LOCATION[1];
        bar.getLocationInWindow(BEHIND_BAR_LOCATION);
        outXY[0] = x - BEHIND_BAR_LOCATION[0] + bw * 0.5f;
        outXY[1] = y - BEHIND_BAR_LOCATION[1] + bh * 0.5f;
        return true;
    }

    private static void applyAuthoritativeIcons(ClassLoader cl, Class<?> mgrCls, boolean dark) {
        if (mgrCls == null) return;
        int targetUnpressed = dark ? ICON_DARK_UNPRESSED : ICON_LIGHT_UNPRESSED;
        int targetPressed = dark ? ICON_DARK_PRESSED : ICON_LIGHT_PRESSED;
        Object statesObj = XiaomiEngineConfig.getStaticField(mgrCls, "sBottomIconStates");
        int[][] states = statesObj instanceof int[][] s && s.length == 2 ? s : DEFAULT_ICON_STATES;
        ColorStateList tint = new ColorStateList(states, new int[]{targetUnpressed, targetPressed});
        Object leftBtn = XiaomiEngineConfig.getStaticField(mgrCls, "sLeftButton");
        Object rightBtn = XiaomiEngineConfig.getStaticField(mgrCls, "sRightButton");
        if (leftBtn instanceof ImageView lv) lv.setBackgroundTintList(tint);
        if (rightBtn instanceof ImageView rv) rv.setBackgroundTintList(tint);
    }

    private static void syncPhraseThemeFollow(Class<?> mgrCls, boolean dark) {
        if (mgrCls == null) return;
        // HyperOS InputMethodBottomManager: 2 = UI_MODE_NIGHT_YES (dark), 1 = UI_MODE_NIGHT_NO (light)
        int follow = dark ? 2 : 1;
        XiaomiEngineConfig.setStaticInt(mgrCls, "miuiPhraseFollowType", follow);
    }

    private static Context resolveContext(Class<?> mgrCls) {
        InputMethodService ims = XiaomiSlotActions.currentIms();
        if (ims != null) return ims;
        Object ctxObj = mgrCls != null ? XiaomiEngineConfig.getStaticField(mgrCls, "mContext") : null;
        return ctxObj instanceof Context c ? c : null;
    }

    static boolean isActiveDarkMode(Context fallbackContext) {
        Boolean detected = XiaomiHyperMaterial.getDetectedDarkMode();
        if (detected != null) {
            return detected;
        }
        if (XiaomiEngineConfig.hasExplicitNightMode()) {
            return XiaomiEngineConfig.isNightMode();
        }
        InputMethodService ims = XiaomiSlotActions.currentIms();
        if (ims != null) {
            return XiaomiEngineConfig.isNightMode(ims);
        }
        return XiaomiEngineConfig.isNightMode(fallbackContext);
    }

    private static boolean resolveDarkMode(Class<?> mgrCls) {
        Object bottomObj = mgrCls != null ? XiaomiEngineConfig.getStaticField(mgrCls, "sBottomView") : null;
        Boolean detected = bottomObj instanceof View bv
                ? XiaomiHyperMaterial.getDetectedDarkMode(bv)
                : XiaomiHyperMaterial.getDetectedDarkMode();
        if (detected != null) {
            return detected;
        }
        if (XiaomiEngineConfig.hasExplicitNightMode()) {
            return XiaomiEngineConfig.isNightMode();
        }
        InputMethodService ims = XiaomiSlotActions.currentIms();
        if (ims != null) {
            return XiaomiEngineConfig.isNightMode(ims);
        }
        Object ctxObj = mgrCls != null ? XiaomiEngineConfig.getStaticField(mgrCls, "mContext") : null;
        if (ctxObj instanceof Context ctx) {
            return XiaomiEngineConfig.isNightMode(ctx);
        }
        return XiaomiEngineConfig.isNightMode(null);
    }

    // ---- Popup Sheet Tinting & Glass Styling ----

    private static void applySheetTint(Object popup) {
        if (popup == null) return;
        try {
            View surface = extractPopupSurface(popup);
            if (surface == null) return;

            applySheetTintNow(surface);

            if (surface.getTag(TAG_SHEET_HOOKED) == null) {
                surface.setTag(TAG_SHEET_HOOKED, Boolean.TRUE);
                surface.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
                    if ((r - l) != (or - ol) || (b - t) != (ob - ot)) {
                        applySheetTintNow(v);
                    }
                });
                surface.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                    @Override
                    public void onViewAttachedToWindow(View v) {
                        v.post(() -> applySheetTintNow(v));
                    }

                    @Override
                    public void onViewDetachedFromWindow(View v) { }
                });
            }
        } catch (Throwable ignored) { }
    }

    private static void applySheetTintNow(View surface) {
        if (surface == null || XiaomiGlassHelper.isGlassModeOn()) return;
        boolean dark = isActiveDarkMode(surface.getContext());
        int color = XiaomiEngineConfig.getEffectiveThemeColor(surface.getContext(), dark) | 0xFF000000;
        boolean translucent = XiaomiEngineConfig.isBarGlass() && XiaomiEngineConfig.isGlassActive();
        int sheetBg = translucent ? ((color & 0x00FFFFFF) | 0xDE000000) : color;

        ColorStateList existingTint = surface.getBackgroundTintList();
        if (existingTint == null || existingTint.getDefaultColor() != sheetBg) {
            surface.setBackgroundTintList(ColorStateList.valueOf(sheetBg));
        }
        Object prevTag = surface.getTag(TAG_SHEET_LAST_COLOR);
        int cardColor = computeCardColor(color);
        if (!(prevTag instanceof Integer prev) || prev != cardColor) {
            surface.setTag(TAG_SHEET_LAST_COLOR, cardColor);
        }
        tintSheetCards(surface, cardColor, 0);
    }

    private static void styleSwitchPopup(Object popup) {
        if (!(popup instanceof PopupWindow pw)) return;
        View content = pw.getContentView();
        if (content == null) return;
        try {
            boolean dark = isActiveDarkMode(content.getContext());
            if (XiaomiGlassHelper.isGlassModeOn()) {
                XiaomiGlassHelper.applyFloatingPopupGlass(pw, content, dark, 22.0f);
            } else {
                int base = XiaomiEngineConfig.getEffectiveThemeColor(content.getContext(), dark) | 0xFF000000;
                content.setBackgroundTintList(ColorStateList.valueOf(base));
            }
        } catch (Throwable ignored) { }
    }

    private static View extractPopupSurface(Object popup) {
        Object inside = XiaomiEngineConfig.getObjectField(popup, "insideView");
        if (inside instanceof View v) return v;
        if (popup instanceof PopupWindow pw) return pw.getContentView();
        return null;
    }

    private static int computeCardColor(int panelColor) {
        float mix = XiaomiEngineConfig.isDarkColor(panelColor) ? 0.12f : 0.55f;
        int r = (panelColor >> 16) & 255;
        int g = (panelColor >> 8) & 255;
        int b = panelColor & 255;
        int nr = r + Math.round((255 - r) * mix);
        int ng = g + Math.round((255 - g) * mix);
        int nb = b + Math.round((255 - b) * mix);
        return 0xFF000000 | (nr << 16) | (ng << 8) | nb;
    }

    private static void tintSheetCards(View view, int cardColor, int depth) {
        if (view == null || depth > 12) return;
        String entryName;
        if (view.getBackground() != null
                && (entryName = viewEntryName(view)) != null
                && entryName.endsWith("item_layout")) {
            applyCardDrawable(view, cardColor);
        }
        if (view instanceof ViewGroup vg) {
            for (int i = 0; i < vg.getChildCount(); i++) {
                tintSheetCards(vg.getChildAt(i), cardColor, depth + 1);
            }
        }
    }

    private static void applyCardDrawable(View view, int cardColor) {
        Object tag = view.getTag(TAG_CARD_CACHED);
        Drawable currentBg = view.getBackground();
        if (tag instanceof Object[] cached && cached[0] == currentBg) {
            GradientDrawable gd = (GradientDrawable) cached[1];
            if ((int) cached[2] != cardColor) {
                gd.setColor(cardColor);
                if (currentBg instanceof RippleDrawable rd) {
                    rd.setColor(ColorStateList.valueOf(
                            XiaomiEngineConfig.isDarkColor(cardColor) ? 0x34FFFFFF : 0x1F000000));
                }
                cached[2] = cardColor;
            }
            return;
        }
        float radius = extractCornerRadius(currentBg, view);
        GradientDrawable fill = new GradientDrawable();
        fill.setCornerRadius(radius);
        fill.setColor(cardColor);
        GradientDrawable mask = new GradientDrawable();
        mask.setCornerRadius(radius);
        mask.setColor(Color.WHITE);
        RippleDrawable ripple = new RippleDrawable(
                ColorStateList.valueOf(XiaomiEngineConfig.isDarkColor(cardColor) ? 0x34FFFFFF : 0x1F000000),
                fill, mask);
        view.setBackgroundTintList(null);
        view.setBackground(ripple);
        view.setTag(TAG_CARD_CACHED, new Object[]{ripple, fill, cardColor});
    }

    private static float extractCornerRadius(Drawable d, View view) {
        if (d != null) {
            try {
                Drawable cur = d.getCurrent();
                if (cur instanceof GradientDrawable gd) {
                    float r = gd.getCornerRadius();
                    if (r > 0.0f) return r;
                    float[] radii = gd.getCornerRadii();
                    if (radii != null && radii.length > 0 && radii[0] > 0.0f) {
                        return radii[0];
                    }
                }
            } catch (Throwable ignored) { }
        }
        return view.getResources().getDisplayMetrics().density * 16.0f;
    }

    private static String viewEntryName(View view) {
        int id = view.getId();
        if (id == View.NO_ID || id == 0) return null;
        Resources res = view.getResources();
        if (res == null) return null;
        ConcurrentHashMap<Integer, String> map;
        synchronized (VIEW_ID_NAMES) {
            map = VIEW_ID_NAMES.computeIfAbsent(res, k -> new ConcurrentHashMap<>());
        }
        String cached = map.get(id);
        if (cached != null) return cached.isEmpty() ? null : cached;
        String name = "";
        try {
            String resolved = res.getResourceEntryName(id);
            if (resolved != null) name = resolved;
        } catch (Throwable ignored) { }
        map.putIfAbsent(id, name);
        return name.isEmpty() ? null : name;
    }

    // ---- Support & Utility Helpers ----

    private static void ensureUtilInitialized(Class<?> utilCls, Context ctx) {
        if (utilCls == null || ctx == null) return;
        Object titles = XiaomiEngineConfig.getStaticField(utilCls, "sFunctionTitleList");
        if (!(titles instanceof List<?> list) || list.isEmpty()) {
            try {
                XiaomiEngineConfig.callStaticMethod(utilCls, "initBottomFunctionRes", ctx);
            } catch (Throwable ignored) { }
        }
        Object values = XiaomiEngineConfig.getStaticField(utilCls, "sBottomValueList");
        if (values instanceof List<?> vList
                && (!vList.contains("kashi_undo") || XiaomiSlotActions.needsGboardActionRefresh(ctx, vList))) {
            XiaomiSlotActions.extendFunctionList(ctx);
        }
    }

    private static ListView findFirstListView(View v) {
        if (v instanceof ListView lv) return lv;
        if (v instanceof ViewGroup vg) {
            for (int i = 0; i < vg.getChildCount(); i++) {
                ListView found = findFirstListView(vg.getChildAt(i));
                if (found != null) return found;
            }
        }
        return null;
    }

    private static synchronized boolean isHyperOsBarAvailable(Context ctx) {
        if (sHyperOsAvailable != null) return sHyperOsAvailable;
        XiaomiEngineConfig.ensureHiddenApi();
        DeviceCapabilities caps = DeviceCapabilities.of(ctx);
        if (!caps.supportsXiaomiBottomBar) {
            if (ctx != null) {
                sHyperOsAvailable = false;
            }
            return false;
        }
        boolean available = false;
        try {
            Class<?> injector = Class.forName(INJECTOR_CLASS);
            boolean hasMethod = false;
            for (Method m : injector.getDeclaredMethods()) {
                if ("addMiuiBottomView".equals(m.getName())) {
                    hasMethod = true;
                    break;
                }
            }
            if (hasMethod && ctx != null) {
                Method getApkPath = XiaomiEngineConfig.findMethod(
                        Class.forName(MODULES_CLASS), "getApkPath", Context.class, String.class);
                if (getApkPath != null && getApkPath.invoke(null, ctx, PHRASE_PKG) != null) {
                    available = true;
                }
            }
        } catch (Throwable ignored) { }
        if (ctx != null) {
            sHyperOsAvailable = available;
        }
        return available;
    }

    private static boolean isPhrasePackageInstalled() {
        Boolean cached = sPhraseInstalled;
        if (cached != null) return cached;
        Context ctx = currentApplicationContext();
        if (ctx != null) {
            boolean installed;
            try {
                ctx.getPackageManager().getPackageInfo(PHRASE_PKG, 0);
                installed = true;
            } catch (Throwable ignored) {
                installed = false;
            }
            sPhraseInstalled = installed;
            return installed;
        }
        return false;
    }

    private static Context currentApplicationContext() {
        XiaomiEngineConfig.ensureHiddenApi();
        try {
            Object app = Class.forName("android.app.ActivityThread").getMethod("currentApplication").invoke(null);
            return app instanceof Context ctx ? ctx : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    // ---- Navigation Inset Stripping & Keyboard Gap Trimming ----

    /**
     * Strips system navigation/gesture bottom insets from {@code mInputFrame} while the HyperOS
     * bottom bar is shown and trims any residual nav-inset padding, bottom margin, or leaf spacer
     * views under the keyboard without touching the user's {@link Prefs#BOTTOM_PADDING} space or
     * bottom-bar button margins (owned solely by {@code CompactBar}).
     */
    private static void fixPadding(ClassLoader cl) {
        if (cl == null || sInFixPadding) return;
        ViewGroup inputFrame = resolveInputFrame(cl);
        if (inputFrame == null) return;
        if (inputFrame.isInLayout()) {
            scheduleFixPaddingPost(inputFrame, cl);
            return;
        }
        sInFixPadding = true;
        try {
            ViewGroup prevFrame = sInsetsFrameRef.get();
            boolean attachedNewFrame = inputFrame != prevFrame
                    || !Boolean.TRUE.equals(inputFrame.getTag(TAG_INSETS_HOOKED));
            if (attachedNewFrame) {
                if (prevFrame != null) {
                    try {
                        if (sFrameLayoutListener != null) {
                            prevFrame.removeOnLayoutChangeListener(sFrameLayoutListener);
                        }
                        if (prevFrame != inputFrame) {
                            prevFrame.setOnApplyWindowInsetsListener(null);
                            prevFrame.setTag(TAG_INSETS_HOOKED, null);
                        }
                    } catch (Throwable ignored) { }
                }
                sInsetsFrameRef = new WeakReference<>(inputFrame);
                sNavStripped = false;
                inputFrame.setTag(TAG_INSETS_HOOKED, Boolean.TRUE);
                inputFrame.setOnApplyWindowInsetsListener((view, windowInsets) ->
                        view.onApplyWindowInsets(stripNav(windowInsets, view, cl)));
                View.OnLayoutChangeListener listener = (v, l, t, r, b, ol, ot, or, ob) -> {
                    if (sInFixPadding) return;
                    if (l == ol && t == ot && r == or && b == ob) return;
                    if (v instanceof ViewGroup vg && vg.isAttachedToWindow()) {
                        scheduleFixPaddingPost(vg, cl);
                    }
                };
                sFrameLayoutListener = listener;
                inputFrame.addOnLayoutChangeListener(listener);
            }

            boolean barShown = isMiuiBottomBarShown(cl);
            if (attachedNewFrame || barShown != sNavStripped) {
                if (requestApplyInsetsSafe(inputFrame)) {
                    sNavStripped = barShown;
                }
            }
            trimKeyboardGap(inputFrame, barShown, cl);
        } catch (Throwable t) {
            Log.e(XiaomiEngineConfig.TAG, "fixPadding failed", t);
        } finally {
            sInFixPadding = false;
        }
    }

    private static void scheduleFixPaddingPost(ViewGroup inputFrame, ClassLoader cl) {
        if (inputFrame == null || Boolean.TRUE.equals(inputFrame.getTag(TAG_FIX_POSTED))) return;
        inputFrame.setTag(TAG_FIX_POSTED, Boolean.TRUE);
        Runnable task = () -> {
            inputFrame.setTag(TAG_FIX_POSTED, null);
            sPendingFixRunnable = null;
            if (!inputFrame.isAttachedToWindow()) return;
            fixPadding(cl);
        };
        sPendingFixRunnable = task;
        inputFrame.post(task);
    }

    private static void cancelPendingFixPadding() {
        Runnable task = sPendingFixRunnable;
        sPendingFixRunnable = null;
        ViewGroup frame = sInsetsFrameRef.get();
        if (frame != null) {
            frame.setTag(TAG_FIX_POSTED, null);
            if (task != null) {
                frame.removeCallbacks(task);
            }
        }
        if (task != null) {
            MAIN_HANDLER.removeCallbacks(task);
        }
    }

    private static boolean requestApplyInsetsSafe(View view) {
        if (view == null || !view.isAttachedToWindow()) return false;
        if (view.isInLayout()) {
            view.post(() -> {
                if (view.isAttachedToWindow()) view.requestApplyInsets();
            });
        } else {
            view.requestApplyInsets();
        }
        return true;
    }

    private static boolean isLargeTabletTaskbar(View view, int bottomInsetPx) {
        if (view == null || bottomInsetPx <= 0) return false;
        try {
            boolean largeScreen = DeviceCapabilities.isTabletDevice(view.getContext())
                    || view.getResources().getConfiguration().smallestScreenWidthDp >= 600;
            if (!largeScreen) return false;
            float density = view.getResources().getDisplayMetrics().density;
            return bottomInsetPx > Math.round(40.0f * density);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static WindowInsets stripNav(WindowInsets windowInsets, View view, ClassLoader cl) {
        if (windowInsets == null || !isThirdPartyIme(cl) || !isMiuiBottomBarShown(cl)) {
            return windowInsets;
        }
        try {
            Insets navIgnoring = windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars());
            int navBottom = navIgnoring.bottom;
            if (navBottom <= 0) {
                navBottom = windowInsets.getInsets(WindowInsets.Type.navigationBars()).bottom;
            }
            if (isLargeTabletTaskbar(view, navBottom)) {
                return windowInsets;
            }
            WindowInsets.Builder builder = new WindowInsets.Builder(windowInsets);
            int[] types = {
                    WindowInsets.Type.navigationBars(),
                    WindowInsets.Type.tappableElement(),
                    WindowInsets.Type.mandatorySystemGestures()
            };
            for (int type : types) {
                Insets insets = windowInsets.getInsets(type);
                if (insets.bottom != 0) {
                    builder.setInsets(type, Insets.of(insets.left, insets.top, insets.right, 0));
                }
            }
            if (navIgnoring.bottom != 0) {
                builder.setInsetsIgnoringVisibility(
                        WindowInsets.Type.navigationBars(),
                        Insets.of(navIgnoring.left, navIgnoring.top, navIgnoring.right, 0));
            }
            return builder.build();
        } catch (Throwable ignored) {
            return windowInsets;
        }
    }

    private static void trimKeyboardGap(ViewGroup inputFrame, boolean barShown, ClassLoader cl) {
        if (!barShown || !isThirdPartyIme(cl)) {
            restoreTrimmed();
            return;
        }
        if (!inputFrame.isAttachedToWindow() || inputFrame.getHeight() <= 0) {
            return;
        }
        int navInset = resolveNavInset(inputFrame);
        if (navInset <= 0) {
            return;
        }
        if (isLargeTabletTaskbar(inputFrame, navInset)) {
            restoreTrimmed();
            return;
        }
        View ownArea = resolveBottomArea(cl);
        View ownBar = resolveBottomView(cl);
        int frameBottom = screenBottom(inputFrame);
        int wantUserPadPx = userBottomPaddingPx(inputFrame);

        for (int i = 0; i < inputFrame.getChildCount(); i++) {
            View child = inputFrame.getChildAt(i);
            if (child == null || child == ownArea || child == ownBar) continue;
            trimViewTree(child, navInset, 0, frameBottom, wantUserPadPx, ownArea, ownBar);
        }
    }

    private static void trimViewTree(
            View view,
            int navInset,
            int depth,
            int frameBottom,
            int wantUserPadPx,
            View ownArea,
            View ownBar) {
        if (view == null || view == ownArea || view == ownBar || view.getVisibility() == View.GONE) {
            return;
        }
        int viewBottom = screenBottom(view);
        int bottomDiff = viewBottom - frameBottom;
        boolean alignedAtBottom = Math.abs(bottomDiff) <= 2;
        boolean alignedAboveNav = Math.abs((viewBottom + navInset) - frameBottom) <= 2;
        if (!alignedAtBottom && !alignedAboveNav) {
            return;
        }

        boolean trimmedPadding = false;
        if (alignedAtBottom) {
            int padBottom = view.getPaddingBottom();
            if (padBottom > 0) {
                if (isGboardInputView(view)) {
                    if (wantUserPadPx <= 0) {
                        if (Math.abs(padBottom - navInset) <= 2) {
                            rememberTrimmed(view, TRIM_PADDING, padBottom);
                            view.setPadding(view.getPaddingLeft(), view.getPaddingTop(), view.getPaddingRight(), 0);
                            trimmedPadding = true;
                        }
                    } else if (padBottom > wantUserPadPx
                            && (Math.abs(padBottom - navInset) <= 2
                            || Math.abs(padBottom - (navInset + wantUserPadPx)) <= 2)) {
                        rememberTrimmed(view, TRIM_PADDING, padBottom);
                        view.setPadding(
                                view.getPaddingLeft(), view.getPaddingTop(), view.getPaddingRight(), wantUserPadPx);
                        trimmedPadding = true;
                    }
                } else if (Math.abs(padBottom - navInset) <= 2) {
                    rememberTrimmed(view, TRIM_PADDING, padBottom);
                    view.setPadding(view.getPaddingLeft(), view.getPaddingTop(), view.getPaddingRight(), 0);
                    trimmedPadding = true;
                }
            }
        }

        ViewGroup.LayoutParams lp = view.getLayoutParams();
        if (depth > 0 && !alignedAtBottom && lp instanceof ViewGroup.MarginLayoutParams mlp) {
            if (mlp.bottomMargin > 0 && Math.abs(mlp.bottomMargin - navInset) <= 2) {
                rememberTrimmed(view, TRIM_MARGIN, mlp.bottomMargin);
                mlp.bottomMargin = 0;
                view.setLayoutParams(lp);
            }
        }

        if (!trimmedPadding && depth > 0 && alignedAtBottom && lp != null && lp.height > 0
                && Math.abs(lp.height - navInset) <= 2
                && (!(view instanceof ViewGroup vg) || vg.getChildCount() <= 0)) {
            rememberTrimmed(view, TRIM_SPACER, lp.height);
            lp.height = 0;
            view.setLayoutParams(lp);
        }

        if (depth >= MAX_TRIM_DEPTH || !(view instanceof ViewGroup vg)) {
            return;
        }
        for (int i = 0; i < vg.getChildCount(); i++) {
            trimViewTree(vg.getChildAt(i), navInset, depth + 1, frameBottom, wantUserPadPx, ownArea, ownBar);
        }
    }

    private static void rememberTrimmed(View view, int kind, int originalValue) {
        if (view != null && !sTrimmed.containsKey(view)) {
            sTrimmed.put(view, new int[]{kind, originalValue});
        }
    }

    private static void restoreTrimmed() {
        if (sTrimmed.isEmpty()) return;
        for (Map.Entry<View, int[]> entry : sTrimmed.entrySet()) {
            View v = entry.getKey();
            int[] state = entry.getValue();
            if (v == null || state == null || state.length < 2) continue;
            try {
                if (state[0] == TRIM_PADDING) {
                    // Never clobber an explicit user Space-under-keyboard padding on InputView.
                    if (isGboardInputView(v) && userBottomPaddingPx(v) > 0) continue;
                    if (v.getPaddingBottom() != state[1]) {
                        v.setPadding(v.getPaddingLeft(), v.getPaddingTop(), v.getPaddingRight(), state[1]);
                    }
                } else {
                    ViewGroup.LayoutParams lp = v.getLayoutParams();
                    if (lp == null) continue;
                    if (state[0] == TRIM_MARGIN && lp instanceof ViewGroup.MarginLayoutParams mlp) {
                        if (mlp.bottomMargin != state[1]) {
                            mlp.bottomMargin = state[1];
                            v.setLayoutParams(lp);
                        }
                    } else if (state[0] == TRIM_SPACER) {
                        if (lp.height != state[1]) {
                            lp.height = state[1];
                            v.setLayoutParams(lp);
                        }
                    }
                }
            } catch (Throwable ignored) { }
        }
        sTrimmed.clear();
    }

    private static ViewGroup resolveInputFrame(ClassLoader cl) {
        Class<?> mgrCls = XiaomiEngineConfig.findClass("com.miui.inputmethod.InputMethodBottomManager", cl);
        if (mgrCls == null) return null;
        Object helper = XiaomiEngineConfig.getStaticField(mgrCls, "sBottomViewHelper");
        Object frame = XiaomiEngineConfig.getObjectField(helper, "mInputFrame");
        return frame instanceof ViewGroup vg ? vg : null;
    }

    private static View resolveBottomArea(ClassLoader cl) {
        Class<?> mgrCls = XiaomiEngineConfig.findClass("com.miui.inputmethod.InputMethodBottomManager", cl);
        if (mgrCls == null) return null;
        Object helper = XiaomiEngineConfig.getStaticField(mgrCls, "sBottomViewHelper");
        Object area = XiaomiEngineConfig.getObjectField(helper, "mMiuiBottomArea");
        return area instanceof View v ? v : null;
    }

    private static View resolveBottomView(ClassLoader cl) {
        Class<?> mgrCls = XiaomiEngineConfig.findClass("com.miui.inputmethod.InputMethodBottomManager", cl);
        if (mgrCls == null) return null;
        Object bv = XiaomiEngineConfig.getStaticField(mgrCls, "sBottomView");
        return bv instanceof View v ? v : null;
    }

    private static boolean isMiuiBottomBarShown(ClassLoader cl) {
        if (cl == null) return false;
        Class<?> utilCls = XiaomiEngineConfig.findClass("com.miui.inputmethod.InputMethodUtil", cl);
        if (utilCls == null) return false;
        Object canShow = XiaomiEngineConfig.getStaticField(utilCls, "sCanShowMiuiBottom");
        if (!Boolean.TRUE.equals(canShow)) return false;
        View area = resolveBottomArea(cl);
        if (area != null && area.getVisibility() == View.VISIBLE) {
            return true;
        }
        View bottom = resolveBottomView(cl);
        return bottom != null && bottom.getVisibility() == View.VISIBLE && bottom.isAttachedToWindow();
    }

    private static boolean isThirdPartyIme(ClassLoader cl) {
        Class<?> mgrCls = XiaomiEngineConfig.findClass("com.miui.inputmethod.InputMethodBottomManager", cl);
        String pkg = null;
        if (mgrCls != null) {
            Object helper = XiaomiEngineConfig.getStaticField(mgrCls, "sBottomViewHelper");
            Object nameObj = XiaomiEngineConfig.getObjectField(helper, "mImePackageName");
            if (nameObj instanceof String s && !s.isEmpty()) {
                pkg = s;
            }
            if (pkg == null) {
                Object imsObj = XiaomiEngineConfig.getObjectField(helper, "mInputMethodService");
                if (imsObj instanceof InputMethodService ims) {
                    pkg = ims.getPackageName();
                }
            }
        }
        if (pkg == null) {
            InputMethodService ims = XiaomiSlotActions.currentIms();
            if (ims != null) pkg = ims.getPackageName();
        }
        if (pkg == null) {
            Context app = currentApplicationContext();
            if (app != null) pkg = app.getPackageName();
        }
        return pkg != null && !XIAOMI_IMES.contains(pkg);
    }

    private static int resolveNavInset(View view) {
        if (view == null) return 0;
        try {
            WindowInsets root = view.getRootWindowInsets();
            if (root == null) return 0;
            int nav = root.getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars()).bottom;
            if (nav > 0) return nav;
            int gestures = root.getInsets(WindowInsets.Type.mandatorySystemGestures()).bottom;
            if (gestures > 0) return gestures;
            return root.getInsets(WindowInsets.Type.tappableElement()).bottom;
        } catch (Throwable ignored) {
            return 0;
        }
    }

    private static int userBottomPaddingPx(View view) {
        if (view == null) return 0;
        try {
            int dp = Prefs.effectiveInt(GlassPrefs.get(), Prefs.BOTTOM_PADDING);
            if (dp <= 0) return 0;
            return Math.round(dp * view.getResources().getDisplayMetrics().density);
        } catch (Throwable ignored) {
            return 0;
        }
    }

    private static boolean isGboardInputView(View view) {
        return view != null && GBOARD_INPUT_VIEW.equals(view.getClass().getName());
    }

    private static int screenBottom(View view) {
        view.getLocationOnScreen(SCRATCH_LOC);
        return SCRATCH_LOC[1] + view.getHeight();
    }
}
