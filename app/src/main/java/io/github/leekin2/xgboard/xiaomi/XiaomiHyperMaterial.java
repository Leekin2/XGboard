package io.github.leekin2.xgboard.xiaomi;

import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Point;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.DrawableWrapper;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.inputmethodservice.InputMethodService;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import io.github.leekin2.xgboard.GlassPrefs;
import io.github.leekin2.xgboard.Prefs;
import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;
import org.lsposed.hiddenapibypass.HiddenApiBypass;

/**
 * Single authoritative frosted-glass backdrop controller for Gboard and the HyperOS bottom bar.
 *
 * <p>Handles all keyboard layouts natively (docked with bar glass, docked with solid bar,
 * landscape / wrapped IME windows, floating, one-handed, and docked clipboard popups) using one
 * continuous {@link HyperMaterialBackdrop} view at index 0 of {@code decorView}. Prefers HyperOS's
 * native pass-through blur when whitelisted and falls back seamlessly to SurfaceFlinger's
 * cross-window {@code BackgroundBlurDrawable} with an airy, luminous two-stage frost veil and 22dp
 * top rim.
 */
public final class XiaomiHyperMaterial {
    public static final float TOP_CORNER_DP = 22.0f;

    private static final String KEYBOARD_ROOT_TAG = ".keyboard-base-area.keyboard-outline";
    private static final String FLOATING_KEYBOARD_ROOT_TAG = ".keyboard-base-area";
    private static final String INPUT_VIEW_CLASS =
            "com.google.android.libraries.inputmethod.inputview.InputView";
    private static final int WIN_TYPE_LIVE = 1;

