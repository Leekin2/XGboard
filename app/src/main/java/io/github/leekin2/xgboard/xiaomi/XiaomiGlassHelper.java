package io.github.leekin2.xgboard.xiaomi;

import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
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
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.Window;
import android.view.WindowManager;
import android.widget.PopupWindow;
import io.github.leekin2.xgboard.GlassPrefs;
import io.github.leekin2.xgboard.Prefs;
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
import org.lsposed.hiddenapibypass.HiddenApiBypass;

/**
 * Pure-Java cross-window frosted glass and IME input-area visibility coordinator for HyperOS
 * clipboard, switcher, and function-picker popups.
 */
final class XiaomiGlassHelper {
    private static final int TAG_GLASS_HOOKED = 0x7A5A3101;
    private static final int TAG_CARD_GLASS = 0x7A5A3102;
    private static final int TAG_DETACH_WATCHED = 0x7A5A3103;
    private static final int TAG_OUTLINE_SET = 0x7A5A3104;
    private static final int TAG_DETACH_POPUP_REF = 0x7A5A3105;
    private static final int TAG_POPUP_STATE = 0x7A5A3106;
    private static final int TAG_RV_WATCHED = 0x7A5A3107;

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final ConcurrentHashMap<String, String> ID_NAMES = new ConcurrentHashMap<>();
    private static final Set<Object> ACTIVE_HIDING_POPUPS =
            Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));
    private static final List<WeakReference<View>> HIDDEN_KEYBOARD_VIEWS = new ArrayList<>();
    private static final Set<View> ACTIVE_POPUP_SURFACES =
            Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));

    private static volatile boolean sHiddenApiReady;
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
                    refreshActivePopups();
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

    /**
     * Hides Gboard's keyboard views ({@code inputArea} / {@code candidatesArea}, strictly
     * excluding the HyperOS bottom bar) via {@code setAlpha(0f)} while a translucent popup is open
     * above them, preserving layout height and keeping the IME-window backdrop intact.
     */
    static void hideKeyboardForPopup(Object popup, ClassLoader phraseCl) {
        if (popup == null || !isGlassModeOn()) return;
        pruneInactivePopups();
        ACTIVE_HIDING_POPUPS.add(popup);
        applyKeyboardAlphaHidden(phraseCl);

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
        if (popup != null) {
            ACTIVE_HIDING_POPUPS.remove(popup);
            View surface = extractPopupSurface(popup);
            if (surface != null) {
                XiaomiHyperMaterial.clearPopupMaterial(surface);
                ACTIVE_POPUP_SURFACES.remove(surface);
            }
        }
        pruneInactivePopups();
        if (ACTIVE_HIDING_POPUPS.isEmpty()) {
            restoreAllHiddenKeyboards();
        }
    }

    static void restoreAllHiddenKeyboards() {
        ACTIVE_HIDING_POPUPS.clear();
        synchronized (HIDDEN_KEYBOARD_VIEWS) {
            for (WeakReference<View> ref : HIDDEN_KEYBOARD_VIEWS) {
                View v = ref.get();
                if (v != null && v.getAlpha() != 1.0f) {
                    v.setAlpha(1.0f);
                }
            }
            HIDDEN_KEYBOARD_VIEWS.clear();
        }
    }

    private static void pruneInactivePopups() {
        synchronized (ACTIVE_HIDING_POPUPS) {
            Iterator<Object> it = ACTIVE_HIDING_POPUPS.iterator();
            while (it.hasNext()) {
                Object p = it.next();
                if (p == null) {
                    it.remove();
                } else if (p instanceof PopupWindow pw) {
                    View content = pw.getContentView();
                    boolean alive = pw.isShowing()
                            || (content != null && content.isAttachedToWindow() && content.isShown());
                    if (!alive) it.remove();
                }
            }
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
            InputMethodService ims = XiaomiSlotActions.currentIms();
            if (ims != null) {
                Dialog dlg = ims.getWindow();
                Window win = dlg != null ? dlg.getWindow() : null;
                View decor = win != null ? win.getDecorView() : null;
                if (decor != null) {
                    if (inputArea == null) inputArea = decor.findViewById(android.R.id.inputArea);
                    candidatesArea = decor.findViewById(android.R.id.candidatesArea);
                }
            }

            if (inputArea != null) {
                hideExcludingBar(inputArea, bottomArea, bottomView);
            }
            if (candidatesArea != null) {
                hideExcludingBar(candidatesArea, bottomArea, bottomView);
            }
        } catch (Throwable t) {
            Log.w(XiaomiEngineConfig.TAG, "hideKeyboardForPopup failed: " + t);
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
            if (popup instanceof PopupWindow pw) {
                pw.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
                pw.setElevation(0.0f);
                View content = pw.getContentView();
                if (content != null && content != surface) {
                    content.setBackground(null);
                    content.setElevation(0.0f);
                }
            }

            clearClipboardInnerBackgrounds(popup, surface);
            surface.setBackgroundTintList(null);
            surface.setElevation(0.0f);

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

            if (surface.getTag(TAG_GLASS_HOOKED) == null) {
                surface.setTag(TAG_GLASS_HOOKED, Boolean.TRUE);
                surface.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                    @Override
                    public void onViewAttachedToWindow(View v) {
                        ACTIVE_POPUP_SURFACES.add(v);
                        v.post(() -> refreshPopupSurface(v));
                    }

                    @Override
                    public void onViewDetachedFromWindow(View v) {
                        ACTIVE_POPUP_SURFACES.remove(v);
                        XiaomiHyperMaterial.clearPopupMaterial(v);
                    }
                });
                surface.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
                    if ((r - l) != (or - ol) || (b - t) != (ob - ot)) {
                        refreshPopupSurface(v);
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
                        ACTIVE_POPUP_SURFACES.add(v);
                        v.post(() -> refreshPopupSurface(v));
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
                View s = surfaceRef.get();
                if (s != null && v instanceof ViewGroup vg && v.isShown()) {
                    tintVisibleRecyclerChildren(vg, resolveEffectiveDark(s, true));
                }
            });
            final android.view.ViewTreeObserver.OnScrollChangedListener scrollL = () -> {
                View s = surfaceRef.get();
                if (s != null && rv.isShown() && rv.isAttachedToWindow()) {
                    tintVisibleRecyclerChildren(rv, resolveEffectiveDark(s, true));
                }
            };
            final java.util.concurrent.atomic.AtomicReference<WeakReference<android.view.ViewTreeObserver>> vtoHolder =
                    new java.util.concurrent.atomic.AtomicReference<>(new WeakReference<>(rv.getViewTreeObserver()));
            rv.getViewTreeObserver().addOnScrollChangedListener(scrollL);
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

    private static void refreshPopupSurface(View surface) {
        if (surface == null || !surface.isAttachedToWindow()) return;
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
        if (XiaomiHyperMaterial.applyPopupMaterial(surface, dark, topCornerPx, bottomCornerPx)) {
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

    private static void clearClipboardInnerBackgrounds(Object popup, View surface) {
        try {
            Object topNav = XiaomiEngineConfig.getObjectField(popup, "mTopNavigator");
            if (topNav != null) {
                XiaomiEngineConfig.callMethod(topNav, "setNavigatorBackgroundColor", Color.TRANSPARENT);
                if (topNav instanceof View navView) {
                    navView.setBackground(null);
                    navView.setBackgroundColor(Color.TRANSPARENT);
                }
            }
            Object rvObj = XiaomiEngineConfig.getObjectField(popup, "mRecyclerView");
            if (rvObj instanceof View rv) {
                rv.setBackground(null);
            }
            Object springObj = XiaomiEngineConfig.getObjectField(popup, "mSpringBackLayout");
            if (springObj instanceof View sv) {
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
            view.setBackground(null);
            view.setBackgroundTintList(null);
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
        if (view.getBackground() != null && view.getId() > 0 && name != null && name.endsWith("item_layout")) {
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
        if (sHiddenApiReady) return;
        sHiddenApiReady = true;
        try {
            HiddenApiBypass.addHiddenApiExemptions("L");
        } catch (Throwable ignored) { }
    }

    private static void refreshActivePopups() {
        MAIN.post(() -> {
            ArrayList<View> copy;
            synchronized (ACTIVE_POPUP_SURFACES) {
                copy = new ArrayList<>(ACTIVE_POPUP_SURFACES);
            }
            for (View v : copy) {
                if (v != null && v.isAttachedToWindow()) {
                    refreshPopupSurface(v);
                }
            }
        });
    }

    private static void watchSystemBlur(Context ctx) {
        if (!sPrefsListenerRegistered) {
            sPrefsListenerRegistered = true;
            try {
                GlassPrefs.get().registerOnSharedPreferenceChangeListener(PREFS_LISTENER);
            } catch (Throwable ignored) { }
        }
        if (sBlurListenerRegistered || ctx == null || Build.VERSION.SDK_INT < 31) return;
        sBlurListenerRegistered = true;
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
            }
        } catch (Throwable ignored) { }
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
        if (id <= 0) return null;
        String key = System.identityHashCode(view.getResources()) + ":" + id;
        String cached = ID_NAMES.get(key);
        if (cached != null) return cached.isEmpty() ? null : cached;
        String name = "";
        try {
            String resolved = view.getResources().getResourceEntryName(id);
            if (resolved != null) name = resolved;
        } catch (Throwable ignored) { }
        ID_NAMES.put(key, name);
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
            if (bottomR > 0.0f && strokeW > 0 && strokeColor != 0) {
                tint.setStroke(strokeW, strokeColor);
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
