package io.github.leekin2.xgboard.visual;

import android.animation.StateListAnimator;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.widget.TextView;
import io.github.leekin2.xgboard.Prefs;
import io.github.leekin2.xgboard.xiaomi.XiaomiHyperMaterial;
import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import org.lsposed.hiddenapibypass.HiddenApiBypass;

/**
 * Styles Gboard's key-preview and long-press popup views ({@code BasicPopupView},
 * {@code SilkRectangularPopupView}, {@code MaterialRectangularPopupView}) as crisp, minimal
 * glass/monochrome rounded cards with zero {@code OnPreDrawListener} leaks and full restoration
 * when disabled.
 */
public final class GlassPopupRuntime {
    private static final DecelerateInterpolator POP_INTERPOLATOR = new DecelerateInterpolator(1.8f);
    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());
    private static final WeakHashMap<View, PopupSession> ACTIVE_POPUPS = new WeakHashMap<>();

    private static volatile boolean sHiddenApiReady;
    private static volatile boolean sBlurApiMissing;
    private static volatile Method sGetViewRootImpl;
    private static volatile Method sCreateBlurDrawable;
    private static volatile Method sBlurSetRadius;
    private static volatile Method sBlurSetCorners4;
    private static volatile Method sBlurSetCorner1;
    private static volatile boolean sBlurMethodsResolved;

    private GlassPopupRuntime() { }

    public static void onPopupAttached(View popupView) {
        if (popupView == null) return;
        try {
            PopupSession session = ensureSession(popupView);
            boolean visible = popupView.getVisibility() == View.VISIBLE && popupView.isShown();
            applyPopupBehavior(popupView, session, visible, true);
            if (visible) {
                schedulePostVerify(popupView, session);
            }
        } catch (Throwable ignored) { }
    }

    public static void onPopupDetached(View popupView) {
        if (popupView == null) return;
        try {
            popupView.animate().cancel();
            if (popupView.getAlpha() < 0.99f) popupView.setAlpha(1f);
            if (popupView.getScaleX() != 1f || popupView.getScaleY() != 1f) {
                popupView.setScaleX(1f);
                popupView.setScaleY(1f);
            }
            PopupSession session;
            synchronized (ACTIVE_POPUPS) {
                session = ACTIVE_POPUPS.remove(popupView);
            }
            if (session != null) {
                session.animatingPopIn = false;
                restorePopupTree(popupView, session);
                detachSession(popupView, session);
            } else {
                releasePopupBlurRecursive(popupView);
            }
        } catch (Throwable ignored) { }
    }

    public static void onPopupVisibilityChanged(View popupView, int visibility) {
        if (popupView == null) return;
        try {
            if (visibility == View.VISIBLE
                    && popupView.isAttachedToWindow()
                    && popupView.getVisibility() == View.VISIBLE
                    && popupView.isShown()) {
                PopupSession session = ensureSession(popupView);
                applyPopupBehavior(popupView, session, true, false);
                schedulePostVerify(popupView, session);
            } else {
                popupView.animate().cancel();
                if (popupView.getAlpha() < 0.99f) popupView.setAlpha(1f);
                if (popupView.getScaleX() != 1f || popupView.getScaleY() != 1f) {
                    popupView.setScaleX(1f);
                    popupView.setScaleY(1f);
                }
                setPopupBlurVisibleRecursive(popupView, false);
                PopupSession session;
                synchronized (ACTIVE_POPUPS) {
                    session = ACTIVE_POPUPS.get(popupView);
                }
                if (session != null) {
                    session.animatingPopIn = false;
                    popupView.removeCallbacks(session.verifyRunnable);
                }
            }
        } catch (Throwable ignored) { }
    }

    /** Re-evaluates all attached popup views after a live preference change. */
    public static void refreshActivePopups() {
        Runnable task = () -> {
            List<View> views;
            synchronized (ACTIVE_POPUPS) {
                if (ACTIVE_POPUPS.isEmpty()) return;
                views = new ArrayList<>(ACTIVE_POPUPS.keySet());
            }
            for (int i = 0, n = views.size(); i < n; i++) {
                View v = views.get(i);
                if (v == null || !v.isAttachedToWindow()) continue;
                PopupSession session;
                synchronized (ACTIVE_POPUPS) {
                    session = ACTIVE_POPUPS.get(v);
                }
                if (session == null) continue;
                try {
                    boolean shown = v.getVisibility() == View.VISIBLE && v.isShown();
                    if (!shown) {
                        Context ctx = v.getContext();
                        GlassVisualConfig cfg = ctx != null ? GlassVisualConfig.current(ctx) : null;
                        if (cfg != null && !cfg.glassPopups) {
                            applyPopupBehavior(v, session, false, true);
                        } else {
                            session.lastVersion = -1;
                            setPopupBlurVisibleRecursive(v, false);
                        }
                    } else {
                        applyPopupBehavior(v, session, false, true);
                    }
                } catch (Throwable ignored) { }
            }
        };
        if (Looper.myLooper() == Looper.getMainLooper()) {
            task.run();
        } else {
            MAIN_HANDLER.post(task);
        }
    }

    private static PopupSession ensureSession(View popupView) {
        synchronized (ACTIVE_POPUPS) {
            PopupSession existing = ACTIVE_POPUPS.get(popupView);
            if (existing != null) {
                return existing;
            }
            PopupSession created = new PopupSession(popupView);
            View.OnLayoutChangeListener layoutListener = (v, l, t, r, b, ol, ot, or, ob) -> {
                if (!v.isAttachedToWindow() || v.getVisibility() != View.VISIBLE || !v.isShown()) return;
                try {
                    if (created.animatingPopIn && v.getWidth() > 0 && v.getHeight() > 0) {
                        v.setPivotX(v.getWidth() * 0.5f);
                        v.setPivotY(v.getHeight());
                    }
                    applyPopupBehavior(v, created, false, false);
                } catch (Throwable ignored) { }
            };
            created.layoutListener = layoutListener;
            popupView.addOnLayoutChangeListener(layoutListener);
            ACTIVE_POPUPS.put(popupView, created);
            return created;
        }
    }

    private static void detachSession(View popupView, PopupSession session) {
        popupView.removeCallbacks(session.verifyRunnable);
        if (session.layoutListener != null) {
            try {
                popupView.removeOnLayoutChangeListener(session.layoutListener);
            } catch (Throwable ignored) { }
            session.layoutListener = null;
        }
        session.savedProps.clear();
        session.savedClearedBgs.clear();
        session.savedTextColors.clear();
        session.savedClipChildren.clear();
        session.styled = false;
        session.animatingPopIn = false;
        session.lastVersion = -1;
    }

    private static void schedulePostVerify(View popupView, PopupSession session) {
        popupView.removeCallbacks(session.verifyRunnable);
        popupView.post(session.verifyRunnable);
    }

    private static void applyPopupBehavior(
            View popupView, PopupSession session, boolean animate, boolean forceRestyle) {
        if (popupView == null || !popupView.isAttachedToWindow()) return;
        Context ctx = popupView.getContext();
        if (ctx == null) return;

        GlassVisualConfig cfg = GlassVisualConfig.current(ctx);
        if (!cfg.glassPopups) {
            popupView.animate().cancel();
            session.animatingPopIn = false;
            if (popupView.getAlpha() < 0.99f) popupView.setAlpha(1f);
            if (popupView.getScaleX() != 1f || popupView.getScaleY() != 1f) {
                popupView.setScaleX(1f);
                popupView.setScaleY(1f);
            }
            if (session.styled || hasStyledPopupDrawable(popupView)) {
                restorePopupTree(popupView, session);
                session.styled = false;
                session.lastVersion = -1;
            }
            return;
        }

        boolean dark = cfg.isDarkMode(popupView);
        boolean blurAvailable = cfg.isPopupBlurAvailable();
        if (!forceRestyle
                && session.styled
                && session.lastVersion == cfg.version
                && session.lastDark == dark
                && session.lastBlurAvailable == blurAvailable
                && !hasUnstyledPopupDescendant(popupView, false)) {
            if (blurAvailable && popupView.getVisibility() == View.VISIBLE && popupView.isShown()) {
                setPopupBlurVisibleRecursive(popupView, true);
            }
            updatePopInAnimation(popupView, session, cfg, animate);
            return;
        }

        GlassPalette palette = GlassPalette.resolve(ctx, dark, cfg);
        float density = ctx.getResources().getDisplayMetrics().density;
        float effectiveCornerDp = cfg.liquidKeys ? cfg.keyCornerDp : Prefs.DEFAULT_KEY_CORNER_DP;
        float radiusPx = Math.max(effectiveCornerDp + 2f, 13f) * density;
        boolean showContour = !cfg.liquidKeys
                || (cfg.keyContour && cfg.contourIntensityFraction() > 0.01f);
        float lineAlpha = showContour ? palette.popupContourLineAlpha : 0f;
        float innerGlowAlpha = showContour ? palette.popupInnerGlowAlpha : 0f;
        boolean separateWindow = isSeparatePopupWindow(popupView);
        if (separateWindow && cfg.glassEnabled) {
            ensureSeparateWindowTranslucent(popupView);
        }

        stylePopupTree(
                popupView, popupView, session, cfg, palette, density, radiusPx,
                lineAlpha, innerGlowAlpha, separateWindow, false, false);
        session.styled = true;
        session.lastVersion = cfg.version;
        session.lastDark = dark;
        session.lastBlurAvailable = blurAvailable;

        updatePopInAnimation(popupView, session, cfg, animate);
    }

    private static void updatePopInAnimation(
            View popupView, PopupSession session, GlassVisualConfig cfg, boolean animate) {
        if (animate && cfg.springPress && !cfg.powerSaveMode && !cfg.reducedMotion) {
            popupView.animate().cancel();
            int w = popupView.getWidth();
            int h = popupView.getHeight();
            if (w > 0 && h > 0) {
                popupView.setPivotX(w * 0.5f);
                popupView.setPivotY(h);
            }
            session.animatingPopIn = true;
            popupView.setScaleX(0.93f);
            popupView.setScaleY(0.93f);
            popupView.setAlpha(0.86f);
            popupView.animate()
                    .scaleX(1.0f)
                    .scaleY(1.0f)
                    .alpha(1.0f)
                    .setDuration(80L)
                    .setInterpolator(POP_INTERPOLATOR)
                    .withEndAction(() -> session.animatingPopIn = false)
                    .start();
        } else if (!session.animatingPopIn || !cfg.springPress || cfg.powerSaveMode || cfg.reducedMotion) {
            if (session.animatingPopIn) {
                popupView.animate().cancel();
                session.animatingPopIn = false;
            }
            if (popupView.getAlpha() < 0.99f) popupView.setAlpha(1f);
            if (popupView.getScaleX() != 1f || popupView.getScaleY() != 1f) {
                popupView.setScaleX(1f);
                popupView.setScaleY(1f);
            }
        }
    }

    private static boolean hasStyledPopupDrawable(View view) {
        if (view == null) return false;
        if (view.getBackground() instanceof MinimalPopupDrawable) return true;
        if (view instanceof ViewGroup group) {
            for (int i = 0, c = group.getChildCount(); i < c; i++) {
                if (hasStyledPopupDrawable(group.getChildAt(i))) return true;
            }
        }
        return false;
    }

    private static boolean hasUnstyledPopupDescendant(View view, boolean insideHighlight) {
        if (view == null || view.getVisibility() != View.VISIBLE) return false;
        Drawable bg = view.getBackground();
        Object rawTag = view.getTag();
        String tag = rawTag instanceof String s ? s : "";
        boolean isHighlight = insideHighlight || tag.contains(".popup-highlight");
        boolean isBubble = bg != null && !isHighlight && (tag.contains(".popup") || view instanceof ViewGroup);
        if (isBubble && !(bg instanceof MinimalPopupDrawable)) {
            return true;
        }
        if (view instanceof ViewGroup group) {
            for (int i = 0, c = group.getChildCount(); i < c; i++) {
                if (hasUnstyledPopupDescendant(group.getChildAt(i), isHighlight)) return true;
            }
        }
        return false;
    }

    private static void stylePopupTree(
            View view,
            View popupRoot,
            PopupSession session,
            GlassVisualConfig cfg,
            GlassPalette palette,
            float density,
            float radiusPx,
            float lineAlpha,
            float innerGlowAlpha,
            boolean separateWindow,
            boolean styledAncestorBubble,
            boolean insideHighlight) {
        if (view == null) return;
        Drawable bg = view.getBackground();
        Object rawTag = view.getTag();
        String tag = rawTag instanceof String s ? s : "";
        boolean isHighlight = insideHighlight || tag.contains(".popup-highlight");

        boolean isPopupBubble = bg != null && !isHighlight && (tag.contains(".popup") || view instanceof ViewGroup);
        boolean nextStyledAncestor = styledAncestorBubble;
        if (isPopupBubble) {
            if (!styledAncestorBubble) {
                if (!session.savedProps.containsKey(view)) {
                    session.savedProps.put(view, new SavedViewProps(view));
                }
                if (view != popupRoot && view.getParent() instanceof ViewGroup parent) {
                    if (!session.savedClipChildren.containsKey(parent)) {
                        session.savedClipChildren.put(parent, parent.getClipChildren());
                    }
                    if (parent.getClipChildren()) {
                        parent.setClipChildren(false);
                    }
                }
                view.setBackgroundTintList(null);
                view.setClipToOutline(false);
                view.setOutlineProvider(null);
                view.setElevation(0f);
                view.setStateListAnimator(null);

                MinimalPopupDrawable card;
                if (bg instanceof MinimalPopupDrawable existing) {
                    card = existing;
                } else {
                    Rect pad = new Rect();
                    boolean hasPad = bg.getPadding(pad);
                    card = new MinimalPopupDrawable(bg, density, pad, hasPad);
                    view.setBackground(card);
                }
                card.update(
                        separateWindow ? palette.popupFill : palette.popupInlineFill,
                        palette.popupHighlightFill,
                        lineAlpha,
                        innerGlowAlpha,
                        radiusPx,
                        palette.dark,
                        0);
                syncSeparateWindowBlur(view, card, radiusPx, cfg, separateWindow);
                nextStyledAncestor = true;
            } else if (!(bg instanceof MinimalPopupDrawable)) {
                // Prevent stacked translucent glass fills on nested popup wrapper containers.
                if (!session.savedClearedBgs.containsKey(view)) {
                    session.savedClearedBgs.put(view, bg);
                }
                if (!session.savedProps.containsKey(view)) {
                    session.savedProps.put(view, new SavedViewProps(view));
                }
                view.setBackground(null);
                view.setBackgroundTintList(null);
                view.setElevation(0f);
            }
        }

        if (view instanceof TextView tv && !isHighlight) {
            if (!session.savedTextColors.containsKey(tv)) {
                ColorStateList orig = tv.getTextColors();
                if (orig != null) {
                    session.savedTextColors.put(tv, orig);
                }
            }
            if (tv.getCurrentTextColor() != palette.popupText) {
                tv.setTextColor(palette.popupText);
            }
        }

        if (view instanceof ViewGroup group) {
            for (int i = 0, c = group.getChildCount(); i < c; i++) {
                stylePopupTree(
                        group.getChildAt(i), popupRoot, session, cfg, palette, density, radiusPx,
                        lineAlpha, innerGlowAlpha, separateWindow, nextStyledAncestor, isHighlight);
            }
        }
    }

    private static void restorePopupTree(View view, PopupSession session) {
        if (view == null) return;
        restoreViewDrawablesRecursive(view);
        for (Map.Entry<View, Drawable> e : session.savedClearedBgs.entrySet()) {
            View v = e.getKey();
            Drawable orig = e.getValue();
            if (v != null && orig != null && v.getBackground() == null) {
                try { v.setBackground(orig); } catch (Throwable ignored) { }
            }
        }
        session.savedClearedBgs.clear();

        for (Map.Entry<ViewGroup, Boolean> e : session.savedClipChildren.entrySet()) {
            ViewGroup vg = e.getKey();
            Boolean orig = e.getValue();
            if (vg != null && orig != null) {
                try { vg.setClipChildren(orig); } catch (Throwable ignored) { }
            }
        }
        session.savedClipChildren.clear();

        for (Map.Entry<View, SavedViewProps> e : session.savedProps.entrySet()) {
            View v = e.getKey();
            SavedViewProps p = e.getValue();
            if (v == null || p == null) continue;
            try {
                v.setBackgroundTintList(p.bgTint);
                v.setClipToOutline(p.clipToOutline);
                v.setOutlineProvider(p.outlineProvider);
                v.setElevation(p.elevation);
                v.setStateListAnimator(p.stateListAnimator);
            } catch (Throwable ignored) { }
        }
        session.savedProps.clear();

        for (Map.Entry<TextView, ColorStateList> e : session.savedTextColors.entrySet()) {
            TextView tv = e.getKey();
            ColorStateList csl = e.getValue();
            if (tv == null || csl == null) continue;
            try {
                tv.setTextColor(csl);
            } catch (Throwable ignored) { }
        }
        session.savedTextColors.clear();
    }

    private static void restoreViewDrawablesRecursive(View view) {
        if (view == null) return;
        Drawable bg = view.getBackground();
        if (bg instanceof MinimalPopupDrawable popup) {
            popup.releaseBlur();
            view.setBackground(popup.getOriginal());
        }
        if (view instanceof ViewGroup group) {
            for (int i = 0, c = group.getChildCount(); i < c; i++) {
                restoreViewDrawablesRecursive(group.getChildAt(i));
            }
        }
    }

    private static void releasePopupBlurRecursive(View view) {
        if (view == null) return;
        if (view.getBackground() instanceof MinimalPopupDrawable popup) {
            popup.releaseBlur();
        }
        if (view instanceof ViewGroup group) {
            for (int i = 0, c = group.getChildCount(); i < c; i++) {
                releasePopupBlurRecursive(group.getChildAt(i));
            }
        }
    }

    private static void setPopupBlurVisibleRecursive(View view, boolean visible) {
        if (view == null) return;
        if (view.getBackground() instanceof MinimalPopupDrawable popup) {
            popup.setBlurVisible(visible);
        }
        if (view instanceof ViewGroup group) {
            for (int i = 0, c = group.getChildCount(); i < c; i++) {
                setPopupBlurVisibleRecursive(group.getChildAt(i), visible);
            }
        }
    }

    private static boolean isSeparatePopupWindow(View popupView) {
        if (popupView == null) return false;
        try {
            View root = popupView.getRootView();
            if (root != null && root.getLayoutParams() instanceof WindowManager.LayoutParams lp) {
                return lp.type != WindowManager.LayoutParams.TYPE_INPUT_METHOD;
            }
        } catch (Throwable ignored) { }
        return false;
    }

    private static void ensureSeparateWindowTranslucent(View popupView) {
        try {
            View root = popupView.getRootView();
            if (root != null && root.isAttachedToWindow()
                    && root.getLayoutParams() instanceof WindowManager.LayoutParams lp
                    && lp.format == PixelFormat.OPAQUE) {
                lp.format = PixelFormat.TRANSLUCENT;
                WindowManager wm = popupView.getContext().getSystemService(WindowManager.class);
                if (wm != null) {
                    wm.updateViewLayout(root, lp);
                }
            }
        } catch (Throwable ignored) { }
    }

    private static void syncSeparateWindowBlur(
            View host,
            MinimalPopupDrawable card,
            float radiusPx,
            GlassVisualConfig cfg,
            boolean separateWindow) {
        if (!separateWindow || !cfg.isPopupBlurAvailable()
                || Build.VERSION.SDK_INT < 31 || sBlurApiMissing) {
            card.releaseBlur();
            return;
        }
        int rawBlur = XiaomiHyperMaterial.computeBlurRadiusPx(host.getContext(), cfg.glassBlur);
        if (rawBlur <= 0) {
            card.releaseBlur();
            return;
        }
        Object root = getViewRootImpl(host);
        if (root == null) return;
        int blurPx = Math.max(4, Math.min(72, Math.round(rawBlur * 0.70f)));
        boolean showNow = host.getVisibility() == View.VISIBLE && host.isShown();
        if (card.hasActiveBlurForRoot(root)) {
            card.updateBlur(blurPx, radiusPx, showNow);
            return;
        }
        Drawable blur = createBackgroundBlurDrawable(root, blurPx, radiusPx);
        if (blur != null) {
            card.attachBlur(blur, root, blurPx, radiusPx);
            if (!showNow) {
                card.setBlurVisible(false);
            }
            host.postOnAnimation(() -> {
                if (host.isAttachedToWindow()) host.invalidate();
            });
        }
    }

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

    private static Drawable createBackgroundBlurDrawable(Object viewRoot, int blurPx, float cornerPx) {
        if (viewRoot == null || sBlurApiMissing) return null;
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
            ensureBlurMethods(blur);
            if (sBlurSetRadius != null) sBlurSetRadius.invoke(blur, blurPx);
            if (sBlurSetCorners4 != null) {
                sBlurSetCorners4.invoke(blur, cornerPx, cornerPx, cornerPx, cornerPx);
            } else if (sBlurSetCorner1 != null) {
                sBlurSetCorner1.invoke(blur, cornerPx);
            }
            blur.setAlpha(255);
            blur.setVisible(true, false);
            return blur;
        } catch (NoSuchMethodException missing) {
            sBlurApiMissing = true;
            return null;
        } catch (Throwable ignored) {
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
    }

    private static int scaleAlpha(int argb, float factor) {
        int a = Math.round(((argb >>> 24) & 0xFF) * Math.max(0f, Math.min(1f, factor)));
        return (a << 24) | (argb & 0x00FFFFFF);
    }

    private static final class PopupSession {
        final WeakReference<View> viewRef;
        final WeakHashMap<View, SavedViewProps> savedProps = new WeakHashMap<>();
        final WeakHashMap<View, Drawable> savedClearedBgs = new WeakHashMap<>();
        final WeakHashMap<TextView, ColorStateList> savedTextColors = new WeakHashMap<>();
        final WeakHashMap<ViewGroup, Boolean> savedClipChildren = new WeakHashMap<>();
        final Runnable verifyRunnable;
        View.OnLayoutChangeListener layoutListener;
        boolean styled;
        boolean animatingPopIn;
        boolean lastDark;
        boolean lastBlurAvailable;
        int lastVersion = -1;

        PopupSession(View popupView) {
            this.viewRef = new WeakReference<>(popupView);
            this.verifyRunnable = () -> {
                View v = this.viewRef.get();
                if (v == null || !v.isAttachedToWindow() || v.getVisibility() != View.VISIBLE || !v.isShown()) {
                    return;
                }
                try {
                    applyPopupBehavior(v, this, false, false);
                } catch (Throwable ignored) { }
            };
        }
    }

    private static final class SavedViewProps {
        final ColorStateList bgTint;
        final boolean clipToOutline;
        final ViewOutlineProvider outlineProvider;
        final float elevation;
        final StateListAnimator stateListAnimator;

        SavedViewProps(View v) {
            this.bgTint = v.getBackgroundTintList();
            this.clipToOutline = v.getClipToOutline();
            this.outlineProvider = v.getOutlineProvider();
            this.elevation = v.getElevation();
            this.stateListAnimator = v.getStateListAnimator();
        }
    }

    /**
     * Zero-allocation AGSL liquid-glass popup card drawable for key-preview and long-press popups.
     * Renders translucent {@link GlassContourShader#STYLE_POPUP} optical bevels + specular rim +
     * soft outer drop shadow clipped strictly outside the card interior, plus optional cross-window
     * {@code BackgroundBlurDrawable} when hosted in a standalone popup window.
     */
    private static final class MinimalPopupDrawable extends Drawable {
        private final Drawable original;
        private final float density;
        private final Rect padding = new Rect();
        private final boolean hasPadding;

        private final Paint bitmapPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint highlightPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF cardRect = new RectF();
        private final RectF shadowRect = new RectF();
        private final Path clipOutPath = new Path();

        private Drawable sfBlur;
        private WeakReference<Object> blurRootRef;
        private int blurRadiusPx;
        private float blurCornerPx;
        private boolean blurVisible;
        private boolean blurDrawBroken;

        private int fillColor;
        private int activeFillColor;
        private float lineAlpha;
        private float innerGlowAlpha;
        private float radiusPx;
        private boolean dark;
        private int shadowColor;
        private boolean active;
        private int masterAlpha = 255;

        MinimalPopupDrawable(Drawable original, float density, Rect originalPad, boolean hasPad) {
            this.original = original;
            this.density = density;
            if (originalPad != null) this.padding.set(originalPad);
            this.hasPadding = hasPad;
            shadowPaint.setStyle(Paint.Style.FILL);
            highlightPaint.setStyle(Paint.Style.FILL);
        }

        Drawable getOriginal() {
            return original;
        }

        boolean hasActiveBlurForRoot(Object root) {
            if (sfBlur == null || blurDrawBroken || blurRootRef == null) return false;
            Object held = blurRootRef.get();
            return held != null && held == root;
        }

        void attachBlur(Drawable blur, Object root, int radius, float cornerPx) {
            releaseBlur();
            this.sfBlur = blur;
            this.blurRootRef = new WeakReference<>(root);
            this.blurRadiusPx = radius;
            this.blurCornerPx = cornerPx;
            this.blurVisible = true;
            this.blurDrawBroken = false;
            Rect b = getBounds();
            if (!b.isEmpty()) {
                try { blur.setBounds(b); } catch (Throwable ignored) { }
            }
            invalidateSelf();
        }

        void updateBlur(int radius, float cornerPx, boolean visible) {
            if (sfBlur == null || blurDrawBroken) return;
            ensureBlurMethods(sfBlur);
            if (this.blurRadiusPx != radius && sBlurSetRadius != null) {
                this.blurRadiusPx = radius;
                try { sBlurSetRadius.invoke(sfBlur, radius); } catch (Throwable ignored) { }
            }
            if (Math.abs(this.blurCornerPx - cornerPx) > 0.5f) {
                this.blurCornerPx = cornerPx;
                try {
                    if (sBlurSetCorners4 != null) {
                        sBlurSetCorners4.invoke(sfBlur, cornerPx, cornerPx, cornerPx, cornerPx);
                    } else if (sBlurSetCorner1 != null) {
                        sBlurSetCorner1.invoke(sfBlur, cornerPx);
                    }
                } catch (Throwable ignored) { }
            }
            setBlurVisible(visible);
        }

        void setBlurVisible(boolean visible) {
            if (sfBlur == null) return;
            if (this.blurVisible != visible) {
                this.blurVisible = visible;
                try { sfBlur.setVisible(visible, false); } catch (Throwable ignored) { }
            }
        }

        void releaseBlur() {
            if (sfBlur != null) {
                if (sBlurSetRadius != null) {
                    try { sBlurSetRadius.invoke(sfBlur, 0); } catch (Throwable ignored) { }
                }
                try { sfBlur.setVisible(false, false); } catch (Throwable ignored) { }
                sfBlur = null;
            }
            blurRootRef = null;
            blurVisible = false;
        }

        void update(
                int fillColor,
                int activeFillColor,
                float lineAlpha,
                float innerGlowAlpha,
                float radiusPx,
                boolean dark,
                int shadowColor) {
            if (this.fillColor == fillColor
                    && this.activeFillColor == activeFillColor
                    && Math.abs(this.lineAlpha - lineAlpha) < 0.005f
                    && Math.abs(this.innerGlowAlpha - innerGlowAlpha) < 0.005f
                    && Math.abs(this.radiusPx - radiusPx) < 0.25f
                    && this.dark == dark
                    && this.shadowColor == shadowColor) {
                return;
            }
            this.fillColor = fillColor;
            this.activeFillColor = activeFillColor;
            this.lineAlpha = lineAlpha;
            this.innerGlowAlpha = innerGlowAlpha;
            this.radiusPx = radiusPx;
            this.dark = dark;
            this.shadowColor = shadowColor;
            invalidateSelf();
        }

        @Override
        protected void onBoundsChange(Rect bounds) {
            super.onBoundsChange(bounds);
            if (sfBlur != null) {
                try { sfBlur.setBounds(bounds); } catch (Throwable ignored) { }
            }
        }

        @Override
        public boolean isStateful() {
            return true;
        }

        @Override
        protected boolean onStateChange(int[] state) {
            boolean nextActive = false;
            if (state != null) {
                for (int s : state) {
                    if (s == android.R.attr.state_pressed
                            || s == android.R.attr.state_selected
                            || s == android.R.attr.state_activated) {
                        nextActive = true;
                        break;
                    }
                }
            }
            if (nextActive != active) {
                active = nextActive;
                invalidateSelf();
                return true;
            }
            return false;
        }

        @Override
        public void draw(Canvas canvas) {
            if (masterAlpha <= 0) return;
            Rect b = getBounds();
            int w = b.width();
            int h = b.height();
            if (w <= 2 || h <= 2) return;

            float effR = Math.min(radiusPx, Math.min(w, h) * 0.5f);
            float alphaScale = masterAlpha / 255f;
            cardRect.set(b.left, b.top, b.right, b.bottom);

            // Draw soft drop shadow strictly OUTSIDE the card so translucent glass never muddies.
            if (w > 8 && h > 8) {
                clipOutPath.rewind();
                clipOutPath.addRoundRect(cardRect, effR, effR, Path.Direction.CW);
                int shSave = canvas.save();
                try {
                    canvas.clipOutPath(clipOutPath);
                    float padOut = 2.4f * density;
                    shadowPaint.setColor(scaleAlpha(dark ? 0x30000000 : 0x1A000000, alphaScale));
                    shadowRect.set(
                            b.left - padOut * 0.35f,
                            b.top + padOut * 0.65f,
                            b.right + padOut * 0.35f,
                            b.bottom + padOut * 1.25f);
                    canvas.drawRoundRect(shadowRect, effR + padOut * 0.25f, effR + padOut * 0.25f, shadowPaint);

                    shadowPaint.setColor(scaleAlpha(dark ? 0x18000000 : 0x0C000000, alphaScale));
                    shadowRect.set(
                            b.left - padOut * 0.9f,
                            b.top + padOut * 1.0f,
                            b.right + padOut * 0.9f,
                            b.bottom + padOut * 1.9f);
                    canvas.drawRoundRect(shadowRect, effR + padOut * 0.5f, effR + padOut * 0.5f, shadowPaint);
                } finally {
                    canvas.restoreToCount(shSave);
                }
            }

            if (blurVisible && !blurDrawBroken && sfBlur != null && canvas.isHardwareAccelerated()) {
                int blurSave = canvas.save();
                try {
                    sfBlur.setBounds(b);
                    sfBlur.draw(canvas);
                } catch (Throwable ignored) {
                    blurDrawBroken = true;
                    releaseBlur();
                } finally {
                    canvas.restoreToCount(blurSave);
                }
            }

            // bitmapPaint already carries masterAlpha & ColorFilter (applied once by GlassContourShader
            // on both HW AGSL and cached software paths), and shadowColor=0 prevents double light shadow.
            int save = canvas.save();
            canvas.translate(b.left, b.top);
            GlassContourShader.drawPopupSurface(
                    canvas,
                    bitmapPaint,
                    w,
                    h,
                    effR,
                    density,
                    fillColor,
                    lineAlpha,
                    innerGlowAlpha,
                    dark,
                    0);
            canvas.restoreToCount(save);

            if (active && (activeFillColor >>> 24) > 0) {
                highlightPaint.setColor(scaleAlpha(activeFillColor, alphaScale));
                canvas.drawRoundRect(cardRect, effR, effR, highlightPaint);
            }
        }

        @Override
        public boolean getPadding(Rect pad) {
            if (hasPadding) {
                pad.set(padding);
                return true;
            }
            return super.getPadding(pad);
        }

        @Override
        public void setAlpha(int alpha) {
            int clamped = Math.max(0, Math.min(255, alpha));
            if (clamped != masterAlpha) {
                masterAlpha = clamped;
                bitmapPaint.setAlpha(clamped);
                if (sfBlur != null) {
                    try { sfBlur.setAlpha(clamped); } catch (Throwable ignored) { }
                }
                invalidateSelf();
            }
        }

        @Override
        public int getAlpha() {
            return masterAlpha;
        }

        @Override
        public void setColorFilter(ColorFilter colorFilter) {
            bitmapPaint.setColorFilter(colorFilter);
            highlightPaint.setColorFilter(colorFilter);
            invalidateSelf();
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }
}