    // Luminous, airy HyperOS pass-blur blend colors & modes (lighter than legacy dark charcoal).
    private static final int[] DARK_COLORS = {0x386E7B90, 0x52141820, 0x18B8CCEE};
    private static final int[] DARK_MODES = {15, 3, 3};
    private static final int[] LIGHT_COLORS = {0x3CFFFFFF, 0x48F6F9FD, 0x22C4CEDC};
    private static final int[] LIGHT_MODES = {121, 3, 3};

    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private static final WeakHashMap<Window, Session> SESSIONS = new WeakHashMap<>();
    private static final WeakHashMap<Drawable, Integer> SAVED_SURFACE_ALPHAS = new WeakHashMap<>();
    private static final WeakHashMap<Drawable, Integer> SAVED_SURFACE_COLORS = new WeakHashMap<>();
    private static final WeakHashMap<View, Drawable> SAVED_WRAPPER_BGS = new WeakHashMap<>();
    private static final WeakHashMap<View, Boolean> SAVED_WILL_NOT_DRAW = new WeakHashMap<>();
    private static final Set<View> POPUP_HYPER_VIEWS =
            Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));

    private static final int TAG_DOCKED_ATTACH = 0x7A5A4101;
    private static final int TAG_DOCKED_LAYOUT = 0x7A5A4102;

    private static volatile WeakReference<View> sDockedPopupRef;
    private static volatile Runnable sOnActivatedCallback;
    private static volatile Boolean sLastDetectedDark;
    private static volatile boolean sLoggedBottomStrip;
    private static volatile boolean sLoggedPassStatus;

    private static volatile boolean sHiddenApiReady;
    private static volatile Boolean sPropSupported;
    private static volatile int sOsVersion = -1;
    private static volatile boolean sApiBroken;
    private static volatile boolean sCrossBlurApiMissing;
    private static volatile boolean sCrossWindowBlurEnabled = true;
    private static volatile boolean sBlurListenerRegistered;
    private static volatile boolean sPrefsListenerRegistered;

    private static Method sSetPassWindowBlurEnabled;
    private static Method sGetPassWindowBlurEnabled;
    private static Method sIsPassWindowBlurWhitelisted;
    private static Method sSetMiBlurWinType;
    private static Method sSetMixEffectEnabled;
    private static Method sSetMiBackgroundBlurMode;
    private static Method sSetMiBackgroundBlurRadius;
    private static Method sSetMiBackgroundBlurType;
    private static Method sSetMiViewBlurMode;
    private static Method sSetMiBackgroundBlendColors;
    private static Method sClearMiBackgroundBlendColor;
    private static Method sGetViewRootImpl;
    private static volatile Method sCreateBlurDrawable;
    private static volatile Method sBlurSetRadius;
    private static volatile Method sBlurSetCorners4;
    private static volatile Method sBlurSetCorner1;
    private static volatile boolean sBlurMethodsResolved;

    private static final SharedPreferences.OnSharedPreferenceChangeListener PREFS_LISTENER =
            (sp, key) -> {
                if (Prefs.GLASS.equals(key) || Prefs.BAR_GLASS.equals(key)
                        || Prefs.GLASS_OPACITY.equals(key) || Prefs.GLASS_BLUR.equals(key)
                        || Prefs.GLASS_THEME.equals(key)) {
                    MAIN.post(XiaomiHyperMaterial::refreshAllSessions);
                }
            };

    private XiaomiHyperMaterial() { }

    // ---- Shared Blur & Luminous Frost Formulas ----

    /**
     * Unified blur radius formula shared across keyboard backdrop, bottom bar fallback, and popups.
     * {@code blurStrength <= 0} disables blur completely ({@code 0}); {@code 20} maps to ~76px on
     * 3.75x displays and scales smoothly across {@code [1..100]}.
     */
    public static int computeBlurRadiusPx(Context ctx, int blurStrength) {
        if (blurStrength <= 0) return 0;
        int clamped = Math.max(1, Math.min(100, blurStrength));
        float density = 3.0f;
        if (ctx != null) {
            try {
                density = ctx.getResources().getDisplayMetrics().density;
            } catch (Throwable ignored) { }
        }
        return Math.max(4, Math.min(200, Math.round(clamped * 1.02f * density)));
    }

    /**
     * Computes the base glass tint color for {@code opacityPercent} in {@code [0..100]} (higher is
     * more transparent). Default 40 gives ~36% alpha smoky cool dark frost ({@code #141820}) or
     * ~46% alpha bright airy light frost ({@code #F6F9FD}). Returns solid theme color when system
     * blur is unavailable so text behind the keyboard never bleeds through unblurred.
     */
    public static int computeBackdropTintColor(boolean dark, int opacityPercent, boolean blurEnabled) {
        if (!blurEnabled) {
            return dark ? XiaomiEngineConfig.THEME_DARK_COLOR : XiaomiEngineConfig.THEME_LIGHT_COLOR;
        }
        int clamped = Math.max(0, Math.min(100, opacityPercent));
        int alpha;
        if (dark) {
            if (clamped <= 40) {
                alpha = Math.round(224.0f - (clamped / 40.0f) * 132.0f);
            } else {
                alpha = Math.round(92.0f * (100 - clamped) / 60.0f);
            }
            return (clampByte(alpha) << 24) | 0x00141820;
        } else {
            if (clamped <= 40) {
                alpha = Math.round(236.0f - (clamped / 40.0f) * 119.0f);
            } else {
                alpha = Math.round(117.0f * (100 - clamped) / 60.0f);
            }
            return (clampByte(alpha) << 24) | 0x00F6F9FD;
        }
    }

    /** Top color of the luminous frost vertical gradient spanning keyboard + bottom bar. */
    public static int computeFrostTopColor(boolean dark, int opacityPercent, boolean blurEnabled) {
        if (!blurEnabled) return 0;
        float scale = frostGradientScale(opacityPercent);
        if (scale <= 0.0f) return 0;
        int baseAlpha = dark ? 0x22 : 0x3C;
        return (clampByte(Math.round(baseAlpha * scale)) << 24) | 0x00FFFFFF;
    }

    /** Body/bottom color of the luminous frost vertical gradient spanning keyboard + bottom bar. */
    public static int computeFrostBottomColor(boolean dark, int opacityPercent, boolean blurEnabled) {
        if (!blurEnabled) return 0;
        float scale = frostGradientScale(opacityPercent);
        if (scale <= 0.0f) return 0;
        int baseAlpha = dark ? 0x0C : 0x16;
        return (clampByte(Math.round(baseAlpha * scale)) << 24) | 0x00FFFFFF;
    }

    /** Luminous 1dp specular rim color along the rounded glass edge. */
    public static int computeRimColor(boolean dark, int opacityPercent, boolean blurEnabled) {
        if (!blurEnabled) {
            return dark ? 0x20FFFFFF : 0x20000000;
        }
        int clamped = Math.max(0, Math.min(100, opacityPercent));
        float scale = clamped <= 90 ? 1.0f : (100 - clamped) / 10.0f;
        int baseAlpha = dark ? 0x44 : 0x9E;
        return (clampByte(Math.round(baseAlpha * scale)) << 24) | 0x00FFFFFF;
    }

    private static float frostGradientScale(int opacityPercent) {
        int clamped = Math.max(0, Math.min(100, opacityPercent));
        if (clamped <= 85) return 1.0f;
        return (100 - clamped) / 15.0f;
    }

    private static int clampByte(int v) {
        return Math.max(0, Math.min(255, v));
    }

    // ---- Public Capabilities & Lifecycle ----

    public static void setOnActivatedCallback(Runnable callback) {
        sOnActivatedCallback = callback;
    }

    /** True when the device supports either HyperOS native blur or Android 12+ SurfaceFlinger blur. */
    public static boolean isSupported(Context context) {
        if (Build.VERSION.SDK_INT < 31) return false;
        boolean nativeOk = !sApiBroken && isBlurPropSupported() && osVersionCode() >= 2 && ensureMethods();
        return nativeOk || !sCrossBlurApiMissing;
    }

    /** True when system-level cross-window blur is currently permitted (not disabled by battery saver). */
    public static boolean isSystemBlurEnabledNow() {
        return sCrossWindowBlurEnabled;
    }

    /** True when the IME window owning {@code view} has an active HyperMaterial backdrop. */
    public static boolean isActive(View view) {
        if (view == null) return false;
        View root = view.getRootView();
        synchronized (SESSIONS) {
            for (Session s : SESSIONS.values()) {
                if (s != null && s.active && s.decor() == root && s.backdrop != null) {
                    return true;
                }
            }
        }
        return false;
    }

    /** True when the active backdrop for {@code view}'s window covers the HyperOS bottom bar area. */
    public static boolean isCoveringBar(View view) {
        if (view == null) return false;
        View root = view.getRootView();
        synchronized (SESSIONS) {
            for (Session s : SESSIONS.values()) {
                if (s != null && s.active && s.coversBottomBar && s.decor() == root
                        && s.backdrop != null) {
                    return true;
                }
            }
        }
        return false;
    }

    /** True when {@code window} currently has an active HyperMaterial backdrop. */
    public static boolean isActiveFor(Window window) {
        if (window == null) return false;
        synchronized (SESSIONS) {
            Session s = SESSIONS.get(window);
            return s != null && s.active && s.backdrop != null;
        }
    }

    /** True when any IME window currently displays a HyperMaterial backdrop. */
    public static boolean isAnyActive() {
        synchronized (SESSIONS) {
            for (Session s : SESSIONS.values()) {
                if (s != null && s.active && s.backdrop != null) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Returns the authoritative active keyboard theme polarity detected from Gboard's rendered
     * theme surface color ({@code true} = dark, {@code false} = light), or {@code null} if unknown.
     */
    public static Boolean getDetectedDarkMode(View anyView) {
        if (anyView != null) {
            View root = anyView.getRootView();
            synchronized (SESSIONS) {
                for (Session s : SESSIONS.values()) {
                    if (s != null && s.decor() == root && s.detectedDark != null) {
                        return s.detectedDark;
                    }
                }
            }
        }
        return sLastDetectedDark;
    }

    public static Boolean getDetectedDarkMode() {
        return sLastDetectedDark;
    }

    /** Backward-compatible 3-arg overload. */
    public static boolean onConfigureWindow(
            InputMethodService ime, Window window, Runnable fallbackToLegacy) {
        boolean excluded = ime != null && ime.isFullscreenMode();
        return onConfigureWindow(ime, window, excluded, fallbackToLegacy);
    }

    /** Called after {@code InputMethodService.onConfigureWindow}. Returns true if HyperMaterial owns glass. */
    public static boolean onConfigureWindow(
            InputMethodService ime,
            Window window,
            boolean fullscreenOrCandidatesOnly,
            Runnable fallbackToLegacy) {
        if (ime == null || window == null) return false;
        if (fullscreenOrCandidatesOnly) {
            markExcluded(window, true);
            deactivate(window);
            return false;
        }
        markExcluded(window, false);
        return sync(ime, window, false, fallbackToLegacy);
    }

    /** Backward-compatible 2-arg overload. */
    public static boolean onWindowShown(InputMethodService ime, Runnable fallbackToLegacy) {
        if (ime == null) return false;
        Dialog dlg = ime.getWindow();
        Window window = dlg != null ? dlg.getWindow() : null;
        return onWindowShown(ime, window, fallbackToLegacy);
    }

    /** Called on {@code InputMethodService.onWindowShown}. Returns true if HyperMaterial owns glass. */
    public static boolean onWindowShown(
            InputMethodService ime, Window window, Runnable fallbackToLegacy) {
        if (ime == null || window == null) return false;
        if (ime.isFullscreenMode() || isExcluded(window)) {
            deactivate(window);
            return false;
        }
        return sync(ime, window, true, fallbackToLegacy);
    }

    /**
     * Called on {@code InputMethodService.onWindowHidden}. Accepts either {@link Window} or
     * {@link InputMethodService}; pauses the PreDraw watcher and hides the backdrop cleanly.
     */
    public static void onWindowHidden(Object imeOrWindow) {
        Window window = resolveWindow(imeOrWindow);
        if (window == null) return;
        Session s;
        synchronized (SESSIONS) {
            s = SESSIONS.get(window);
        }
        if (s == null) return;
        s.detachPreDraw();
        if (s.backdrop != null) {
            s.backdrop.setBlurVisible(false);
            if (s.backdrop.getVisibility() != View.GONE) {
                s.backdrop.setVisibility(View.GONE);
            }
        }
        s.active = false;
        s.coversBottomBar = false;
    }

    /** Triggers an immediate material/geometry sync from CompactBar or preference changes. */
    public static void requestUpdate(View anyView) {
        if (anyView == null) return;
        View root = anyView.getRootView();
        Session match = null;
        synchronized (SESSIONS) {
            for (Session s : SESSIONS.values()) {
                if (s != null && s.decor() == root) {
                    match = s;
                    break;
                }
            }
        }
        if (match == null || match.updating) return;
        InputMethodService ime = match.imeRef.get();
        Window win = match.windowRef.get();
        if (ime != null && win != null) {
            updateSession(match, false);
        }
    }

    private static Window resolveWindow(Object imeOrWindow) {
        if (imeOrWindow instanceof Window w) return w;
        if (imeOrWindow instanceof InputMethodService ime) {
            try {
                Dialog dlg = ime.getWindow();
                return dlg != null ? dlg.getWindow() : null;
            } catch (Throwable ignored) { }
        }
        return null;
    }

    private static final WeakHashMap<Window, Boolean> EXCLUDED_WINDOWS = new WeakHashMap<>();

    private static void markExcluded(Window window, boolean excluded) {
        synchronized (EXCLUDED_WINDOWS) {
            if (excluded) EXCLUDED_WINDOWS.put(window, Boolean.TRUE);
            else EXCLUDED_WINDOWS.remove(window);
        }
    }

    private static boolean isExcluded(Window window) {
        synchronized (EXCLUDED_WINDOWS) {
            return Boolean.TRUE.equals(EXCLUDED_WINDOWS.get(window));
        }
    }

    // ---- Core IME Window Sync ----

    private static boolean sync(
            InputMethodService ime, Window window, boolean onShow, Runnable fallback) {
        ensureSystemBlurWatcher(ime);
        ensurePrefsWatcher();

        SharedPreferences prefs = GlassPrefs.get();
        boolean glassOn = prefs == null || prefs.getBoolean(Prefs.GLASS, true);
        if (!glassOn || !isSupported(ime)) {
            deactivate(window);
            return false;
        }
        View decorView = window.getDecorView();
        if (!(decorView instanceof FrameLayout decor)) {
            deactivate(window);
            return false;
        }
        Session s;
        synchronized (SESSIONS) {
            s = SESSIONS.get(window);
            if (s == null || s.decor() != decor) {
                if (s != null) s.dispose();
                s = new Session(ime, window, decor);
                SESSIONS.put(window, s);
            }
            if (fallback != null) s.fallbackRef = new WeakReference<>(fallback);
        }
        ensureLayoutWatcher(s, decor);
        return updateSession(s, onShow);
    }

    private static boolean updateSession(Session s, boolean onShow) {
        if (s == null || s.updating) return s != null && !s.failed;
        s.updating = true;
        try {
            return updateSessionLocked(s, onShow);
        } finally {
            s.updating = false;
        }
    }

    private static boolean updateSessionLocked(Session s, boolean onShow) {
        InputMethodService ime = s.imeRef.get();
        Window window = s.windowRef.get();
        FrameLayout decor = s.decor();
        if (ime == null || window == null || decor == null) return false;

        if (ime.isFullscreenMode() || isExcluded(window)) {
            deactivate(window);
            return false;
        }

        SharedPreferences prefs = GlassPrefs.get();
        boolean glassOn = prefs == null || prefs.getBoolean(Prefs.GLASS, true);
        boolean barGlassOn = prefs == null || prefs.getBoolean(Prefs.BAR_GLASS, true);
        if (!glassOn || !isSupported(ime)) {
            deactivate(window);
            return false;
        }

        int decorW = decor.getWidth();
        int decorH = decor.getHeight();
        if (decorW <= 0 || decorH <= 0 || !decor.isAttachedToWindow()) {
            return !s.failed;
        }

        View kbRoot = resolveKeyboardRoot(decor, s);
        boolean kbVisible = kbRoot != null && kbRoot.isAttachedToWindow() && kbRoot.isShown()
                && kbRoot.getWidth() > 0 && kbRoot.getHeight() > 0;

        View dockedPopup = sDockedPopupRef != null ? sDockedPopupRef.get() : null;
        boolean popupVisible = barGlassOn && dockedPopup != null
                && dockedPopup.isAttachedToWindow() && dockedPopup.isShown()
                && dockedPopup.getHeight() > 0 && dockedPopup.getWidth() > 0;

        if (!kbVisible && !popupVisible) {
            if (s.backdrop != null) {
                s.backdrop.setBlurVisible(false);
                setVisibilitySafe(decor, s.backdrop, View.GONE);
            }
            s.active = false;
            s.coversBottomBar = false;
            // Claim HyperMaterial while IME is still measuring so legacy fallback does not stack.
            return !s.failed;
        }

        float density = decor.getResources().getDisplayMetrics().density;
        float cornerPx = TOP_CORNER_DP * density;
        decor.getLocationInWindow(s.decorLoc);

        int targetLeft;
        int targetTop;
        int targetW;
        int targetH;
        boolean docked;
        boolean coversBar;

        if (kbVisible) {
            kbRoot.getLocationInWindow(s.kbLoc);
            int kbLeft = s.kbLoc[0] - s.decorLoc[0];
            int kbTop = s.kbLoc[1] - s.decorLoc[1];
            int kbW = kbRoot.getWidth();
            int kbH = kbRoot.getHeight();
            int kbBottom = kbTop + kbH;

            // If kbRoot is a full-height wrapper whose visible content starts lower, tighten top.
            if (kbTop <= 8 && kbH >= decorH - 8) {
                int contentTop = findVisibleContentTopY(kbRoot, s.decorLoc[1], decorH);
                if (contentTop > 8 && contentTop < kbBottom - 8) {
                    kbTop = contentTop;
                    kbH = kbBottom - kbTop;
                }
            }

            boolean floatingOrOneHanded = (kbW < decorW - 16)
                    || (kbBottom < decorH - Math.round(96.0f * density));

            if (floatingOrOneHanded) {
                docked = false;
                coversBar = false;
                targetLeft = Math.max(0, kbLeft);
                targetTop = Math.max(0, kbTop);
                targetW = Math.max(0, Math.min(kbW, decorW - targetLeft));
                targetH = Math.max(0, Math.min(kbH, decorH - targetTop));
            } else {
                docked = true;
                int topY = Math.max(0, kbTop);
                if (popupVisible) {
                    int[] popScreen = new int[2];
                    int[] decScreen = new int[2];
                    dockedPopup.getLocationOnScreen(popScreen);
                    decor.getLocationOnScreen(decScreen);
                    int popTopY = popScreen[1] - decScreen[1];
                    if (popTopY >= 0 && popTopY < decorH - 8) {
                        topY = popTopY;
                    }
                }
                targetLeft = 0;
                targetTop = topY;
                targetW = decorW;
                if (barGlassOn) {
                    coversBar = true;
                    targetH = Math.max(0, decorH - targetTop);
                } else {
                    coversBar = false;
                    int bottomEdge = Math.max(targetTop, Math.min(decorH, kbBottom));
                    targetH = Math.max(0, bottomEdge - targetTop);
                }
            }
        } else {
            // kbRoot temporarily hidden while docked clipboard popup is open: preserve continuous glass.
            docked = true;
            coversBar = true;
            int[] popScreen = new int[2];
            int[] decScreen = new int[2];
            dockedPopup.getLocationOnScreen(popScreen);
            decor.getLocationOnScreen(decScreen);
            targetLeft = Math.max(0, popScreen[0] - decScreen[0]);
            targetTop = Math.max(0, popScreen[1] - decScreen[1]);
            targetW = Math.min(decorW - targetLeft, Math.max(dockedPopup.getWidth(), decorW));
            targetH = Math.max(0, decorH - targetTop);
        }

        if (targetW <= 0 || targetH <= 0) {
            if (s.backdrop != null) {
                s.backdrop.setBlurVisible(false);
                setVisibilitySafe(decor, s.backdrop, View.GONE);
            }
            s.active = false;
            s.coversBottomBar = false;
            return !s.failed;
        }

        // Detect REAL active keyboard theme BEFORE zeroing surfaces (fixes white-on-light mismatch).
        boolean dark = detectActiveDarkMode(kbRoot, s);
        int blurStrength = readBlurStrength(prefs);
        int opacityPct = readOpacityPercent(prefs);
        int radiusPx = computeBlurRadiusPx(decor.getContext(), blurStrength);
        boolean blurNow = sCrossWindowBlurEnabled && isXiaomiBlurSettingEnabled(ime) && radiusPx > 0;

        HyperMaterialBackdrop backdrop = s.backdrop;
        boolean newlyCreated = false;
        if (backdrop == null || backdrop.getParent() != decor) {
            if (decor.isInLayout()) {
                s.scheduleDeferredSync(decor);
                return !s.failed;
            }
            if (backdrop != null && backdrop.getParent() instanceof ViewGroup oldParent) {
                oldParent.removeView(backdrop);
            }
            backdrop = new HyperMaterialBackdrop(ime, cornerPx, docked);
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                    targetW, targetH, Gravity.TOP | Gravity.START);
            lp.leftMargin = targetLeft;
            lp.topMargin = targetTop;
            decor.addView(backdrop, 0, lp);
            backdrop.setElevation(0.0f);
            s.backdrop = backdrop;
            s.lastLeft = targetLeft;
            s.lastTop = targetTop;
            s.lastWidth = targetW;
            s.lastHeight = targetH;
            s.lastDocked = docked;
            newlyCreated = true;
        } else {
            if (decor.indexOfChild(backdrop) != 0) {
                s.scheduleReorderToBack(decor, backdrop);
            }
            if (Math.abs(s.lastLeft - targetLeft) >= 2
                    || Math.abs(s.lastTop - targetTop) >= 2
                    || Math.abs(s.lastWidth - targetW) >= 2
                    || Math.abs(s.lastHeight - targetH) >= 2) {
                s.lastLeft = targetLeft;
                s.lastTop = targetTop;
                s.lastWidth = targetW;
                s.lastHeight = targetH;
                s.applyBoundsSafe(decor, backdrop, targetLeft, targetTop, targetW, targetH);
            }
        }

        backdrop.updateShape(dark, cornerPx, docked, opacityPct, blurNow);
        boolean wasHidden = backdrop.getVisibility() != View.VISIBLE;
        if (wasHidden) {
            setVisibilitySafe(decor, backdrop, View.VISIBLE);
        }

        boolean needMaterial = newlyCreated || wasHidden || onShow || s.needsReattach
                || s.lastDark != dark || s.lastRadiusPx != radiusPx
                || s.lastOpacityPct != opacityPct || s.lastBlurEnabled != blurNow
                || s.lastDocked != docked;
        if (needMaterial) {
            boolean applied = applyBackdropMaterial(
                    backdrop, dark, radiusPx, opacityPct, cornerPx, docked, blurNow, s);
            if (!applied) {
                if (s.needsReattach && !s.failed) {
                    // Do NOT clear keyboard surfaces or mark active until material is applied.
                    s.scheduleDeferredSync(backdrop);
                    return !s.failed;
                }
                s.failed = true;
                Runnable fb = s.fallbackRef != null ? s.fallbackRef.get() : null;
                deactivate(window);
                if (fb != null) fb.run();
                return false;
            }
            s.lastDark = dark;
            s.lastRadiusPx = radiusPx;
            s.lastOpacityPct = opacityPct;
            s.lastBlurEnabled = blurNow;
            s.lastDocked = docked;
            if (!s.everApplied) {
                s.everApplied = true;
                Log.i(XiaomiEngineConfig.TAG,
                        "hyper material active: mode=" + (s.passBlurActive ? "mi-pass-blur" : "sf-cross-blur")
                                + ", dark=" + dark + ", rect=" + targetLeft + "," + targetTop
                                + " " + targetW + "x" + targetH + ", r=" + radiusPx
                                + ", opacity=" + opacityPct + ", barGlass=" + barGlassOn);
            }
        }

        // Remove forced Android navigation bar scrim & clear opaque keyboard container surfaces.
        try {
            if (!(window.getDecorView().getBackground() instanceof ColorDrawable cd && cd.getColor() == 0)) {
                window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            }
            if (coversBar) {
                if (window.getNavigationBarColor() != Color.TRANSPARENT) {
                    window.setNavigationBarColor(Color.TRANSPARENT);
                }
                if (window.isNavigationBarContrastEnforced()) {
                    window.setNavigationBarContrastEnforced(false);
                }
            }
        } catch (Throwable ignored) { }

        if (kbVisible) {
            clearContainerSurfaces(decor, kbRoot, backdrop, coversBar, s);
        }
        if (coversBar) {
            s.ensurePreDrawAttached(decor);
        } else {
            s.detachPreDraw();
            restoreInputViewNavDraw(s);
        }

        boolean becameActive = !s.active || s.coversBottomBar != coversBar;
        s.active = true;
        s.coversBottomBar = coversBar;
        if (becameActive || newlyCreated || wasHidden) {
            Runnable cb = sOnActivatedCallback;
            if (cb != null) {
                try { cb.run(); } catch (Throwable ignored) { }
            }
        }
        return true;
    }

    private static void setVisibilitySafe(FrameLayout decor, View view, int visibility) {
        if (view == null || view.getVisibility() == visibility) return;
        if (decor != null && (decor.isInLayout() || view.isInLayout())) {
            view.post(() -> {
                if (view.getVisibility() != visibility) {
                    view.setVisibility(visibility);
                }
            });
        } else {
            view.setVisibility(visibility);
        }
    }

    private static boolean applyBackdropMaterial(
            HyperMaterialBackdrop backdrop,
            boolean dark,
            int radiusPx,
            int opacityPct,
            float cornerPx,
            boolean docked,
            boolean blurEnabled,
            Session session) {
        // 1. Try HyperOS native pass-through blur when blur is enabled and whitelisted.
        if (blurEnabled && tryNativePassBlur(backdrop, dark, radiusPx, opacityPct, session)) {
            backdrop.setCrossBlurLayer(null);
            session.needsReattach = false;
            return true;
        }
        clearNativeMaterial(backdrop);
        session.passBlurActive = false;

        // 2. SurfaceFlinger cross-window GPU blur (BackgroundBlurDrawable) + airy luminous frost
        //    gradient + 22dp specular rim. When blur is disabled (slider=0 or battery saver),
        //    renders clean translucent or solid fallback without calling BackgroundBlurDrawable.
        Object root = getViewRootImpl(backdrop);
        if (root == null) {
            session.needsReattach = true;
            return false;
        }
        session.needsReattach = false;

        boolean systemBlurPermitted = sCrossWindowBlurEnabled
                && isXiaomiBlurSettingEnabled(backdrop.getContext());
        int tintColor = computeBackdropTintColor(dark, opacityPct, systemBlurPermitted);
        int frostTop = computeFrostTopColor(dark, opacityPct, blurEnabled);
        int frostBottom = computeFrostBottomColor(dark, opacityPct, blurEnabled);
        int rimColor = computeRimColor(dark, opacityPct, blurEnabled);
        float strokePx = Math.max(1.0f, backdrop.getResources().getDisplayMetrics().density);
        float bottomCorner = docked ? 0.0f : cornerPx;

        BackdropGlassLayer existing = backdrop.crossBlurLayer;
        FrameLayout decor = session.decor();
        boolean intendedVisible = decor == null || decor.isShown();
        if (existing != null && existing.sameRoot(root) && existing.docked == docked) {
            if (blurEnabled && existing.sfBlur == null && !sCrossBlurApiMissing) {
                Drawable sfBlur = createBackgroundBlurDrawable(
                        root, radiusPx, cornerPx, bottomCorner, intendedVisible);
                if (sfBlur != null) {
                    BackdropGlassLayer layer = new BackdropGlassLayer(
                            sfBlur, root, radiusPx, tintColor, frostTop, frostBottom,
                            rimColor, cornerPx, strokePx, docked, true);
                    backdrop.setCrossBlurLayer(layer);
                    backdrop.invalidate();
                    return true;
                }
            }
            existing.update(radiusPx, tintColor, frostTop, frostBottom, rimColor,
                    cornerPx, strokePx, blurEnabled && intendedVisible);
            backdrop.invalidate();
            return true;
        }

        Drawable sfBlur = null;
        if (blurEnabled) {
            sfBlur = createBackgroundBlurDrawable(
                    root, radiusPx, cornerPx, bottomCorner, intendedVisible);
            if (sfBlur == null && !sCrossBlurApiMissing) {
                return false;
            }
        }
        BackdropGlassLayer layer = new BackdropGlassLayer(
                sfBlur, root, radiusPx, tintColor, frostTop, frostBottom,
                rimColor, cornerPx, strokePx, docked, blurEnabled && sfBlur != null);
        backdrop.setCrossBlurLayer(layer);
        backdrop.invalidate();
        return true;
    }

    private static boolean tryNativePassBlur(
            View view,
            boolean dark,
            int radiusPx,
            int opacityPct,
            Session session) {
        if (radiusPx <= 0 || !isBlurPropSupported() || osVersionCode() < 2
                || !ensureMethods() || sSetPassWindowBlurEnabled == null) {
            return false;
        }
        try {
            // HyperOS 3/4 contract: setMiBlurWinType(1) MUST precede setPassWindowBlurEnabled(true).
            if (sSetMiBlurWinType != null) {
                callInt(sSetMiBlurWinType, view, WIN_TYPE_LIVE);
            }
            boolean passOk = false;
            try {
                Object res = sSetPassWindowBlurEnabled.invoke(view, Boolean.TRUE);
                if (Boolean.TRUE.equals(res)) {
                    passOk = true;
                } else if (res == null && sGetPassWindowBlurEnabled != null) {
                    // Some HyperOS builds declare setPassWindowBlurEnabled as void; verify via getter.
                    passOk = Boolean.TRUE.equals(sGetPassWindowBlurEnabled.invoke(view));
                }
            } catch (Throwable ignored) { }

            if (passOk && sGetPassWindowBlurEnabled != null) {
                try {
                    passOk = Boolean.TRUE.equals(sGetPassWindowBlurEnabled.invoke(view));
                } catch (Throwable ignored) { }
            }

            if (!sLoggedPassStatus) {
                sLoggedPassStatus = true;
                boolean whitelisted = false;
                if (sIsPassWindowBlurWhitelisted != null) {
                    try {
                        whitelisted = Boolean.TRUE.equals(sIsPassWindowBlurWhitelisted.invoke(
                                view, view.getContext().getPackageName()));
                    } catch (Throwable ignored) { }
                }
                Log.i(XiaomiEngineConfig.TAG,
                        "hyper material probe: passOk=" + passOk + ", whitelisted=" + whitelisted
                                + ", os=" + osVersionCode());
            }
            if (!passOk) {
                return false;
            }
            if (session != null) {
                session.passBlurActive = true;
            }
            if (sSetMixEffectEnabled != null) {
                try { sSetMixEffectEnabled.invoke(view, Boolean.FALSE); } catch (Throwable ignored) { }
            }
            boolean modeOk = callInt(sSetMiBackgroundBlurMode, view, 1);
            boolean radOk = callInt(sSetMiBackgroundBlurRadius, view, radiusPx);
            boolean viewOk = callInt(sSetMiViewBlurMode, view, 1);
            if (!modeOk || !radOk || !viewOk) {
                return false;
            }
            ArrayList<Point> points = buildBlendPoints(dark, opacityPct);
            sSetMiBackgroundBlendColors.invoke(view, points);
            if (sSetMiBackgroundBlurType != null) {
                callInt(sSetMiBackgroundBlurType, view, 0);
            }
            view.invalidate();
            return true;
        } catch (Throwable t) {
            Log.w(XiaomiEngineConfig.TAG, "hyper pass blur failed: " + t);
            return false;
        }
    }

    private static void clearNativeMaterial(View view) {
        if (view == null || sApiBroken || sSetMiViewBlurMode == null) return;
        try { callInt(sSetMiViewBlurMode, view, 0); } catch (Throwable ignored) { }
        try { callInt(sSetMiBackgroundBlurMode, view, 0); } catch (Throwable ignored) { }
        try { if (sSetMiBackgroundBlurType != null) callInt(sSetMiBackgroundBlurType, view, 0); } catch (Throwable ignored) { }
        try { if (sClearMiBackgroundBlendColor != null) sClearMiBackgroundBlendColor.invoke(view); } catch (Throwable ignored) { }
        try { if (sSetPassWindowBlurEnabled != null) sSetPassWindowBlurEnabled.invoke(view, Boolean.FALSE); } catch (Throwable ignored) { }
    }

    // ---- Popup Surface HyperMaterial (Clipboard / Switcher / Picker) ----

    /**
     * Applies matching frosted glass material to a HyperOS popup surface (clipboard panel,
     * switcher, or function picker). Docked clipboard popups share the single IME backdrop so
     * clipboard + bottom bar render as one unbroken glass sheet.
     */
    static boolean applyPopupMaterial(
            View surface,
            boolean dark,
            float topCornerPx,
            float bottomCornerPx) {
        if (surface == null || !isSupported(surface.getContext())) return false;
        ensureSystemBlurWatcher(surface.getContext());
        SharedPreferences prefs = GlassPrefs.get();
        int blurStrength = readBlurStrength(prefs);
        int opacityPct = readOpacityPercent(prefs);
        float density = surface.getResources().getDisplayMetrics().density;
        int radiusPx = computeBlurRadiusPx(surface.getContext(), blurStrength);
        boolean blurEnabled = sCrossWindowBlurEnabled && radiusPx > 0;

        boolean docked = bottomCornerPx <= 0.0f;
        if (docked && isAnyActive() && (prefs == null || prefs.getBoolean(Prefs.BAR_GLASS, true))) {
            clearNativeMaterial(surface);
            surface.setBackground(new ColorDrawable(Color.TRANSPARENT));
            bindDockedPopup(surface);
            if (POPUP_HYPER_VIEWS.add(surface)) {
                Log.i(XiaomiEngineConfig.TAG, "popup glass mode: hyper-shared-backdrop (dark=" + dark + ")");
            }
            return true;
        }

        if (blurEnabled && tryNativePassBlur(surface, dark, radiusPx, opacityPct, null)) {
            int rimColor = computeRimColor(dark, opacityPct, true);
            int strokePx = Math.max(1, Math.round(density));
            surface.setBackground(docked
                    ? new TopRimDrawable(topCornerPx, rimColor, strokePx)
                    : new FullRimDrawable(topCornerPx, rimColor, strokePx));
            if (POPUP_HYPER_VIEWS.add(surface)) {
                Log.i(XiaomiEngineConfig.TAG,
                        "popup glass mode: hyper-pass-blur (radius=" + radiusPx + ", dark=" + dark + ")");
            }
            return true;
        }

        Object root = getViewRootImpl(surface);
        if (root == null) return false;
        int tintColor = computeBackdropTintColor(dark, opacityPct, sCrossWindowBlurEnabled);
        int frostTop = computeFrostTopColor(dark, opacityPct, blurEnabled);
        int frostBottom = computeFrostBottomColor(dark, opacityPct, blurEnabled);
        int rimColor = computeRimColor(dark, opacityPct, blurEnabled);
        float strokePx = Math.max(1.0f, density);

        Drawable bg = surface.getBackground();
        if (bg instanceof BackdropGlassLayer existing && existing.sameRoot(root) && existing.docked == docked) {
            existing.update(radiusPx, tintColor, frostTop, frostBottom, rimColor,
                    topCornerPx, strokePx, blurEnabled && surface.isShown());
            surface.invalidate();
            return true;
        }

        Drawable sfBlur = blurEnabled
                ? createBackgroundBlurDrawable(root, radiusPx, topCornerPx, bottomCornerPx, surface.isShown())
                : null;
        if (blurEnabled && sfBlur == null && !sCrossBlurApiMissing) return false;

        surface.setBackground(new BackdropGlassLayer(
                sfBlur, root, radiusPx, tintColor, frostTop, frostBottom,
                rimColor, topCornerPx, strokePx, docked, blurEnabled && sfBlur != null));
        if (POPUP_HYPER_VIEWS.add(surface)) {
            Log.i(XiaomiEngineConfig.TAG,
                    "popup glass mode: hyper-sf-blur (radius=" + radiusPx + ", dark=" + dark + ")");
        }
        return true;
    }

    private static void bindDockedPopup(View surface) {
        View prev = sDockedPopupRef != null ? sDockedPopupRef.get() : null;
        sDockedPopupRef = new WeakReference<>(surface);
        if (prev != null && prev != surface) {
            detachDockedListeners(prev);
        }
        if (surface.getTag(TAG_DOCKED_ATTACH) == null) {
            View.OnLayoutChangeListener layoutL = (v, l, t, r, b, ol, ot, or, ob) -> {
                if (l != ol || t != ot || r != or || b != ob) {
                    MAIN.post(XiaomiHyperMaterial::refreshAllSessions);
                }
            };
            View.OnAttachStateChangeListener attachL = new View.OnAttachStateChangeListener() {
                @Override
                public void onViewAttachedToWindow(View v) {
                    MAIN.post(XiaomiHyperMaterial::refreshAllSessions);
                }

                @Override
                public void onViewDetachedFromWindow(View v) {
                    View cur = sDockedPopupRef != null ? sDockedPopupRef.get() : null;
                    if (cur == v) {
                        sDockedPopupRef = null;
                        MAIN.post(XiaomiHyperMaterial::refreshAllSessions);
                    }
                    detachDockedListeners(v);
                }
            };
            surface.setTag(TAG_DOCKED_LAYOUT, layoutL);
            surface.setTag(TAG_DOCKED_ATTACH, attachL);
            surface.addOnLayoutChangeListener(layoutL);
            surface.addOnAttachStateChangeListener(attachL);
        }
        MAIN.post(XiaomiHyperMaterial::refreshAllSessions);
    }

    private static void detachDockedListeners(View surface) {
        if (surface == null) return;
        if (surface.getTag(TAG_DOCKED_LAYOUT) instanceof View.OnLayoutChangeListener ll) {
            surface.removeOnLayoutChangeListener(ll);
            surface.setTag(TAG_DOCKED_LAYOUT, null);
        }
        if (surface.getTag(TAG_DOCKED_ATTACH) instanceof View.OnAttachStateChangeListener al) {
            surface.removeOnAttachStateChangeListener(al);
            surface.setTag(TAG_DOCKED_ATTACH, null);
        }
    }

    static void clearPopupMaterial(View surface) {
        if (surface == null) return;
        detachDockedListeners(surface);
        View cur = sDockedPopupRef != null ? sDockedPopupRef.get() : null;
        if (cur == surface) {
            sDockedPopupRef = null;
            MAIN.post(XiaomiHyperMaterial::refreshAllSessions);
        }
        Drawable bg = surface.getBackground();
        if (bg instanceof BackdropGlassLayer layer) {
            layer.release();
        }
        if (POPUP_HYPER_VIEWS.remove(surface)) {
            clearNativeMaterial(surface);
        }
    }

    private static void refreshAllSessions() {
        ArrayList<Session> list;
        synchronized (SESSIONS) {
            list = new ArrayList<>(SESSIONS.values());
        }
        for (Session s : list) {
            if (s == null) continue;
            FrameLayout decor = s.decor();
            if (decor != null && decor.isAttachedToWindow()) {
                updateSession(s, false);
            }
        }
    }

    // ---- Active Theme Detection (from real rendered Gboard surfaces) ----

    private static boolean detectActiveDarkMode(View kbRoot, Session s) {
        if (kbRoot != null) {
            Integer bodyColor = findSurfaceSolidColor(kbRoot, ".keyboard-body-area", 0);
            if (bodyColor == null) {
                bodyColor = resolveDrawableSolidColor(kbRoot.getBackground());
            }
            if (bodyColor != null) {
                boolean dark = Color.luminance(bodyColor | 0xFF000000) < 0.179f;
                s.detectedDark = dark;
                sLastDetectedDark = dark;
                return dark;
            }
        }
        boolean sysNight = isSystemNightMode();
        if (s.detectedDark == null) {
            s.detectedDark = sysNight;
            sLastDetectedDark = sysNight;
        }
        return sysNight;
    }

    private static Integer findSurfaceSolidColor(View view, String tagContains, int depth) {
        if (view == null || depth > 10 || view.getVisibility() != View.VISIBLE) return null;
        Object tag = view.getTag();
        if (tag instanceof String ts && ts.contains(tagContains) && !isKeytopTag(ts)) {
            Integer c = resolveDrawableSolidColor(view.getBackground());
            if (c != null) return c;
        }
        if (view instanceof ViewGroup vg) {
            for (int i = 0; i < vg.getChildCount(); i++) {
                Integer hit = findSurfaceSolidColor(vg.getChildAt(i), tagContains, depth + 1);
                if (hit != null) return hit;
            }
        }
        return null;
    }

    private static Integer resolveDrawableSolidColor(Drawable raw) {
        Drawable d = unwrapSurfaceDrawable(raw);
        if (d == null) return null;
        synchronized (SAVED_SURFACE_COLORS) {
            Integer cached = SAVED_SURFACE_COLORS.get(d);
            if (cached != null) return cached;
        }
        Integer extracted = extractSolidColor(d);
        if (extracted != null) {
            synchronized (SAVED_SURFACE_COLORS) {
                SAVED_SURFACE_COLORS.put(d, extracted);
            }
        }
        return extracted;
    }

    private static Integer extractSolidColor(Drawable d) {
        if (d == null) return null;
        if (d instanceof ColorDrawable cd) {
            int c = cd.getColor();
            return Color.alpha(c) > 0 ? (c | 0xFF000000) : null;
        }
        if (d instanceof GradientDrawable gd) {
            ColorStateList csl = gd.getColor();
            if (csl != null) {
                int c = csl.getColorForState(gd.getState(), csl.getDefaultColor());
                return Color.alpha(c) > 0 ? (c | 0xFF000000) : null;
            }
        }
        return null;
    }

    private static boolean isSystemNightMode() {
        try {
            return (Resources.getSystem().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                    == Configuration.UI_MODE_NIGHT_YES;
        } catch (Throwable ignored) {
            return false;
        }
    }

    // ---- Surface Background Zeroing & Restoration ----

    private static boolean isKeytopTag(String tag) {
        return tag.contains(".keytop") || tag.contains(".for-candidate-key");
    }

    private static boolean isThemeSurfaceTag(String tag) {
        if (isKeytopTag(tag)) return false;
        return FLOATING_KEYBOARD_ROOT_TAG.equals(tag)
                || KEYBOARD_ROOT_TAG.equals(tag)
                || tag.contains(".keyboard-header-area")
                || tag.contains(".keyboard-body-area")
                || tag.startsWith(".candidates-area")
                || tag.contains(".keyboard-footer-area")
                || tag.startsWith(".navbar");
    }

    private static boolean isUnsupportedAlphaDrawable(Drawable d) {
        if (d == null) return true;
        String name = d.getClass().getName();
        return name.contains("TranslucentKeytop");
    }

    private static void clearContainerSurfaces(
            FrameLayout decor, View kbRoot, View backdrop, boolean suppressNavDraw, Session s) {
        if (suppressNavDraw) {
            View navBg = decor.findViewById(android.R.id.navigationBarBackground);
            if (navBg != null && navBg != backdrop) {
                clearViewBackground(navBg);
            }
        }
        View cur = kbRoot;
        while (cur != null && cur != decor) {
            if (cur != kbRoot && cur != backdrop) {
                clearViewBackground(cur);
            }
            if (INPUT_VIEW_CLASS.equals(cur.getClass().getName())) {
                if (s != null) {
                    s.inputViewRef = new WeakReference<>(cur);
                }
                if (suppressNavDraw) {
                    suppressInputViewNavDraw(cur);
                }
            }
            cur = cur.getParent() instanceof View p ? p : null;
        }
        zeroSurfaceTree(decor, backdrop, 0);
    }

    private static void suppressInputViewNavDraw(View inputView) {
        if (inputView == null) return;
        synchronized (SAVED_WILL_NOT_DRAW) {
            if (!SAVED_WILL_NOT_DRAW.containsKey(inputView)) {
                SAVED_WILL_NOT_DRAW.put(inputView, inputView.willNotDraw());
            }
        }
        if (!inputView.willNotDraw()) {
            inputView.setWillNotDraw(true);
            inputView.invalidate();
            if (!sLoggedBottomStrip) {
                sLoggedBottomStrip = true;
                Log.i(XiaomiEngineConfig.TAG,
                        "hyper material suppressed InputView nav draw: padBottom="
                                + inputView.getPaddingBottom() + ", h=" + inputView.getHeight());
            }
        }
    }

    private static void restoreInputViewNavDraw(Session s) {
        View iv = s != null && s.inputViewRef != null ? s.inputViewRef.get() : null;
        if (iv == null) return;
        Boolean orig;
        synchronized (SAVED_WILL_NOT_DRAW) {
            orig = SAVED_WILL_NOT_DRAW.remove(iv);
        }
        if (orig != null && iv.willNotDraw() != orig) {
            try {
                iv.setWillNotDraw(orig);
                iv.invalidate();
            } catch (Throwable ignored) { }
        }
    }

    private static void clearViewBackground(View v) {
        Drawable bg = v.getBackground();
        if (bg != null && !(bg instanceof ColorDrawable cd && cd.getColor() == 0)) {
            synchronized (SAVED_WRAPPER_BGS) {
                if (!SAVED_WRAPPER_BGS.containsKey(v)) {
                    SAVED_WRAPPER_BGS.put(v, bg);
                }
            }
            v.setBackground(null);
        }
    }

    static boolean isBottomBarSubtree(View view) {
        if (view == null) return false;
        String cls = view.getClass().getName();
        if (cls.contains("miui.inputmethod") || cls.contains("MiuiBottom")
                || cls.contains("InputMethodBottom")) {
            return true;
        }
        int id = view.getId();
        if (id != View.NO_ID && id > 0) {
            try {
                String entry = view.getResources().getResourceEntryName(id);
                if (entry != null && (entry.contains("miui_bottom") || entry.contains("ime_bottom")
                        || entry.equals("input_bottom_view"))) {
                    return true;
                }
            } catch (Throwable ignored) { }
        }
        return false;
    }

    private static void zeroSurfaceTree(View view, View backdrop, int depth) {
        if (view == null || view == backdrop || depth > 20) return;
        if (isBottomBarSubtree(view)) return;

        Object tag = view.getTag();
        if (tag instanceof String s && isThemeSurfaceTag(s)) {
            Drawable rawBg = view.getBackground();
            if (rawBg != null) {
                Drawable bg = unwrapSurfaceDrawable(rawBg);
                if (bg != null && !isUnsupportedAlphaDrawable(bg)) {
                    // Snapshot real color BEFORE zeroing alpha for authoritative theme detection.
                    resolveDrawableSolidColor(rawBg);
                    int currentAlpha = readDrawableAlpha(bg);
                    boolean alreadySaved;
                    synchronized (SAVED_SURFACE_ALPHAS) {
                        alreadySaved = SAVED_SURFACE_ALPHAS.containsKey(bg);
                    }
                    if (currentAlpha != 0) {
                        try {
                            Drawable target = alreadySaved ? bg : bg.mutate();
                            synchronized (SAVED_SURFACE_ALPHAS) {
                                if (!SAVED_SURFACE_ALPHAS.containsKey(target)) {
                                    SAVED_SURFACE_ALPHAS.put(target, currentAlpha);
                                }
                            }
                            setDrawableAlpha(target, 0);
                            view.invalidate();
                        } catch (Throwable ignored) { }
                    } else if (!alreadySaved) {
                        synchronized (SAVED_SURFACE_ALPHAS) {
                            SAVED_SURFACE_ALPHAS.put(bg, currentAlpha);
                        }
                    }
                }
                // Only touch rawBg if it is NOT a DrawableWrapper and NOT TranslucentKeytopDrawable
                // (setting alpha on the unwrapped inner drawable already makes DrawableWrapper clear).
                if (rawBg != bg && !(rawBg instanceof DrawableWrapper)
                        && !isUnsupportedAlphaDrawable(rawBg)) {
                    int rawAlpha = readDrawableAlpha(rawBg);
                    if (rawAlpha != 0) {
                        try {
                            Drawable targetRaw = rawBg.mutate();
                            synchronized (SAVED_SURFACE_ALPHAS) {
                                if (!SAVED_SURFACE_ALPHAS.containsKey(targetRaw)) {
                                    SAVED_SURFACE_ALPHAS.put(targetRaw, rawAlpha);
                                }
                            }
                            setDrawableAlpha(targetRaw, 0);
                        } catch (Throwable ignored) { }
                    }
                }
            }
        }
        if (view instanceof ViewGroup vg) {
            for (int i = 0; i < vg.getChildCount(); i++) {
                zeroSurfaceTree(vg.getChildAt(i), backdrop, depth + 1);
            }
        }
    }

    private static Drawable unwrapSurfaceDrawable(Drawable d) {
        for (int i = 0; i < 16 && d != null; i++) {
            if (d instanceof DrawableWrapper dw) {
                d = dw.getDrawable();
            } else if (d instanceof RippleDrawable rd) {
                Drawable inner = rd.findDrawableByLayerId(android.R.id.background);
                if (inner == null || inner == d) return null;
                d = inner;
            } else if (d instanceof StateListDrawable sld) {
                Drawable cur = sld.getCurrent();
                if (cur == null || cur == d) return d;
                d = cur;
            } else {
                return d;
            }
        }
        return d;
    }

    private static int readDrawableAlpha(Drawable d) {
        if (d instanceof ColorDrawable cd) {
            return (cd.getColor() >>> 24) & 0xFF;
        }
        return d.getAlpha();
    }

    private static void setDrawableAlpha(Drawable d, int alpha) {
        if (d instanceof ColorDrawable cd) {
            cd.setColor((alpha << 24) | (cd.getColor() & 0x00FFFFFF));
            return;
        }
        d.setAlpha(alpha);
    }

    private static void restoreAllSurfaces() {
        synchronized (SAVED_SURFACE_ALPHAS) {
            for (var entry : SAVED_SURFACE_ALPHAS.entrySet()) {
                Drawable d = entry.getKey();
                Integer alpha = entry.getValue();
                if (d != null && alpha != null && !isUnsupportedAlphaDrawable(d)) {
                    try { setDrawableAlpha(d, alpha); } catch (Throwable ignored) { }
                }
            }
            SAVED_SURFACE_ALPHAS.clear();
        }
        synchronized (SAVED_WRAPPER_BGS) {
            for (var entry : SAVED_WRAPPER_BGS.entrySet()) {
                View v = entry.getKey();
                Drawable orig = entry.getValue();
                if (v != null && orig != null && v.getBackground() == null) {
                    try { v.setBackground(orig); } catch (Throwable ignored) { }
                }
            }
            SAVED_WRAPPER_BGS.clear();
        }
        synchronized (SAVED_WILL_NOT_DRAW) {
            for (var entry : SAVED_WILL_NOT_DRAW.entrySet()) {
                View v = entry.getKey();
                Boolean orig = entry.getValue();
                if (v != null && orig != null) {
                    try {
                        v.setWillNotDraw(orig);
                        v.invalidate();
                    } catch (Throwable ignored) { }
                }
            }
            SAVED_WILL_NOT_DRAW.clear();
        }
    }

    private static void deactivate(Window window) {
        Session s;
        synchronized (SESSIONS) {
            s = SESSIONS.remove(window);
        }
        if (s != null) {
            s.dispose();
        }
        if (!isAnyActive()) {
            restoreAllSurfaces();
        }
    }

    // ---- Blend Colors & Preferences ----

    private static ArrayList<Point> buildBlendPoints(boolean dark, int opacityPercent) {
        int[] cols = dark ? DARK_COLORS : LIGHT_COLORS;
        int[] modes = dark ? DARK_MODES : LIGHT_MODES;
        int clamped = Math.max(0, Math.min(100, opacityPercent));
        float scale;
        if (clamped >= 40) {
            scale = (100 - clamped) / 60.0f;
        } else {
            scale = 1.0f + ((40 - clamped) / 40.0f) * 0.85f;
        }
        ArrayList<Point> points = new ArrayList<>(cols.length);
        for (int i = 0; i < cols.length; i++) {
            int baseAlpha = (cols[i] >>> 24) & 0xFF;
            int scaledAlpha = clampByte(Math.round(baseAlpha * scale));
            int color = (cols[i] & 0x00FFFFFF) | (scaledAlpha << 24);
            points.add(new Point(color, modes[i]));
        }
        return points;
    }

    private static int readBlurStrength(SharedPreferences prefs) {
        int blur = 20;
        if (prefs != null) {
            try {
                String raw = prefs.getString(Prefs.GLASS_BLUR, "20");
                if (raw != null) blur = Integer.parseInt(raw.trim());
            } catch (Throwable ignored) { }
        }
        return Math.max(0, Math.min(100, blur));
    }

    private static int readOpacityPercent(SharedPreferences prefs) {
        int opacity = 40;
        if (prefs != null) {
            try { opacity = prefs.getInt(Prefs.GLASS_OPACITY, 40); } catch (Throwable ignored) { }
        }
        return Math.max(0, Math.min(100, opacity));
    }

    // ---- System Blur & Preference Watchers ----

    private static void ensureSystemBlurWatcher(Context ctx) {
        if (sBlurListenerRegistered || ctx == null || Build.VERSION.SDK_INT < 31) return;
        sBlurListenerRegistered = true;
        try {
            WindowManager wm = ctx.getSystemService(WindowManager.class);
            if (wm != null) {
                sCrossWindowBlurEnabled = wm.isCrossWindowBlurEnabled();
                wm.addCrossWindowBlurEnabledListener(enabled -> {
                    if (sCrossWindowBlurEnabled != enabled) {
                        sCrossWindowBlurEnabled = enabled;
                        MAIN.post(XiaomiHyperMaterial::refreshAllSessions);
                    }
                });
            }
        } catch (Throwable ignored) { }
    }

    private static void ensurePrefsWatcher() {
        if (sPrefsListenerRegistered) return;
        sPrefsListenerRegistered = true;
        try {
            GlassPrefs.get().registerOnSharedPreferenceChangeListener(PREFS_LISTENER);
        } catch (Throwable ignored) { }
    }

    // ---- Layout Watcher & Keyboard Root Lookup ----

    private static void ensureLayoutWatcher(Session s, FrameLayout decor) {
        ViewTreeObserver vto = decor.getViewTreeObserver();
        ViewTreeObserver prevVto = s.vtoRef != null ? s.vtoRef.get() : null;
        if (s.watching && prevVto == vto && vto.isAlive()) return;
        s.detachWatchers();
        s.layoutListener = () -> {
            FrameLayout d = s.decor();
            if (d != null && d.isAttachedToWindow()) {
                updateSession(s, false);
            }
        };
        s.preDrawListener = () -> {
            if (s.active && s.coversBottomBar) {
                View iv = s.inputViewRef != null ? s.inputViewRef.get() : null;
                if (iv != null && !iv.willNotDraw()) {
                    iv.setWillNotDraw(true);
                }
            }
            return true;
        };
        vto.addOnGlobalLayoutListener(s.layoutListener);
        s.vtoRef = new WeakReference<>(vto);
        s.watching = true;
    }

    private static View resolveKeyboardRoot(View decor, Session s) {
        View cached = s.kbRootRef != null ? s.kbRootRef.get() : null;
        if (cached != null && cached.isAttachedToWindow() && cached.getVisibility() == View.VISIBLE) {
            Object tag = cached.getTag();
            if (KEYBOARD_ROOT_TAG.equals(tag) || FLOATING_KEYBOARD_ROOT_TAG.equals(tag)) {
                return cached;
            }
        }
        View found = findVisibleByTag(decor, KEYBOARD_ROOT_TAG, 0);
        if (found == null) {
            found = findVisibleByTag(decor, FLOATING_KEYBOARD_ROOT_TAG, 0);
        }
        s.kbRootRef = found != null ? new WeakReference<>(found) : null;
        return found;
    }

    private static View findVisibleByTag(View view, String tag, int depth) {
        if (view == null || depth > 20) return null;
        if (tag.equals(view.getTag()) && view.getVisibility() == View.VISIBLE) return view;
        if (view instanceof ViewGroup vg) {
            for (int i = 0; i < vg.getChildCount(); i++) {
                View hit = findVisibleByTag(vg.getChildAt(i), tag, depth + 1);
                if (hit != null) return hit;
            }
        }
        return null;
    }

    private static int findVisibleContentTopY(View kbRoot, int decorTop, int decorH) {
        int[] loc = new int[2];
        int best = scanSurfaceMinTopY(kbRoot, decorTop, decorH, loc, Integer.MAX_VALUE, 0);
        return best == Integer.MAX_VALUE ? -1 : best;
    }

    private static int scanSurfaceMinTopY(
            View v, int decorTop, int decorH, int[] loc, int best, int depth) {
        if (v == null || depth > 12 || v.getVisibility() != View.VISIBLE) return best;
        Object tag = v.getTag();
        if (tag instanceof String s && !isKeytopTag(s)
                && (s.contains(".keyboard-header-area")
                || s.contains(".keyboard-body-area")
                || s.startsWith(".candidates-area"))) {
            if (v.getHeight() > 0 && v.getWidth() > 0) {
                v.getLocationInWindow(loc);
                int y = loc[1] - decorTop;
                if (y > 8 && y < decorH - 8 && y < best) {
                    best = y;
                }
            }
        }
        if (v instanceof ViewGroup vg) {
            for (int i = 0; i < vg.getChildCount(); i++) {
                best = scanSurfaceMinTopY(vg.getChildAt(i), decorTop, decorH, loc, best, depth + 1);
            }
        }
        return best;
    }

    // ---- Reflection & System Properties ----

    private static void ensureHiddenApi() {
        if (sHiddenApiReady) return;
        sHiddenApiReady = true;
        try { HiddenApiBypass.addHiddenApiExemptions("L"); } catch (Throwable ignored) { }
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
            Object viewRoot, int radiusPx, float topCornerPx, float bottomCornerPx, boolean visible) {
        if (viewRoot == null || sCrossBlurApiMissing) return null;
        ensureHiddenApi();
        try {
            Method create = sCreateBlurDrawable;
            if (create == null || create.getDeclaringClass() != viewRoot.getClass()) {
                create = viewRoot.getClass().getDeclaredMethod("createBackgroundBlurDrawable");
                create.setAccessible(true);
                sCreateBlurDrawable = create;
            }
            Drawable blur = (Drawable) create.invoke(viewRoot);
            if (blur == null) return null;
            ensureBlurDrawableMethods(blur);
            if (sBlurSetRadius != null) {
                sBlurSetRadius.invoke(blur, radiusPx);
            }
            if (sBlurSetCorners4 != null) {
                sBlurSetCorners4.invoke(blur, topCornerPx, topCornerPx, bottomCornerPx, bottomCornerPx);
            } else if (sBlurSetCorner1 != null) {
                sBlurSetCorner1.invoke(blur, topCornerPx);
            }
            blur.setAlpha(255);
            blur.setVisible(visible, false);
            return blur;
        } catch (NoSuchMethodException missing) {
            sCrossBlurApiMissing = true;
            Log.w(XiaomiEngineConfig.TAG, "BackgroundBlurDrawable unavailable: " + missing);
            return null;
        } catch (Throwable t) {
            Log.w(XiaomiEngineConfig.TAG, "BackgroundBlurDrawable creation failed: " + t);
            return null;
        }
    }

    private static void ensureBlurDrawableMethods(Drawable blur) {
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
    }

    private static boolean isBlurPropSupported() {
        Boolean cached = sPropSupported;
        if (cached != null) return cached;
        boolean ok = false;
        try {
            Class<?> sp = Class.forName("android.os.SystemProperties");
            Method get = sp.getMethod("get", String.class, String.class);
            ok = "true".equalsIgnoreCase(String.valueOf(
                    get.invoke(null, "persist.sys.background_blur_supported", "false")));
        } catch (Throwable ignored) { }
        sPropSupported = ok;
        return ok;
    }

    private static int osVersionCode() {
        int cached = sOsVersion;
        if (cached >= 0) return cached;
        int code = 0;
        try {
            Class<?> sp = Class.forName("android.os.SystemProperties");
            Method getInt = sp.getMethod("getInt", String.class, int.class);
            Object v = getInt.invoke(null, "ro.mi.os.version.code", 0);
            if (v instanceof Integer iv) code = iv;
        } catch (Throwable ignored) { }
        sOsVersion = code;
        return code;
    }

    private static boolean isXiaomiBlurSettingEnabled(Context context) {
        if (context == null) return true;
        try {
            return Settings.Secure.getInt(context.getContentResolver(), "background_blur_enable", 1) == 1;
        } catch (Throwable ignored) {
            return true;
        }
    }

    private static boolean ensureMethods() {
        if (sApiBroken) return false;
        if (sSetMiBackgroundBlurMode != null && sSetMiBackgroundBlurRadius != null
                && sSetMiViewBlurMode != null && sSetMiBackgroundBlendColors != null) {
            return true;
        }
        ensureHiddenApi();
        try {
            sSetMiBackgroundBlurMode = View.class.getMethod("setMiBackgroundBlurMode", int.class);
            sSetMiBackgroundBlurRadius = View.class.getMethod("setMiBackgroundBlurRadius", int.class);
            sSetMiViewBlurMode = View.class.getMethod("setMiViewBlurMode", int.class);
            sSetMiBackgroundBlendColors = View.class.getMethod("setMiBackgroundBlendColors", ArrayList.class);
        } catch (Throwable missing) {
            sApiBroken = true;
            return false;
        }
        sSetMiBackgroundBlurType = optMethod("setMiBackgroundBlurType", int.class);
        sClearMiBackgroundBlendColor = optMethod("clearMiBackgroundBlendColor");
        sSetPassWindowBlurEnabled = optMethod("setPassWindowBlurEnabled", boolean.class);
        sGetPassWindowBlurEnabled = optMethod("getPassWindowBlurEnabled");
        sIsPassWindowBlurWhitelisted = optMethod("isPassWindowBlurWhitelisted", String.class);
        sSetMiBlurWinType = optMethod("setMiBlurWinType", int.class);
        sSetMixEffectEnabled = optMethod("setMixEffectEnabled", boolean.class);
        return true;
    }

    private static Method optMethod(String name, Class<?>... params) {
        try {
            Method m = View.class.getMethod(name, params);
            m.setAccessible(true);
            return m;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static boolean callInt(Method method, View view, int value) {
        if (method == null || view == null) return false;
        try {
            method.invoke(view, value);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    // ---- Session & Backdrop View ----

    private static final class Session {
        final WeakReference<InputMethodService> imeRef;
        final WeakReference<Window> windowRef;
        final WeakReference<FrameLayout> decorRef;
        final int[] kbLoc = new int[2];
        final int[] decorLoc = new int[2];

        WeakReference<View> kbRootRef;
        WeakReference<View> inputViewRef;
        WeakReference<Runnable> fallbackRef;
        WeakReference<ViewTreeObserver> vtoRef;

        HyperMaterialBackdrop backdrop;
        ViewTreeObserver.OnGlobalLayoutListener layoutListener;
        ViewTreeObserver.OnPreDrawListener preDrawListener;
        boolean watching;
        boolean preDrawAttached;
        boolean updating;
        boolean active;
        boolean coversBottomBar;
        boolean everApplied;
        boolean failed;
        boolean passBlurActive;
        boolean needsReattach;
        boolean deferredSyncPosted;
        boolean resizePosted;
        boolean reorderPosted;

        Boolean detectedDark;
        boolean lastDark;
        boolean lastBlurEnabled = true;
        boolean lastDocked = true;
        int lastLeft = -1;
        int lastTop = -1;
        int lastWidth = -1;
        int lastHeight = -1;
        int lastRadiusPx = -1;
        int lastOpacityPct = -1;

        Session(InputMethodService ime, Window window, FrameLayout decor) {
            this.imeRef = new WeakReference<>(ime);
            this.windowRef = new WeakReference<>(window);
            this.decorRef = new WeakReference<>(decor);
        }

        FrameLayout decor() {
            return decorRef.get();
        }

        void scheduleDeferredSync(View host) {
            if (deferredSyncPosted || host == null) return;
            deferredSyncPosted = true;
            host.post(() -> {
                deferredSyncPosted = false;
                updateSession(this, false);
            });
        }

        void applyBoundsSafe(
                FrameLayout decor, HyperMaterialBackdrop view, int left, int top, int width, int height) {
            if (decor.isInLayout() || view.isInLayout()) {
                if (resizePosted) return;
                resizePosted = true;
                view.post(() -> {
                    resizePosted = false;
                    if (backdrop != view || !view.isAttachedToWindow()) return;
                    writeBounds(view, lastLeft, lastTop, lastWidth, lastHeight);
                });
            } else {
                writeBounds(view, left, top, width, height);
            }
        }

        private static void writeBounds(
                HyperMaterialBackdrop view, int left, int top, int width, int height) {
            ViewGroup.LayoutParams raw = view.getLayoutParams();
            if (raw instanceof FrameLayout.LayoutParams lp) {
                if (lp.leftMargin != left || lp.topMargin != top
                        || lp.width != width || lp.height != height
                        || lp.gravity != (Gravity.TOP | Gravity.START)) {
                    lp.gravity = Gravity.TOP | Gravity.START;
                    lp.leftMargin = left;
                    lp.topMargin = top;
                    lp.width = width;
                    lp.height = height;
                    view.setLayoutParams(lp);
                }
            } else {
                FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                        width, height, Gravity.TOP | Gravity.START);
                lp.leftMargin = left;
                lp.topMargin = top;
                view.setLayoutParams(lp);
            }
        }

        void scheduleReorderToBack(FrameLayout decor, HyperMaterialBackdrop view) {
            if (reorderPosted) return;
            reorderPosted = true;
            decor.post(() -> {
                reorderPosted = false;
                if (backdrop != view || view.getParent() != decor) return;
                if (decor.indexOfChild(view) != 0) {
                    decor.removeView(view);
                    decor.addView(view, 0);
                }
            });
        }

        void ensurePreDrawAttached(FrameLayout decor) {
            if (preDrawAttached || preDrawListener == null || decor == null) return;
            ViewTreeObserver vto = decor.getViewTreeObserver();
            if (vto.isAlive()) {
                vto.addOnPreDrawListener(preDrawListener);
                preDrawAttached = true;
            }
        }

        void detachPreDraw() {
            if (!preDrawAttached || preDrawListener == null) return;
            preDrawAttached = false;
            try {
                ViewTreeObserver vto = vtoRef != null ? vtoRef.get() : null;
                if (vto != null && vto.isAlive()) {
                    vto.removeOnPreDrawListener(preDrawListener);
                }
                FrameLayout decor = decor();
                if (decor != null) {
                    ViewTreeObserver live = decor.getViewTreeObserver();
                    if (live.isAlive()) live.removeOnPreDrawListener(preDrawListener);
                }
            } catch (Throwable ignored) { }
        }

        void detachWatchers() {
            detachPreDraw();
            if (watching && layoutListener != null) {
                try {
                    ViewTreeObserver vto = vtoRef != null ? vtoRef.get() : null;
                    if (vto != null && vto.isAlive()) {
                        vto.removeOnGlobalLayoutListener(layoutListener);
                    }
                    FrameLayout decor = decor();
                    if (decor != null) {
                        ViewTreeObserver live = decor.getViewTreeObserver();
                        if (live.isAlive()) live.removeOnGlobalLayoutListener(layoutListener);
                    }
                } catch (Throwable ignored) { }
            }
            watching = false;
            vtoRef = null;
            layoutListener = null;
            preDrawListener = null;
        }

        void dispose() {
            active = false;
            coversBottomBar = false;
            detachWatchers();
            if (backdrop != null) {
                backdrop.release();
                clearNativeMaterial(backdrop);
                if (backdrop.getParent() instanceof ViewGroup p) {
                    p.removeView(backdrop);
                }
                backdrop = null;
            }
        }
    }

    /** Single-piece backdrop View at index 0 of decorView with 22dp rounded corners & specular rim. */
    private static final class HyperMaterialBackdrop extends View {
        private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rimRect = new RectF();
        private float cornerPx;
        private boolean docked;
        BackdropGlassLayer crossBlurLayer;

        HyperMaterialBackdrop(Context context, float cornerPx, boolean docked) {
            super(context);
            this.cornerPx = cornerPx;
            this.docked = docked;
            setBackgroundColor(Color.TRANSPARENT);
            setClickable(false);
            setLongClickable(false);
            setFocusable(false);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            setWillNotDraw(false);
            rimPaint.setStyle(Paint.Style.STROKE);
            rimPaint.setStrokeWidth(Math.max(1.0f, context.getResources().getDisplayMetrics().density));
            setClipToOutline(true);
            setOutlineProvider(new ViewOutlineProvider() {
                @Override
                public void getOutline(View v, Outline outline) {
                    int w = v.getWidth();
                    int h = v.getHeight();
                    if (w <= 0 || h <= 0) return;
                    if (HyperMaterialBackdrop.this.docked) {
                        int pad = Math.round(HyperMaterialBackdrop.this.cornerPx);
                        outline.setRoundRect(0, 0, w, h + pad, HyperMaterialBackdrop.this.cornerPx);
                    } else {
                        outline.setRoundRect(0, 0, w, h, HyperMaterialBackdrop.this.cornerPx);
                    }
                }
            });
        }

        void setCrossBlurLayer(BackdropGlassLayer layer) {
            if (this.crossBlurLayer != null && this.crossBlurLayer != layer) {
                this.crossBlurLayer.release();
            }
            this.crossBlurLayer = layer;
            if (layer != null) {
                setBackground(layer);
            } else {
                setBackgroundColor(Color.TRANSPARENT);
            }
        }

        void setBlurVisible(boolean visible) {
            if (crossBlurLayer != null) {
                crossBlurLayer.setVisible(visible, false);
            }
        }

        void release() {
            if (crossBlurLayer != null) {
                crossBlurLayer.release();
                crossBlurLayer = null;
            }
        }

        void updateShape(
                boolean dark, float newCornerPx, boolean newDocked, int opacityPct, boolean blurOn) {
            boolean changed = false;
            int color = computeRimColor(dark, opacityPct, blurOn);
            if (rimPaint.getColor() != color) {
                rimPaint.setColor(color);
                changed = true;
            }
            if (Math.abs(this.cornerPx - newCornerPx) > 0.5f || this.docked != newDocked) {
                this.cornerPx = newCornerPx;
                this.docked = newDocked;
                invalidateOutline();
                changed = true;
            }
            if (changed) invalidate();
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            return false;
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (crossBlurLayer != null) return;
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) return;
            float half = rimPaint.getStrokeWidth() * 0.5f;
            float bottom = docked ? h + cornerPx + rimPaint.getStrokeWidth() : h - half;
            rimRect.set(half, half, w - half, bottom);
            canvas.drawRoundRect(rimRect, cornerPx, cornerPx, rimPaint);
        }
    }

    /**
     * Combines SurfaceFlinger's cross-window {@code BackgroundBlurDrawable} (strictly hardware-
     * accelerated & try-caught) with an airy two-stage luminous frost veil spanning the entire
     * keyboard + bottom bar surface and a 22dp specular glass rim.
     */
    private static final class BackdropGlassLayer extends Drawable {
        final Drawable sfBlur;
        private final WeakReference<Object> rootRef;
        final boolean docked;

        private final Paint tintPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint frostPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF fillRect = new RectF();
        private final RectF rimRect = new RectF();

        private int radiusPx;
        private int frostTopColor;
        private int frostBottomColor;
        private float cornerPx;
        private float strokePx;
        private boolean blurActive;
        private boolean blurDrawBroken;
        private int lastShaderTop = Integer.MIN_VALUE;
        private int lastShaderBottom = Integer.MIN_VALUE;

        BackdropGlassLayer(
                Drawable sfBlur,
                Object root,
                int radiusPx,
                int tintColor,
                int frostTopColor,
                int frostBottomColor,
                int rimColor,
                float cornerPx,
                float strokePx,
                boolean docked,
                boolean blurActive) {
            this.sfBlur = sfBlur;
            this.rootRef = new WeakReference<>(root);
            this.radiusPx = radiusPx;
            this.frostTopColor = frostTopColor;
            this.frostBottomColor = frostBottomColor;
            this.cornerPx = cornerPx;
            this.strokePx = strokePx;
            this.docked = docked;
            this.blurActive = blurActive;
            tintPaint.setStyle(Paint.Style.FILL);
            tintPaint.setColor(tintColor);
            frostPaint.setStyle(Paint.Style.FILL);
            rimPaint.setStyle(Paint.Style.STROKE);
            rimPaint.setColor(rimColor);
            rimPaint.setStrokeWidth(strokePx);
        }

        boolean sameRoot(Object root) {
            Object held = rootRef.get();
            return held != null && held == root;
        }

        void update(
                int newRadiusPx,
                int newTintColor,
                int newFrostTop,
                int newFrostBottom,
                int newRimColor,
                float newCornerPx,
                float newStrokePx,
                boolean showBlur) {
            this.blurActive = showBlur && sfBlur != null && newRadiusPx > 0;
            if (sfBlur != null) {
                ensureBlurDrawableMethods(sfBlur);
                if (this.radiusPx != newRadiusPx) {
                    this.radiusPx = newRadiusPx;
                    if (sBlurSetRadius != null) {
                        try { sBlurSetRadius.invoke(sfBlur, Math.max(0, newRadiusPx)); } catch (Throwable ignored) { }
                    }
                }
                if (Math.abs(this.cornerPx - newCornerPx) > 0.5f) {
                    this.cornerPx = newCornerPx;
                    float bot = docked ? 0.0f : newCornerPx;
                    try {
                        if (sBlurSetCorners4 != null) {
                            sBlurSetCorners4.invoke(sfBlur, newCornerPx, newCornerPx, bot, bot);
                        } else if (sBlurSetCorner1 != null) {
                            sBlurSetCorner1.invoke(sfBlur, newCornerPx);
                        }
                    } catch (Throwable ignored) { }
                }
                try { sfBlur.setVisible(this.blurActive, false); } catch (Throwable ignored) { }
            } else {
                this.radiusPx = newRadiusPx;
                this.cornerPx = newCornerPx;
            }
            tintPaint.setColor(newTintColor);
            if (this.frostTopColor != newFrostTop || this.frostBottomColor != newFrostBottom) {
                this.frostTopColor = newFrostTop;
                this.frostBottomColor = newFrostBottom;
                this.lastShaderTop = Integer.MIN_VALUE;
                this.lastShaderBottom = Integer.MIN_VALUE;
            }
            this.strokePx = newStrokePx;
            rimPaint.setColor(newRimColor);
            rimPaint.setStrokeWidth(newStrokePx);
            invalidateSelf();
        }

        void release() {
            blurActive = false;
            if (sfBlur != null) {
                try { sfBlur.setVisible(false, false); } catch (Throwable ignored) { }
            }
        }

        @Override
        protected void onBoundsChange(Rect bounds) {
            super.onBoundsChange(bounds);
            if (sfBlur != null) {
                try { sfBlur.setBounds(bounds); } catch (Throwable ignored) { }
            }
            lastShaderTop = Integer.MIN_VALUE;
            lastShaderBottom = Integer.MIN_VALUE;
        }

        @Override
        public boolean setVisible(boolean visible, boolean restart) {
            boolean changed = super.setVisible(visible, restart);
            if (sfBlur != null) {
                try { sfBlur.setVisible(visible && blurActive, restart); } catch (Throwable ignored) { }
            }
            return changed;
        }

        @Override
        public void draw(Canvas canvas) {
            Rect b = getBounds();
            if (b.isEmpty()) return;

            if (blurActive && !blurDrawBroken && sfBlur != null && canvas.isHardwareAccelerated()) {
                int save = canvas.save();
                try {
                    sfBlur.setBounds(b);
                    sfBlur.draw(canvas);
                } catch (Throwable t) {
                    blurDrawBroken = true;
                    Log.w(XiaomiEngineConfig.TAG, "sfBlur draw failed on frame: " + t);
                } finally {
                    canvas.restoreToCount(save);
                }
            }

            float fillBottom = docked ? b.bottom + cornerPx : b.bottom;
            fillRect.set(b.left, b.top, b.right, fillBottom);
            canvas.drawRoundRect(fillRect, cornerPx, cornerPx, tintPaint);

            if (frostTopColor != 0 || frostBottomColor != 0) {
                if (lastShaderTop != b.top || lastShaderBottom != b.bottom) {
                    lastShaderTop = b.top;
                    lastShaderBottom = b.bottom;
                    frostPaint.setShader(new LinearGradient(
                            0, b.top, 0, Math.max(b.top + 1, b.bottom),
                            frostTopColor, frostBottomColor,
                            Shader.TileMode.CLAMP));
                }
                canvas.drawRoundRect(fillRect, cornerPx, cornerPx, frostPaint);
            }

            if (Color.alpha(rimPaint.getColor()) > 0) {
                float half = strokePx * 0.5f;
                float rimBottom = docked ? b.bottom + cornerPx + strokePx : b.bottom - half;
                rimRect.set(b.left + half, b.top + half, b.right - half, rimBottom);
                canvas.drawRoundRect(rimRect, cornerPx, cornerPx, rimPaint);
            }
        }

        @Override
        public void setAlpha(int alpha) {
            if (sfBlur != null) {
                try { sfBlur.setAlpha(alpha); } catch (Throwable ignored) { }
            }
        }

        @Override
        public void setColorFilter(android.graphics.ColorFilter cf) {
            tintPaint.setColorFilter(cf);
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    private static final class TopRimDrawable extends Drawable {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final float radius;

        TopRimDrawable(float radius, int color, int strokePx) {
            this.radius = radius;
            paint.setStyle(Paint.Style.STROKE);
            paint.setColor(color);
            paint.setStrokeWidth(strokePx);
        }

        @Override
        public void draw(Canvas canvas) {
            Rect b = getBounds();
            if (b.isEmpty()) return;
            float half = paint.getStrokeWidth() * 0.5f;
            rect.set(b.left + half, b.top + half, b.right - half, b.bottom + radius + paint.getStrokeWidth());
            canvas.drawRoundRect(rect, radius, radius, paint);
        }

        @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }
        @Override public void setColorFilter(android.graphics.ColorFilter cf) { paint.setColorFilter(cf); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    private static final class FullRimDrawable extends Drawable {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final float radius;

        FullRimDrawable(float radius, int color, int strokePx) {
            this.radius = radius;
            paint.setStyle(Paint.Style.STROKE);
            paint.setColor(color);
            paint.setStrokeWidth(strokePx);
        }

        @Override
        public void draw(Canvas canvas) {
            Rect b = getBounds();
            if (b.isEmpty()) return;
            float half = paint.getStrokeWidth() * 0.5f;
            rect.set(b.left + half, b.top + half, b.right - half, b.bottom - half);
            canvas.drawRoundRect(rect, radius, radius, paint);
        }

        @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }
        @Override public void setColorFilter(android.graphics.ColorFilter cf) { paint.setColorFilter(cf); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
