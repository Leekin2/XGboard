package io.github.leekin2.xgboard;

import android.content.Context;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;
import java.lang.ref.WeakReference;
import java.util.ArrayList;

/**
 * Transparent overlay bar standing in for Gboard's toolbar or minimized voice bar.
 * Hides its siblings itself (both with and without frosted glass) and restores them on detach.
 */
public class BarOverlay extends FrameLayout {
    private static final class Covered {
        final WeakReference<View> view;
        float alpha;

        Covered(View view, float alpha) {
            this.view = new WeakReference<>(view);
            this.alpha = alpha;
        }
    }

    /** The centre of an icon, measured from the nearer side edge of the bar so it survives a rotation. */
    static final class Spot {
        final boolean fromRight;
        final float distance;

        Spot(boolean fromRight, float distance) {
            this.fromRight = fromRight;
            this.distance = distance;
        }
    }

    private final ArrayList<Covered> covered = new ArrayList<>(4);
    private final ViewTreeObserver.OnPreDrawListener keepCovered = () -> {
        cover();
        return true;
    };
    private Runnable onDetached;

    public BarOverlay(Context context) {
        super(context);
        setBackground(null);
    }

    void setOnDetached(Runnable onDetached) {
        this.onDetached = onDetached;
    }

    /** Spot for something centred at {@code centreX} in the host. The bar lies inside its padding. */
    static Spot spotIn(ViewGroup host, float centreX) {
        int width = host.getWidth() - host.getPaddingLeft() - host.getPaddingRight();
        float x = centreX - host.getPaddingLeft();
        boolean fromRight = x > width * 0.5f;
        return new Spot(fromRight, fromRight ? width - x : x);
    }

    /**
     * Where {@code view} begins inside {@code host}, in the host's own units: out[0] from its left
     * edge, out[1] from its top. Distances on the screen do not fit here, because the one-handed
     * keyboard is shown smaller as a whole. False when the view is not inside.
     */
    static boolean placeIn(ViewGroup host, View view, float[] out) {
        float x = 0f;
        float y = 0f;
        View v = view;
        while (v != null && v != host) {
            if (!(v.getParent() instanceof View parent)) return false;
            x += v.getX() - parent.getScrollX();
            y += v.getY() - parent.getScrollY();
            v = parent;
        }
        out[0] = x;
        out[1] = y;
        return v != null;
    }

    /**
     * The minimized voice bar is only as big as its content, and there a FrameLayout lets its one
     * stretched child shrink to its own content. So the bar takes the size of what it covers.
     */
    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        boolean freeWidth = MeasureSpec.getMode(widthSpec) != MeasureSpec.EXACTLY;
        boolean freeHeight = MeasureSpec.getMode(heightSpec) != MeasureSpec.EXACTLY;
        if ((freeWidth || freeHeight) && getParent() instanceof ViewGroup host) {
            int w = 0;
            int h = 0;
            for (int i = 0, n = host.getChildCount(); i < n; i++) {
                View sibling = host.getChildAt(i);
                if (sibling instanceof BarOverlay || sibling.getVisibility() == GONE) continue;
                w = Math.max(w, sibling.getMeasuredWidth());
                h = Math.max(h, sibling.getMeasuredHeight());
            }
            if (freeWidth) widthSpec = MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY);
            if (freeHeight) heightSpec = MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY);
        }
        super.onMeasure(widthSpec, heightSpec);
    }

    void mountIn(ViewGroup host) {
        layoutOverlay(host.getWidth() - host.getPaddingLeft() - host.getPaddingRight(),
                host.getHeight() - host.getPaddingTop() - host.getPaddingBottom());
        host.addView(this, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        try {
            cover();
            ViewTreeObserver vto = getViewTreeObserver();
            if (vto != null && vto.isAlive()) {
                vto.addOnPreDrawListener(keepCovered);
            }
        } catch (Throwable ignored) { }
    }

    @Override
    protected void onDetachedFromWindow() {
        try {
            ViewTreeObserver vto = getViewTreeObserver();
            if (vto != null && vto.isAlive()) {
                vto.removeOnPreDrawListener(keepCovered);
            }
        } catch (Throwable ignored) { }
        uncover();
        super.onDetachedFromWindow();
        Runnable cb = onDetached;
        if (cb != null) {
            try {
                cb.run();
            } catch (Throwable ignored) { }
        }
    }

    void cover() {
        try {
            ViewParent p = getParent();
            if (!(p instanceof ViewGroup host)) return;
            for (int i = 0, n = host.getChildCount(); i < n; i++) {
                View sibling = host.getChildAt(i);
                if (sibling == this || sibling instanceof BarOverlay) continue;
                Covered entry = findCovered(sibling);
                if (entry == null) {
                    float a = sibling.getAlpha();
                    covered.add(new Covered(sibling, a));
                    if (a != 0f) {
                        sibling.setAlpha(0f);
                    }
                } else if (sibling.getAlpha() != 0f) {
                    // Gboard updated this view while covered; restore it to visible when leaving.
                    entry.alpha = 1f;
                    sibling.setAlpha(0f);
                }
            }
        } catch (Throwable ignored) { }
    }

    void uncover() {
        try {
            for (int i = 0, n = covered.size(); i < n; i++) {
                View v = covered.get(i).view.get();
                if (v == null) continue;
                try {
                    v.setAlpha(covered.get(i).alpha);
                } catch (Throwable ignored) { }
            }
            covered.clear();
        } catch (Throwable ignored) { }
    }

    private Covered findCovered(View sibling) {
        for (int i = 0, n = covered.size(); i < n; i++) {
            if (covered.get(i).view.get() == sibling) {
                return covered.get(i);
            }
        }
        return null;
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        try {
            super.dispatchTouchEvent(ev);
        } catch (Throwable ignored) { }
        // Nothing below the overlay may receive a touch.
        return true;
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (w > 0 && h > 0 && (w != oldw || h != oldh)) {
            post(() -> {
                try {
                    if (!isAttachedToWindow()) return;
                    int cw = getWidth();
                    int ch = getHeight();
                    if (cw > 0 && ch > 0) {
                        layoutOverlay(cw, ch);
                    }
                } catch (Throwable ignored) { }
            });
        }
    }

    /** Subclasses override to position icons and content for the overlay's current size. */
    protected void layoutOverlay(int barW, int barH) { }

    static int iconSide(Context ctx, int barH) {
        return Math.min(BarIcon.dp(ctx, 44f), barH);
    }

    /** Places an icon over the former spot of a header key, vertically centred. */
    static int placeIcon(View icon, int barW, int barH, Spot spot) {
        int side = iconSide(icon.getContext(), barH);
        int top = (barH - side) / 2;
        float cx = spot.fromRight ? barW - spot.distance : spot.distance;
        int left = BarIcon.clampInt(Math.round(cx - side * 0.5f), 0, Math.max(0, barW - side));
        if (icon.getLayoutParams() instanceof LayoutParams lp) {
            if (lp.gravity != (Gravity.TOP | Gravity.LEFT)
                    || lp.width != side
                    || lp.height != side
                    || lp.leftMargin != left
                    || lp.topMargin != top) {
                lp.gravity = Gravity.TOP | Gravity.LEFT;
                lp.width = side;
                lp.height = side;
                lp.leftMargin = left;
                lp.topMargin = top;
                icon.setLayoutParams(lp);
            }
        }
        return left;
    }
}
