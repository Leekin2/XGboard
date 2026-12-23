package io.github.leekin2.xgboard.xiaomi;

import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.content.res.Resources;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.RippleDrawable;
import android.inputmethodservice.InputMethodService;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.Window;
import android.view.WindowManager;
import android.widget.PopupWindow;
import io.github.leekin2.xgboard.CompactBar;
import io.github.leekin2.xgboard.GlassPrefs;
import io.github.leekin2.xgboard.Prefs;
import io.github.leekin2.xgboard.visual.GlassVisualRuntime;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Pure-Java cross-window frosted glass and IME input-area visibility coordinator for HyperOS
 * clipboard, switcher, and function-picker popups.
 */
public final class XiaomiGlassHelper {
    private static final int TAG_GLASS_HOOKED = 0x7A5A3101;
    private static final int TAG_CARD_GLASS = 0x7A5A3102;
    private static final int TAG_DETACH_WATCHED = 0x7A5A3103;
    private static final int TAG_OUTLINE_SET = 0x7A5A3104;
    private static final int TAG_DETACH_POPUP_REF = 0x7A5A3105;
    private static final int TAG_POPUP_STATE = 0x7A5A3106;
    private static final int TAG_RV_WATCHED = 0x7A5A3107;
    private static final int TAG_BEHIND_BAR_DETACH_WATCHED = 0x7A5A3108;
    private static final int TAG_BEHIND_BAR_POPUP_REF = 0x7A5A3109;
    /** {@code WindowManager.LayoutParams.TYPE_APPLICATION_MEDIA_OVERLAY} ({@code @hide}, mSubLayer = -1). */
    static final int TYPE_APPLICATION_MEDIA_OVERLAY = 1004;
    private static final long BEHIND_BAR_START_GRACE_MS = 600L;

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final WeakHashMap<Resources, ConcurrentHashMap<Integer, String>> ID_NAMES =
            new WeakHashMap<>();
    private static final WeakHashMap<Object, Long> ACTIVE_HIDING_POPUPS = new WeakHashMap<>();
    private static final WeakHashMap<Object, Long> BEHIND_BAR_POPUPS = new WeakHashMap<>();
    private static volatile int sBehindBarCount;
    private static final List<WeakReference<View>> HIDDEN_KEYBOARD_VIEWS = new ArrayList<>();
    private static final Set<View> ACTIVE_POPUP_SURFACES =
            Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));

    private static volatile boolean sBlurApiMissing;
    private static volatile Method sGetViewRootImpl;
    private static volatile Method sCreateBlurDrawable;
    private static volatile Method sBlurSetRadius;
    private static volatile Method sBlurSetCorners4;
    private static volatile Method sBlurSetCorner1;
    private static volatile Method sBlurSetVisible;
    private static volatile boolean sBlurMethodsResolved;
    private static volatile Field sMaterialTypeField;
    private static volatile boolean sMaterialTypeMissing;

    private static volatile boolean sSystemBlurEnabled = true;
    private static volatile boolean sBlurListenerRegistered;
    private static volatile boolean sPrefsListenerRegistered;

    private static final SharedPreferences.OnSharedPreferenceChangeListener PREFS_LISTENER =
            (sp, key) -> {
                if (key == null || Prefs.GLASS.equals(key) || Prefs.BAR_GLASS.equals(key)
                        || Prefs.GLASS_OPACITY.equals(key) || Prefs.GLASS_BLUR.equals(key)) {
                    if (!isGlassModeOn()) {
                        MAIN.post(() -> {
                            clearAllBehindBarPopups();
                            restoreAllHiddenKeyboards();
                            refreshActivePopupsNow();
                        });
                    } else {
                        refreshActivePopups();
                    }
                }
            };

    private XiaomiGlassHelper() { }

    // ---- Shared Opacity & Blur Formulas (unified with XiaomiHyperMaterial) ----

    /** Returns body tint alpha [0..255] matching the keyboard glass opacity slider. */
    static int bodyAlpha() {
        int opacity = readOpacityPercent();
        return Math.round(255.0f * (100 - opacity) / 100.0f);
    }

    /** Returns blur radius in pixels using the shared {@link XiaomiHyperMaterial} formula. */
    static int blurRadiusPx() {
        return blurRadiusPx(null);
    }

    static int blurRadiusPx(Context ctx) {
        return XiaomiHyperMaterial.computeBlurRadiusPx(ctx, readBlurStrength());
    }

    private static int readOpacityPercent() {
        int opacity = 40;
        try {
            SharedPreferences p = GlassPrefs.get();
            if (p != null) opacity = p.getInt(Prefs.GLASS_OPACITY, 40);
        } catch (Throwable ignored) { }
        return Math.max(0, Math.min(100, opacity));
    }

    private static int readBlurStrength() {
        int strength = 20;
        try {
            SharedPreferences p = GlassPrefs.get();
            if (p != null) {
                String raw = p.getString(Prefs.GLASS_BLUR, "20");
                if (raw != null) strength = Integer.parseInt(raw.trim());
            }
        } catch (Throwable ignored) { }
        return Math.max(0, Math.min(100, strength));
    }

    static boolean isGlassModeOn() {
        try {
            SharedPreferences p = GlassPrefs.get();
            if (p != null) {
                return p.getBoolean(Prefs.GLASS, true) && p.getBoolean(Prefs.BAR_GLASS, true);
            }
        } catch (Throwable ignored) { }
        return XiaomiEngineConfig.isGlassActive() && XiaomiEngineConfig.isBarGlass();
    }

    private static boolean resolveEffectiveDark(View surface, boolean fallbackDark) {
        Boolean detected = XiaomiHyperMaterial.getDetectedDarkMode(surface);
        if (detected != null) return detected;
        if (surface != null) {
            return XiaomiBarEngine.isActiveDarkMode(surface.getContext());
        }
        return fallbackDark;
    }

    // ---- Keyboard Visibility Coordination (Zero Key Bleed-Through) ----

    /** True while at least one translucent popup has hidden the keyboard beneath it. */
    static boolean isKeyboardHiddenForPopup() {
        pruneInactivePopups();
        synchronized (ACTIVE_HIDING_POPUPS) {
            return !ACTIVE_HIDING_POPUPS.isEmpty();
        }
    }

    /** Clears all behind-bar popup registrations and refreshes IME insets & backdrop cleanly. */
    public static void clearAllBehindBarPopups() {
        boolean hadAny;
        synchronized (BEHIND_BAR_POPUPS) {
            hadAny = !BEHIND_BAR_POPUPS.isEmpty();
            BEHIND_BAR_POPUPS.clear();
            sBehindBarCount = 0;
        }
        if (hadAny) {
            XiaomiHyperMaterial.refreshForOverlayStateNow();
            CompactBar.requestImeInsetsRefresh();
            CompactBar.refreshBarNow();
        }
    }

    /**
     * Marks or unmarks a full-height {@code TYPE_APPLICATION_MEDIA_OVERLAY} ({@code mSubLayer=-1})
     * popup that renders behind the HyperOS bottom bar icons. When active, the popup owns its own
     * single-piece {@code BackdropGlassLayer} all the way to screen bottom, the IME window hides
     * its {@code HyperMaterialBackdrop} (0 flash), and {@link CompactBar} restricts IME touchable
     * insets to the bottom bar strip while skipping {@code barTop} popup clipping.
     */
    public static void setPopupBehindBar(Object popup, boolean behindBar) {
        if (popup == null) {
            if (!behindBar) clearAllBehindBarPopups();
            return;
        }
        boolean effective = behindBar && isGlassModeOn();
        boolean changed;
        synchronized (BEHIND_BAR_POPUPS) {
            boolean wasActive = !BEHIND_BAR_POPUPS.isEmpty();
            pruneInactiveBehindBarPopupsLocked();
            if (effective) {
                BEHIND_BAR_POPUPS.put(popup, SystemClock.uptimeMillis());
                changed = !wasActive || BEHIND_BAR_POPUPS.size() == 1;
            } else {
                boolean removed = BEHIND_BAR_POPUPS.remove(popup) != null;
                changed = removed || (wasActive && BEHIND_BAR_POPUPS.isEmpty());
            }
            sBehindBarCount = BEHIND_BAR_POPUPS.size();
        }
        if (effective) {
            if (popup instanceof PopupWindow pw) {
                View content = pw.getContentView();
                if (content != null) {
                    content.setTag(TAG_BEHIND_BAR_POPUP_REF, new WeakReference<>(popup));
                    if (!Boolean.TRUE.equals(content.getTag(TAG_BEHIND_BAR_DETACH_WATCHED))) {
                        content.setTag(TAG_BEHIND_BAR_DETACH_WATCHED, Boolean.TRUE);
                        content.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                            @Override
                            public void onViewAttachedToWindow(View v) { }

                            @Override
                            public void onViewDetachedFromWindow(View v) {
                                Object ref = v.getTag(TAG_BEHIND_BAR_POPUP_REF);
                                Object cur = ref instanceof WeakReference<?> wr ? wr.get() : null;
                                if (cur != null) {
                                    setPopupBehindBar(cur, false);
                                }
                            }
                        });
                    }
                }
            }
            View surface = extractPopupSurface(popup);
            if (surface != null && surface.isAttachedToWindow()) {
                refreshPopupSurface(surface);
                XiaomiHyperMaterial.refreshForOverlayStateNow();
            } else {
                XiaomiHyperMaterial.refreshForOverlayState();
            }
            CompactBar.requestImeInsetsRefresh();
            CompactBar.refreshBarNow();
        } else if (changed) {
            // Also drop hiding state synchronously if this popup was hiding keyboard, preventing 1-frame double-rim.
            synchronized (ACTIVE_HIDING_POPUPS) {
                ACTIVE_HIDING_POPUPS.remove(popup);
            }
            XiaomiHyperMaterial.refreshForOverlayStateNow();
            CompactBar.requestImeInsetsRefresh();
            CompactBar.refreshBarNow();
        }
    }

    /** True while at least one full-height behind-bar popup is active (used by CompactBar insets). */
    public static boolean isPopupBehindBarActive() {
        if (sBehindBarCount == 0) return false;
        boolean emptied;
        boolean active;
        synchronized (BEHIND_BAR_POPUPS) {
            boolean wasActive = !BEHIND_BAR_POPUPS.isEmpty();
            pruneInactiveBehindBarPopupsLocked();
            sBehindBarCount = BEHIND_BAR_POPUPS.size();
            active = sBehindBarCount > 0;
            emptied = wasActive && !active;
        }
        if (emptied) {
            XiaomiHyperMaterial.refreshForOverlayState();
            CompactBar.requestImeInsetsRefresh();
            CompactBar.refreshBarNow();
        }
        return active;
    }

    /**
     * True once an active behind-bar popup's surface is attached and shown, so hiding the IME
     * window's {@link XiaomiHyperMaterial} backdrop produces zero unblurred flash.
     */
    static boolean isPopupBehindBarReady() {
        if (sBehindBarCount == 0) return false;
        boolean emptied;
        boolean ready = false;
        synchronized (BEHIND_BAR_POPUPS) {
            boolean wasActive = !BEHIND_BAR_POPUPS.isEmpty();
            pruneInactiveBehindBarPopupsLocked();
            sBehindBarCount = BEHIND_BAR_POPUPS.size();
            for (Object p : BEHIND_BAR_POPUPS.keySet()) {
                View surface = extractPopupSurface(p);
                if (surface != null && surface.isAttachedToWindow() && surface.isShown()
                        && surface.getHeight() > 0) {
                    ready = true;
                    break;
                }
                if (p instanceof PopupWindow pw && pw.isShowing()) {
                    View content = pw.getContentView();
                    if (content != null && content.isAttachedToWindow() && content.isShown()
                            && content.getHeight() > 0) {
                        ready = true;
                        break;
                    }
                }
            }
            emptied = wasActive && BEHIND_BAR_POPUPS.isEmpty();
        }
        if (emptied) {
            CompactBar.requestImeInsetsRefresh();
        }
        return ready;
    }

    /** True when {@code root} belongs to a popup actively styled by {@link XiaomiGlassHelper}. */
    public static boolean isManagedPopupRoot(View root) {
        if (root == null) return false;
        if (isBehindBarPopupRoot(root)) return true;
        synchronized (ACTIVE_POPUP_SURFACES) {
            for (View v : ACTIVE_POPUP_SURFACES) {
                if (v != null && v.isAttachedToWindow() && v.getRootView() == root) {
                    return true;
                }
            }
        }
        return false;
    }

    /** True when {@code surface} belongs to a full-height behind-bar popup window. */
    static boolean isPopupSurfaceBehindBar(View surface) {
        if (surface == null) return false;
        View root = surface.getRootView();
        if (root != null && root.getLayoutParams() instanceof WindowManager.LayoutParams wlp
                && wlp.type == TYPE_APPLICATION_MEDIA_OVERLAY) {
            return true;
        }
        if (sBehindBarCount == 0) return false;
        Object raw = surface.getTag(TAG_POPUP_STATE);
        Object taggedPopup = raw instanceof PopupSurfaceState st ? st.popupRef.get() : null;
        synchronized (BEHIND_BAR_POPUPS) {
            pruneInactiveBehindBarPopupsLocked();
            sBehindBarCount = BEHIND_BAR_POPUPS.size();
            if (taggedPopup != null && BEHIND_BAR_POPUPS.containsKey(taggedPopup)) {
                return true;
            }
            for (Object p : BEHIND_BAR_POPUPS.keySet()) {
                if (extractPopupSurface(p) == surface) return true;
                if (p instanceof PopupWindow pw && pw.getContentView() == surface) return true;
            }
        }
        return false;
    }

    /** True when {@code root} is a behind-bar popup window decor view (must not be clipped at barTop). */
    public static boolean isBehindBarPopupRoot(View root) {
        if (root == null) return false;
        if (root.getLayoutParams() instanceof WindowManager.LayoutParams wlp
                && wlp.type == TYPE_APPLICATION_MEDIA_OVERLAY) {
            return true;
        }
        if (sBehindBarCount == 0) return false;
        synchronized (BEHIND_BAR_POPUPS) {
            pruneInactiveBehindBarPopupsLocked();
            sBehindBarCount = BEHIND_BAR_POPUPS.size();
            for (Object p : BEHIND_BAR_POPUPS.keySet()) {
                if (p instanceof PopupWindow pw) {
                    View content = pw.getContentView();
                    if (content != null && content.getRootView() == root) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static void pruneInactiveBehindBarPopupsLocked() {
        long now = SystemClock.uptimeMillis();
        Iterator<java.util.Map.Entry<Object, Long>> it = BEHIND_BAR_POPUPS.entrySet().iterator();
        while (it.hasNext()) {
            java.util.Map.Entry<Object, Long> e = it.next();
            Object p = e.getKey();
            Long registeredAt = e.getValue();
            if (p == null) {
                it.remove();
            } else if (p instanceof PopupWindow pw) {
                View content = pw.getContentView();
                boolean alive = pw.isShowing()
                        || (content != null && content.isAttachedToWindow() && content.isShown());
                if (!alive && (registeredAt == null || (now - registeredAt) >= BEHIND_BAR_START_GRACE_MS)) {
                    it.remove();
                }
            }
        }
    }

    /**
     * Hides Gboard's keyboard views ({@code inputArea} / {@code candidatesArea} and the panels in
     * front of them, strictly excluding the HyperOS bottom bar) via {@code setAlpha(0f)} while a
     * translucent popup is open above them, preserving layout height and keeping the IME-window
     * backdrop intact.
     */
    static void hideKeyboardForPopup(Object popup, ClassLoader phraseCl) {
        if (popup == null || !isGlassModeOn()) return;
        pruneInactivePopups();
        synchronized (ACTIVE_HIDING_POPUPS) {
            ACTIVE_HIDING_POPUPS.put(popup, SystemClock.uptimeMillis());
        }
        applyKeyboardAlphaHidden(phraseCl);
        XiaomiHyperMaterial.refreshForOverlayState();
        CompactBar.refreshBarNow();

        if (popup instanceof PopupWindow pw) {
            View content = pw.getContentView();
            if (content != null) {
                // Always update the popup reference tag so reused content views release the NEW popup.
                content.setTag(TAG_DETACH_POPUP_REF, new WeakReference<>(popup));
                if (!Boolean.TRUE.equals(content.getTag(TAG_DETACH_WATCHED))) {
                    content.setTag(TAG_DETACH_WATCHED, Boolean.TRUE);
                    content.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                        @Override
                        public void onViewAttachedToWindow(View v) { }

                        @Override
                        public void onViewDetachedFromWindow(View v) {
                            Object ref = v.getTag(TAG_DETACH_POPUP_REF);
                            Object currentPopup = ref instanceof WeakReference<?> wr ? wr.get() : null;
                            restoreKeyboardForPopup(currentPopup);
                        }
                    });
                }
            }
        }
    }

    static void restoreKeyboardForPopup(Object popup) {
        boolean hadBehindBar = false;
        if (popup != null) {
            synchronized (ACTIVE_HIDING_POPUPS) {
                ACTIVE_HIDING_POPUPS.remove(popup);
            }
            synchronized (BEHIND_BAR_POPUPS) {
                hadBehindBar = BEHIND_BAR_POPUPS.remove(popup) != null;
                pruneInactiveBehindBarPopupsLocked();
                sBehindBarCount = BEHIND_BAR_POPUPS.size();
            }
            View surface = extractPopupSurface(popup);
            if (surface != null) {
                XiaomiHyperMaterial.clearPopupMaterial(surface);
                ACTIVE_POPUP_SURFACES.remove(surface);
            }
        }
        pruneInactivePopups();
        boolean noneHiding;
        synchronized (ACTIVE_HIDING_POPUPS) {
            noneHiding = ACTIVE_HIDING_POPUPS.isEmpty();
        }
        if (noneHiding) {
            restoreAllHiddenKeyboards();
        }
        if (hadBehindBar) {
            XiaomiHyperMaterial.refreshForOverlayStateNow();
            CompactBar.requestImeInsetsRefresh();
        } else {
            XiaomiHyperMaterial.refreshForOverlayState();
        }
        CompactBar.refreshBarNow();
    }

    static void restoreAllHiddenKeyboards() {
        boolean hadAny;
        synchronized (ACTIVE_HIDING_POPUPS) {
            hadAny = !ACTIVE_HIDING_POPUPS.isEmpty();
            ACTIVE_HIDING_POPUPS.clear();
        }
        boolean hadBehindBar;
        synchronized (BEHIND_BAR_POPUPS) {
            hadBehindBar = !BEHIND_BAR_POPUPS.isEmpty();
            BEHIND_BAR_POPUPS.clear();
            sBehindBarCount = 0;
        }
        synchronized (HIDDEN_KEYBOARD_VIEWS) {
            for (WeakReference<View> ref : HIDDEN_KEYBOARD_VIEWS) {
                View v = ref.get();
                if (v != null && v.getAlpha() != 1.0f) {
                    v.setAlpha(1.0f);
                }
            }
            HIDDEN_KEYBOARD_VIEWS.clear();
        }
        if (hadAny || hadBehindBar) {
            XiaomiHyperMaterial.refreshForOverlayStateNow();
            if (hadBehindBar) {
                CompactBar.requestImeInsetsRefresh();
            }
            CompactBar.refreshBarNow();
        }
    }

    private static void pruneInactivePopups() {
        boolean emptied;
        long now = SystemClock.uptimeMillis();
        synchronized (ACTIVE_HIDING_POPUPS) {
            boolean wasNonEmpty = !ACTIVE_HIDING_POPUPS.isEmpty();
            Iterator<java.util.Map.Entry<Object, Long>> it = ACTIVE_HIDING_POPUPS.entrySet().iterator();
            while (it.hasNext()) {
                java.util.Map.Entry<Object, Long> e = it.next();
                Object p = e.getKey();
                Long registeredAt = e.getValue();
                if (p == null) {
                    it.remove();
                } else if (p instanceof PopupWindow pw) {
                    View content = pw.getContentView();
                    boolean alive = pw.isShowing()
                            || (content != null && content.isAttachedToWindow() && content.isShown());
                    if (!alive && (registeredAt == null || (now - registeredAt) >= BEHIND_BAR_START_GRACE_MS)) {
                        it.remove();
                    }
                }
            }
            emptied = wasNonEmpty && ACTIVE_HIDING_POPUPS.isEmpty();
        }
        if (emptied) {
            restoreAllHiddenKeyboards();
        }
    }

    private static View extractPopupSurface(Object popup) {
        if (popup == null) return null;
        Object inside = XiaomiEngineConfig.getObjectField(popup, "insideView");
        if (inside instanceof View v) return v;
        if (popup instanceof PopupWindow pw) return pw.getContentView();
        return null;
    }

    private static void applyKeyboardAlphaHidden(ClassLoader phraseCl) {
        try {
            Class<?> mgrCls = XiaomiEngineConfig.findClass(
                    "com.miui.inputmethod.InputMethodBottomManager", phraseCl);
            Object helper = mgrCls != null ? XiaomiEngineConfig.getStaticField(mgrCls, "sBottomViewHelper") : null;
            View bottomView = mgrCls != null && XiaomiEngineConfig.getStaticField(mgrCls, "sBottomView") instanceof View bv
                    ? bv : null;
            View bottomArea = helper != null && XiaomiEngineConfig.getObjectField(helper, "mMiuiBottomArea") instanceof View ba
                    ? ba : null;

            View inputArea = null;
            View candidatesArea = null;
            Object frameObj = helper != null ? XiaomiEngineConfig.getObjectField(helper, "mInputFrame") : null;
            if (frameObj instanceof View fv) {
                inputArea = fv;
            }
            View content = null;
            InputMethodService ims = XiaomiSlotActions.currentIms();
            if (ims != null) {
                Dialog dlg = ims.getWindow();
                Window win = dlg != null ? dlg.getWindow() : null;
                View decor = win != null ? win.getDecorView() : null;
                if (decor != null) {
                    if (inputArea == null) inputArea = decor.findViewById(android.R.id.inputArea);
                    candidatesArea = decor.findViewById(android.R.id.candidatesArea);
                    content = decor.findViewById(android.R.id.content);
                }
            }

            if (inputArea != null) {
                hideExcludingBar(inputArea, bottomArea, bottomView);
            }
            if (candidatesArea != null) {
                hideExcludingBar(candidatesArea, bottomArea, bottomView);
            }
            hidePanelsInFront(content, inputArea, bottomArea, bottomView);
        } catch (Throwable t) {
            Log.w(XiaomiEngineConfig.TAG, "hideKeyboardForPopup failed: " + t);
        }
    }

    /**
     * The shortcut menu and Gboard's other panels are not part of the input area. They lie in a layer
     * of their own beside it and would show through the clipboard. A floating keyboard lies in that
     * layer as well; it has its own glass panel and stays as it is.
     */
    private static void hidePanelsInFront(View content, View inputArea, View bottomArea, View bottomView) {
        if (!(content instanceof ViewGroup group) || inputArea == null
                || !GlassVisualRuntime.isDockedKeyboardVisible(inputArea)) {
            return;
        }
        View keyboardBranch = inputArea;
        while (keyboardBranch.getParent() != group) {
            if (!(keyboardBranch.getParent() instanceof View parent)) return;
            keyboardBranch = parent;
        }
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (child != keyboardBranch) {
                hideExcludingBar(child, bottomArea, bottomView);
            }
        }
    }

    private static void hideExcludingBar(View target, View bottomArea, View bottomView) {
        if (target == null || target == bottomArea || target == bottomView
                || XiaomiHyperMaterial.isBottomBarSubtree(target)) {
            return;
        }
        if (containsBottomBar(target, bottomArea, bottomView)) {
            if (target instanceof ViewGroup vg) {
                for (int i = 0; i < vg.getChildCount(); i++) {
                    hideExcludingBar(vg.getChildAt(i), bottomArea, bottomView);
                }
            }
            return;
        }
        synchronized (HIDDEN_KEYBOARD_VIEWS) {
            if (target.getAlpha() != 0.0f) {
                target.setAlpha(0.0f);
            }
            boolean tracked = false;
            Iterator<WeakReference<View>> it = HIDDEN_KEYBOARD_VIEWS.iterator();
            while (it.hasNext()) {
                View existing = it.next().get();
                if (existing == null) {
                    it.remove();
                } else if (existing == target) {
                    tracked = true;
                }
            }
            if (!tracked) {
                HIDDEN_KEYBOARD_VIEWS.add(new WeakReference<>(target));
            }
        }
    }

    private static boolean containsBottomBar(View root, View a, View b) {
        if (root == null) return false;
        if (root == a || root == b || XiaomiHyperMaterial.isBottomBarSubtree(root)) return true;
        if (root instanceof ViewGroup vg) {
            for (int i = 0; i < vg.getChildCount(); i++) {
                if (containsBottomBar(vg.getChildAt(i), a, b)) return true;
            }
        }
        return false;
    }

    // ---- Clipboard Popup Frosted Glass ----

    /**
     * Applies seamless frosted glass styling to {@code InputMethodClipboardPhrasePopupView}.
     * Avoids per-frame 120Hz {@code OnPreDrawListener} tree walks by tinting cards on attach,
     * layout change, and RecyclerView scroll events.
     */
    static void applyClipboardPopupGlass(Object popup, View surface, boolean dark, ClassLoader phraseCl) {
        if (popup == null || surface == null) return;
        try {
            watchSystemBlur(surface.getContext());
            boolean effectiveDark = resolveEffectiveDark(surface, dark);
            clearPopupWrappersAndInner(popup, surface);

            boolean floating = isFloatingClipboardPopup(popup);
            float density = surface.getResources().getDisplayMetrics().density;
            float topCorner = XiaomiHyperMaterial.TOP_CORNER_DP * density;
            float bottomCorner = floating ? topCorner : 0.0f;

            PopupSurfaceState state = new PopupSurfaceState(
                    popup, phraseCl, topCorner, bottomCorner, !floating, true);
            surface.setTag(TAG_POPUP_STATE, state);
            ACTIVE_POPUP_SURFACES.add(surface);

            applySurfaceGlass(surface, effectiveDark, topCorner, bottomCorner, !floating, phraseCl);
            tintGlassCards(surface, effectiveDark, 0);
            watchClipboardRecyclerView(popup, surface);
            CompactBar.refreshBarNow();

            if (surface.getTag(TAG_GLASS_HOOKED) == null) {
                surface.setTag(TAG_GLASS_HOOKED, Boolean.TRUE);
                surface.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                    @Override
                    public void onViewAttachedToWindow(View v) {
                        if (!isGlassModeOn()) {
                            teardownSurfaceGlass(v);
                            return;
                        }
                        ACTIVE_POPUP_SURFACES.add(v);
                        refreshPopupSurface(v);
                        if (isPopupSurfaceBehindBar(v)) {
                            XiaomiHyperMaterial.refreshForOverlayStateNow();
                            CompactBar.requestImeInsetsRefresh();
                        }
                        v.post(() -> {
                            if (!v.isAttachedToWindow()) return;
                            if (!isGlassModeOn()) {
                                teardownSurfaceGlass(v);
                                return;
                            }
                            refreshPopupSurface(v);
                            if (isPopupSurfaceBehindBar(v)) {
                                XiaomiHyperMaterial.refreshForOverlayStateNow();
                                CompactBar.requestImeInsetsRefresh();
                            }
                            CompactBar.refreshBarNow();
                        });
                    }

                    @Override
                    public void onViewDetachedFromWindow(View v) {
                        ACTIVE_POPUP_SURFACES.remove(v);
                        Object raw = v.getTag(TAG_POPUP_STATE);
                        Object p = raw instanceof PopupSurfaceState st ? st.popupRef.get() : null;
                        if (p != null) {
                            setPopupBehindBar(p, false);
                        }
                        XiaomiHyperMaterial.clearPopupMaterial(v);
                        Drawable bg = v.getBackground();
                        if (bg instanceof PopupGlassLayer layer) {
                            layer.release();
                        }
                    }
                });
                surface.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
                    if ((r - l) != (or - ol) || (b - t) != (ob - ot)) {
                        if (!isGlassModeOn()) {
                            teardownSurfaceGlass(v);
                            return;
                        }
                        refreshPopupSurface(v);
                        if (isPopupSurfaceBehindBar(v) && (b - t) > 0) {
                            XiaomiHyperMaterial.refreshForOverlayStateNow();
                            CompactBar.requestImeInsetsRefresh();
                        }
                    }
                });
            }
        } catch (Throwable t) {
            Log.w(XiaomiEngineConfig.TAG, "applyClipboardPopupGlass failed: " + t);
        }
    }

    /**
     * Applies real cross-window frosted glass to floating popups (IME switcher & function picker).
     */
    static void applyFloatingPopupGlass(PopupWindow popup, View surface, boolean dark, float cornerDp) {
        if (popup == null || surface == null) return;
        try {
            watchSystemBlur(surface.getContext());
            boolean effectiveDark = resolveEffectiveDark(surface, dark);
            popup.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            surface.setBackgroundTintList(null);
            float cornerPx = cornerDp * surface.getResources().getDisplayMetrics().density;

            PopupSurfaceState state = new PopupSurfaceState(
                    popup, null, cornerPx, cornerPx, false, false);
            surface.setTag(TAG_POPUP_STATE, state);
            ACTIVE_POPUP_SURFACES.add(surface);

            applySurfaceGlass(surface, effectiveDark, cornerPx, cornerPx, false, null);

            if (surface.getTag(TAG_GLASS_HOOKED) == null) {
                surface.setTag(TAG_GLASS_HOOKED, Boolean.TRUE);
                surface.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                    @Override
                    public void onViewAttachedToWindow(View v) {
                        if (!isGlassModeOn()) {
                            teardownSurfaceGlass(v);
                            return;
                        }
                        ACTIVE_POPUP_SURFACES.add(v);
                        refreshPopupSurface(v);
                        v.post(() -> {
                            if (v.isAttachedToWindow()) {
                                refreshPopupSurface(v);
                            }
                        });
                    }

                    @Override
                    public void onViewDetachedFromWindow(View v) {
                        ACTIVE_POPUP_SURFACES.remove(v);
                        XiaomiHyperMaterial.clearPopupMaterial(v);
                        Drawable bg = v.getBackground();
                        if (bg instanceof PopupGlassLayer layer) {
                            layer.release();
                        }
                    }
                });
            }
        } catch (Throwable t) {
            Log.w(XiaomiEngineConfig.TAG, "applyFloatingPopupGlass failed: " + t);
        }
    }

    private static void watchClipboardRecyclerView(Object popup, View surface) {
        try {
            Object rvObj = XiaomiEngineConfig.getObjectField(popup, "mRecyclerView");
            if (!(rvObj instanceof ViewGroup rv)) return;
            if (Boolean.TRUE.equals(rv.getTag(TAG_RV_WATCHED))) return;
            rv.setTag(TAG_RV_WATCHED, Boolean.TRUE);
            WeakReference<View> surfaceRef = new WeakReference<>(surface);
            rv.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
                if (!isGlassModeOn()) return;
                View s = surfaceRef.get();
                if (s != null && v instanceof ViewGroup vg && v.isShown()) {
                    tintVisibleRecyclerChildren(vg, resolveEffectiveDark(s, true));
                }
            });
            final android.view.ViewTreeObserver.OnScrollChangedListener scrollL = () -> {
                if (!isGlassModeOn()) return;
                View s = surfaceRef.get();
                if (s != null && rv.isShown() && rv.isAttachedToWindow()) {
                    tintVisibleRecyclerChildren(rv, resolveEffectiveDark(s, true));
                }
            };
            final java.util.concurrent.atomic.AtomicReference<WeakReference<android.view.ViewTreeObserver>> vtoHolder =
                    new java.util.concurrent.atomic.AtomicReference<>(null);
            if (rv.isAttachedToWindow()) {
                android.view.ViewTreeObserver initialVto = rv.getViewTreeObserver();
                if (initialVto.isAlive()) {
                    initialVto.addOnScrollChangedListener(scrollL);
                    vtoHolder.set(new WeakReference<>(initialVto));
                }
            }
            rv.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                @Override
                public void onViewAttachedToWindow(View v) {
                    android.view.ViewTreeObserver vto = v.getViewTreeObserver();
                    WeakReference<android.view.ViewTreeObserver> prevRef = vtoHolder.get();
                    android.view.ViewTreeObserver prev = prevRef != null ? prevRef.get() : null;
                    if (prev != vto && vto.isAlive()) {
                        if (prev != null && prev.isAlive()) {
                            try { prev.removeOnScrollChangedListener(scrollL); } catch (Throwable ignored) { }
                        }
                        try { vto.removeOnScrollChangedListener(scrollL); } catch (Throwable ignored) { }
                        vto.addOnScrollChangedListener(scrollL);
                        vtoHolder.set(new WeakReference<>(vto));
                    }
                }

                @Override
                public void onViewDetachedFromWindow(View v) {
                    WeakReference<android.view.ViewTreeObserver> prevRef = vtoHolder.getAndSet(null);
                    android.view.ViewTreeObserver prev = prevRef != null ? prevRef.get() : null;
                    if (prev != null && prev.isAlive()) {
                        try { prev.removeOnScrollChangedListener(scrollL); } catch (Throwable ignored) { }
                    }
                    try {
                        android.view.ViewTreeObserver cur = v.getViewTreeObserver();
                        if (cur.isAlive()) cur.removeOnScrollChangedListener(scrollL);
                    } catch (Throwable ignored) { }
                }
            });
        } catch (Throwable ignored) { }
    }

    private static void tintVisibleRecyclerChildren(ViewGroup rv, boolean dark) {
        int count = rv.getChildCount();
        for (int i = 0; i < count; i++) {
            tintGlassCards(rv.getChildAt(i), dark, 0);
        }
    }

    private static void teardownSurfaceGlass(View surface) {
        if (surface == null) return;
        ACTIVE_POPUP_SURFACES.remove(surface);
        XiaomiHyperMaterial.clearPopupMaterial(surface);
        Drawable bg = surface.getBackground();
        if (bg instanceof PopupGlassLayer layer) {
            layer.release();
        }
    }

    private static void refreshPopupSurface(View surface) {
        if (surface == null || !surface.isAttachedToWindow()) return;
        if (!isGlassModeOn()) {
            teardownSurfaceGlass(surface);
            return;
        }
        Object raw = surface.getTag(TAG_POPUP_STATE);
        if (!(raw instanceof PopupSurfaceState st)) return;
        Object popup = st.popupRef.get();
        float topCorner = st.topCorner;
        float bottomCorner = st.bottomCorner;
        boolean allowShared = st.allowSharedOemBackdrop;
        if (st.isClipboard && popup != null) {
            boolean floating = isFloatingClipboardPopup(popup);
            float density = surface.getResources().getDisplayMetrics().density;
            topCorner = XiaomiHyperMaterial.TOP_CORNER_DP * density;
            bottomCorner = floating ? topCorner : 0.0f;
            allowShared = !floating;
        }
        if (st.isClipboard) {
            clearPopupWrappersAndInner(popup, surface);
        }
        boolean nowDark = resolveEffectiveDark(surface, true);
        applySurfaceGlass(surface, nowDark, topCorner, bottomCorner, allowShared, st.phraseClRef.get());
        if (st.isClipboard) {
            tintGlassCards(surface, nowDark, 0);
        }
    }

    private static void applySurfaceGlass(
            View surface,
            boolean dark,
            float topCornerPx,
            float bottomCornerPx,
            boolean allowSharedOemBackdrop,
            ClassLoader phraseCl) {
        int opacityPct = readOpacityPercent();
        int radiusPx = blurRadiusPx(surface.getContext());
        boolean blurActive = sSystemBlurEnabled && radiusPx > 0 && !sBlurApiMissing;
        int tintColor = XiaomiHyperMaterial.computeBackdropTintColor(dark, opacityPct, blurActive);
        int strokeColor = XiaomiHyperMaterial.computeRimColor(dark, opacityPct, blurActive);
        float density = surface.getResources().getDisplayMetrics().density;
        int strokeW = bottomCornerPx > 0.0f ? Math.max(1, Math.round(density)) : 0;
        float[] radii = {
                topCornerPx, topCornerPx, topCornerPx, topCornerPx,
                bottomCornerPx, bottomCornerPx, bottomCornerPx, bottomCornerPx
        };

        ensureClipOutline(surface, topCornerPx, bottomCornerPx);

        // Prefer XiaomiHyperMaterial so popups match the keyboard & bottom bar identically.
        // Docked popups over an active docked IME backdrop become transparent (0 double blur/tint).
        Drawable prevBg = surface.getBackground();
        if (XiaomiHyperMaterial.applyPopupMaterial(surface, dark, topCornerPx, bottomCornerPx)) {
            if (prevBg instanceof PopupGlassLayer old && surface.getBackground() != prevBg) {
                old.release();
            }
            return;
        }

        // Legacy OEM panel sharing if glass.dex fallback is active.
        if (allowSharedOemBackdrop && sSystemBlurEnabled && oemPanelCoversView(surface, phraseCl)) {
            releaseExistingPopupBlur(surface);
            GradientDrawable tintOnly = buildTintDrawable(tintColor, radii, 0, 0);
            surface.setBackground(tintOnly);
            return;
        }

        Object root = getViewRootImpl(surface);
        if (root != null && blurActive) {
            Drawable currentBg = surface.getBackground();
            if (currentBg instanceof PopupGlassLayer existing && existing.sameRoot(root)) {
                existing.update(tintColor, radiusPx, topCornerPx, bottomCornerPx,
                        strokeW, strokeColor, true);
                surface.invalidate();
                return;
            }
            Drawable blur = createBackgroundBlurDrawable(
                    root, radiusPx, topCornerPx, bottomCornerPx, true);
            if (blur != null) {
                releaseExistingPopupBlur(surface);
                GradientDrawable tintOverlay = buildTintDrawable(
                        tintColor, radii, strokeW, strokeW > 0 ? strokeColor : 0);
                PopupGlassLayer layer = new PopupGlassLayer(blur, tintOverlay, root, radiusPx);
                surface.setBackground(layer);
                surface.postOnAnimation(() -> {
                    if (surface.isAttachedToWindow()) surface.invalidate();
                });
                return;
            }
        }

        // Fallback before ViewRootImpl attaches or when blur is off: preserve user opacityPercent.
        releaseExistingPopupBlur(surface);
        int fallbackColor = XiaomiHyperMaterial.computeBackdropTintColor(dark, opacityPct, false);
        surface.setBackground(buildTintDrawable(fallbackColor, radii, strokeW, strokeW > 0 ? strokeColor : 0));
    }

    private static void releaseExistingPopupBlur(View surface) {
        if (surface == null) return;
        if (surface.getBackground() instanceof PopupGlassLayer old) {
            old.release();
        }
        XiaomiHyperMaterial.releaseSurfaceLayer(surface);
    }

    private static void ensureClipOutline(View view, float topCornerPx, float bottomCornerPx) {
        if (topCornerPx <= 0.0f && bottomCornerPx <= 0.0f) return;
        float[] radii = {topCornerPx, bottomCornerPx};
        Object prev = view.getTag(TAG_OUTLINE_SET);
        if (prev instanceof float[] cur && Math.abs(cur[0] - topCornerPx) < 0.5f
                && Math.abs(cur[1] - bottomCornerPx) < 0.5f) {
            return;
        }
        view.setTag(TAG_OUTLINE_SET, radii);
        view.setClipToOutline(true);
        view.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View v, Outline outline) {
                int w = v.getWidth();
                int h = v.getHeight();
                if (w <= 0 || h <= 0) return;
                if (bottomCornerPx <= 0.0f) {
                    int pad = Math.round(topCornerPx);
                    outline.setRoundRect(0, 0, w, h + pad, topCornerPx);
                } else {
                    outline.setRoundRect(0, 0, w, h, topCornerPx);
                }
            }
        });
        view.invalidateOutline();
    }

    private static GradientDrawable buildTintDrawable(
            int fillColor, float[] radii, int strokeWidth, int strokeColor) {
        GradientDrawable gd = new GradientDrawable();
        gd.setShape(GradientDrawable.RECTANGLE);
        gd.setCornerRadii(radii);
        gd.setColor(fillColor);
        if (strokeWidth > 0 && strokeColor != 0) {
            gd.setStroke(strokeWidth, strokeColor);
        }
        return gd;
    }

    private static void clearPopupWrappersAndInner(Object popup, View surface) {
        if (popup instanceof PopupWindow pw) {
            Drawable pwBg = pw.getBackground();
            if (!(pwBg instanceof ColorDrawable cd && cd.getColor() == Color.TRANSPARENT)) {
                pw.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            }
            if (pw.getElevation() != 0.0f) {
                pw.setElevation(0.0f);
            }
            View content = pw.getContentView();
            if (content != null && content != surface) {
                clearViewVisualDecor(content);
            }
        }
        if (surface != null) {
            // Clear any intermediate wrapper between surface and PopupDecorView (incl. post-attach).
            android.view.ViewParent p = surface.getParent();
            for (int depth = 0; p instanceof View pv && depth < 6; depth++) {
                clearViewVisualDecor(pv);
                p = pv.getParent();
            }
            clearClipboardInnerBackgrounds(popup, surface);
            if (surface.getBackgroundTintList() != null) {
                surface.setBackgroundTintList(null);
            }
            if (surface.getElevation() != 0.0f) {
                surface.setElevation(0.0f);
            }
        }
    }

    private static void clearViewVisualDecor(View v) {
        if (v == null) return;
        if (v.getBackground() != null) {
            v.setBackground(null);
        }
        if (v.getBackgroundTintList() != null) {
            v.setBackgroundTintList(null);
        }
        if (v.getElevation() != 0.0f) {
            v.setElevation(0.0f);
        }
    }

    private static void clearClipboardInnerBackgrounds(Object popup, View surface) {
        try {
            Object topNav = XiaomiEngineConfig.getObjectField(popup, "mTopNavigator");
            if (topNav != null) {
                XiaomiEngineConfig.callMethod(topNav, "setNavigatorBackgroundColor", Color.TRANSPARENT);
                if (topNav instanceof View navView && navView.getBackground() != null) {
                    navView.setBackground(null);
                }
            }
            Object rvObj = XiaomiEngineConfig.getObjectField(popup, "mRecyclerView");
            if (rvObj instanceof View rv && rv.getBackground() != null) {
                rv.setBackground(null);
            }
            Object springObj = XiaomiEngineConfig.getObjectField(popup, "mSpringBackLayout");
            if (springObj instanceof View sv && sv.getBackground() != null) {
                sv.setBackground(null);
            }
            clearContainerBackgroundByName(surface, 0);
        } catch (Throwable ignored) { }
    }

    private static void clearContainerBackgroundByName(View view, int depth) {
        if (view == null || depth > 5) return;
        String name = entryName(view);
        if (name != null && (name.equals("list_view_layout")
                || name.equals("clipboard_top_navigator")
                || name.equals("clipboard_loading")
                || name.equals("rv_scroll_view"))) {
            if (view.getBackground() != null) {
                view.setBackground(null);
            }
            if (view.getBackgroundTintList() != null) {
                view.setBackgroundTintList(null);
            }
        }
        if (view instanceof ViewGroup vg) {
            for (int i = 0; i < vg.getChildCount(); i++) {
                clearContainerBackgroundByName(vg.getChildAt(i), depth + 1);
            }
        }
    }

    private static boolean isFloatingClipboardPopup(Object popup) {
        int clipType = XiaomiEngineConfig.getIntField(popup, "isClipBoardType", -1);
        return clipType == 3 || XiaomiEngineConfig.getBooleanField(popup, "isHiddenFloatImeService", false);
    }

    private static boolean oemPanelCoversView(View target, ClassLoader phraseCl) {
        if (target == null || phraseCl == null || !target.isShown() || target.getHeight() <= 0
                || sMaterialTypeMissing) {
            return false;
        }
        try {
            ensureHiddenApi();
            Class<?> mgrCls = XiaomiEngineConfig.findClass(
                    "com.miui.inputmethod.InputMethodBottomManager", phraseCl);
            Object bottomObj = mgrCls != null ? XiaomiEngineConfig.getStaticField(mgrCls, "sBottomView") : null;
            if (!(bottomObj instanceof View bottomView) || !bottomView.isAttachedToWindow()) return false;
            View root = bottomView.getRootView();
            if (root == null) return false;
            View content = root.findViewById(android.R.id.content);
            if (!(content instanceof ViewGroup cg) || cg.getChildCount() == 0) return false;
            View first = cg.getChildAt(0);
            if (first.getClass() != View.class || !first.isShown() || first.getHeight() <= 0) return false;

            Field mt = sMaterialTypeField;
            if (mt == null) {
                mt = View.class.getDeclaredField("mMaterialType");
                mt.setAccessible(true);
                sMaterialTypeField = mt;
            }
            if (((Integer) mt.get(first)) != 1) return false;

            int[] panelLoc = new int[2];
            int[] targetLoc = new int[2];
            first.getLocationOnScreen(panelLoc);
            target.getLocationOnScreen(targetLoc);

            int panelTop = panelLoc[1];
            int panelBottom = panelTop + first.getHeight();
            int targetTop = targetLoc[1];
            int targetBottom = targetTop + target.getHeight();
            return panelTop <= targetTop + 6 && panelBottom >= targetBottom - 6;
        } catch (NoSuchFieldException missing) {
            sMaterialTypeMissing = true;
            return false;
        } catch (Throwable ignored) {
            return false;
        }
    }

    // ---- Translucent Glass Clipboard Item Cards ----

    private static void tintGlassCards(View view, boolean dark, int depth) {
        if (view == null || depth > 12) return;
        String name = entryName(view);
        if (view.getBackground() != null && name != null && name.endsWith("item_layout")) {
            applyGlassCardDrawable(view, dark);
        }
        if (view instanceof ViewGroup vg) {
            for (int i = 0; i < vg.getChildCount(); i++) {
                tintGlassCards(vg.getChildAt(i), dark, depth + 1);
            }
        }
    }

    private static void applyGlassCardDrawable(View view, boolean dark) {
        int cardFill = dark ? 0x22FFFFFF : 0xB8FFFFFF;
        int borderColor = dark ? 0x22FFFFFF : 0x1A000000;
        int rippleColor = dark ? 0x34FFFFFF : 0x1F000000;

        Object tag = view.getTag(TAG_CARD_GLASS);
        Drawable current = view.getBackground();
        if (tag instanceof Object[] cached && cached[0] == current) {
            if ((int) cached[2] != cardFill) {
                GradientDrawable gd = (GradientDrawable) cached[1];
                gd.setColor(cardFill);
                int strokeW = Math.max(1, Math.round(view.getResources().getDisplayMetrics().density));
                gd.setStroke(strokeW, borderColor);
                if (current instanceof RippleDrawable rd) {
                    rd.setColor(ColorStateList.valueOf(rippleColor));
                }
                cached[2] = cardFill;
            }
            return;
        }

        float radius = extractCornerRadius(current, view);
        int strokeW = Math.max(1, Math.round(view.getResources().getDisplayMetrics().density));
        GradientDrawable fill = new GradientDrawable();
        fill.setCornerRadius(radius);
        fill.setColor(cardFill);
        fill.setStroke(strokeW, borderColor);

        GradientDrawable mask = new GradientDrawable();
        mask.setCornerRadius(radius);
        mask.setColor(Color.WHITE);

        RippleDrawable ripple = new RippleDrawable(ColorStateList.valueOf(rippleColor), fill, mask);
        view.setBackgroundTintList(null);
        view.setBackground(ripple);
        view.setTag(TAG_CARD_GLASS, new Object[]{ripple, fill, cardFill});
    }

    private static float extractCornerRadius(Drawable d, View view) {
        if (d != null) {
            try {
                Drawable cur = d.getCurrent();
                if (cur instanceof GradientDrawable gd) {
                    float r = gd.getCornerRadius();
                    if (r > 0.0f) return r;
                    float[] radii = gd.getCornerRadii();
                    if (radii != null && radii.length > 0 && radii[0] > 0.0f) return radii[0];
                }
            } catch (Throwable ignored) { }
        }
        return view.getResources().getDisplayMetrics().density * 16.0f;
    }

    // ---- Hidden API Cross-Window Blur Helpers (Cached) ----

    private static void ensureHiddenApi() {
        XiaomiEngineConfig.ensureHiddenApi();
    }

    static void refreshActivePopups() {
        synchronized (ACTIVE_POPUP_SURFACES) {
            if (ACTIVE_POPUP_SURFACES.isEmpty()) return;
        }
        MAIN.post(XiaomiGlassHelper::refreshActivePopupsNow);
    }

    private static void refreshActivePopupsNow() {
        ArrayList<View> copy;
        synchronized (ACTIVE_POPUP_SURFACES) {
            if (ACTIVE_POPUP_SURFACES.isEmpty()) return;
            copy = new ArrayList<>(ACTIVE_POPUP_SURFACES);
        }
        for (View v : copy) {
            if (v != null && v.isAttachedToWindow()) {
                refreshPopupSurface(v);
            }
        }
    }

    private static void watchSystemBlur(Context ctx) {
        if (!sPrefsListenerRegistered) {
            synchronized (XiaomiGlassHelper.class) {
                if (!sPrefsListenerRegistered) {
                    try {
                        GlassPrefs.get().registerOnSharedPreferenceChangeListener(PREFS_LISTENER);
                        sPrefsListenerRegistered = true;
                    } catch (Throwable ignored) { }
                }
            }
        }
        if (sBlurListenerRegistered || ctx == null || Build.VERSION.SDK_INT < 31) return;
        synchronized (XiaomiGlassHelper.class) {
            if (sBlurListenerRegistered) return;
            try {
                WindowManager wm = ctx.getSystemService(WindowManager.class);
                if (wm != null) {
                    sSystemBlurEnabled = wm.isCrossWindowBlurEnabled();
                    wm.addCrossWindowBlurEnabledListener(enabled -> {
                        if (sSystemBlurEnabled != enabled) {
                            sSystemBlurEnabled = enabled;
                            refreshActivePopups();
                        }
                    });
                    sBlurListenerRegistered = true;
                }
            } catch (Throwable ignored) { }
        }
    }

    private static Object getViewRootImpl(View view) {
        if (view == null || !view.isAttachedToWindow()) return null;
        ensureHiddenApi();
        try {
            Method m = sGetViewRootImpl;
            if (m == null) {
                m = View.class.getDeclaredMethod("getViewRootImpl");
                m.setAccessible(true);
                sGetViewRootImpl = m;
            }
            return m.invoke(view);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Drawable createBackgroundBlurDrawable(
            Object viewRootImpl, int radiusPx, float topCornerPx, float bottomCornerPx, boolean visible) {
        ensureHiddenApi();
        try {
            Method create = sCreateBlurDrawable;
            if (create == null || create.getDeclaringClass() != viewRootImpl.getClass()) {
                create = viewRootImpl.getClass().getDeclaredMethod("createBackgroundBlurDrawable");
                create.setAccessible(true);
                sCreateBlurDrawable = create;
            }
            Drawable blur = (Drawable) create.invoke(viewRootImpl);
            if (blur == null) return null;
            updateBlurDrawable(blur, radiusPx, topCornerPx, bottomCornerPx, visible);
            return blur;
        } catch (NoSuchMethodException missing) {
            sBlurApiMissing = true;
            return null;
        } catch (Throwable t) {
            Log.w(XiaomiEngineConfig.TAG, "createBackgroundBlurDrawable failed: " + t);
            return null;
        }
    }

    private static void ensureBlurMethods(Drawable blur) {
        if (sBlurMethodsResolved || blur == null) return;
        sBlurMethodsResolved = true;
        Class<?> cls = blur.getClass();
        try {
            Method m = cls.getDeclaredMethod("setBlurRadius", int.class);
            m.setAccessible(true);
            sBlurSetRadius = m;
        } catch (Throwable ignored) { }
        try {
            Method m = cls.getDeclaredMethod(
                    "setCornerRadius", float.class, float.class, float.class, float.class);
            m.setAccessible(true);
            sBlurSetCorners4 = m;
        } catch (Throwable ignored) {
            try {
                Method m = cls.getDeclaredMethod("setCornerRadius", float.class);
                m.setAccessible(true);
                sBlurSetCorner1 = m;
            } catch (Throwable ignored2) { }
        }
        try {
            Method m = cls.getDeclaredMethod("setVisible", boolean.class, boolean.class);
            m.setAccessible(true);
            sBlurSetVisible = m;
        } catch (Throwable ignored) { }
    }

    private static void updateBlurDrawable(
            Drawable blur, int radiusPx, float topCornerPx, float bottomCornerPx, boolean visible) {
        if (blur == null) return;
        ensureBlurMethods(blur);
        if (sBlurSetRadius != null) {
            try { sBlurSetRadius.invoke(blur, radiusPx); } catch (Throwable ignored) { }
        }
        if (sBlurSetCorners4 != null) {
            try { sBlurSetCorners4.invoke(blur, topCornerPx, topCornerPx, bottomCornerPx, bottomCornerPx); }
            catch (Throwable ignored) { }
        } else if (sBlurSetCorner1 != null) {
            try { sBlurSetCorner1.invoke(blur, topCornerPx); } catch (Throwable ignored) { }
        }
        if (sBlurSetVisible != null) {
            try { sBlurSetVisible.invoke(blur, visible, false); } catch (Throwable ignored) { }
        }
    }

    private static String entryName(View view) {
        int id = view.getId();
        if (id == View.NO_ID || id == 0) return null;
        Resources res = view.getResources();
        if (res == null) return null;
        ConcurrentHashMap<Integer, String> map;
        synchronized (ID_NAMES) {
            map = ID_NAMES.get(res);
            if (map == null) {
                map = new ConcurrentHashMap<>();
                ID_NAMES.put(res, map);
            }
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

    private static final class PopupSurfaceState {
        final WeakReference<Object> popupRef;
        final WeakReference<ClassLoader> phraseClRef;
        final float topCorner;
        final float bottomCorner;
        final boolean allowSharedOemBackdrop;
        final boolean isClipboard;

        PopupSurfaceState(
                Object popup,
                ClassLoader phraseCl,
                float topCorner,
                float bottomCorner,
                boolean allowSharedOemBackdrop,
                boolean isClipboard) {
            this.popupRef = new WeakReference<>(popup);
            this.phraseClRef = new WeakReference<>(phraseCl);
            this.topCorner = topCorner;
            this.bottomCorner = bottomCorner;
            this.allowSharedOemBackdrop = allowSharedOemBackdrop;
            this.isClipboard = isClipboard;
        }
    }

    private static final class PopupGlassLayer extends LayerDrawable {
        final Drawable blur;
        final GradientDrawable tint;
        private final WeakReference<Object> rootRef;
        int radiusPx;
        private boolean blurDrawBroken;

        PopupGlassLayer(Drawable blur, GradientDrawable tint, Object root, int radiusPx) {
            super(new Drawable[]{blur, tint});
            this.blur = blur;
            this.tint = tint;
            this.rootRef = new WeakReference<>(root);
            this.radiusPx = radiusPx;
        }

        boolean sameRoot(Object root) {
            Object held = rootRef.get();
            return held != null && held == root;
        }

        void update(
                int tintColor,
                int nextRadius,
                float topR,
                float bottomR,
                int strokeW,
                int strokeColor,
                boolean visible) {
            tint.setColor(tintColor);
            tint.setCornerRadii(new float[]{
                    topR, topR, topR, topR, bottomR, bottomR, bottomR, bottomR
            });
            if (bottomR > 0.0f && strokeW > 0 && strokeColor != 0) {
                tint.setStroke(strokeW, strokeColor);
            } else {
                tint.setStroke(0, 0);
            }
            if (nextRadius != radiusPx) {
                radiusPx = nextRadius;
            }
            updateBlurDrawable(blur, nextRadius, topR, bottomR, visible);
        }

        void release() {
            updateBlurDrawable(blur, 0, 0.0f, 0.0f, false);
        }

        @Override
        public void draw(Canvas canvas) {
            if (!blurDrawBroken && blur != null && canvas.isHardwareAccelerated()) {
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
}
