package io.github.leekin2.xgboard;

import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.BlendModeColorFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuffColorFilter;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.TextView;
import io.github.leekin2.xgboard.visual.GlassVectorIcons;
import io.github.leekin2.xgboard.xiaomi.XiaomiStrings;
import java.lang.ref.WeakReference;
import java.lang.reflect.Method;

/**
 * Self-drawn vector icon button for header/voice bar controls. Tracks the tint of an anchor
 * Gboard key so its colour stays in sync with light, dark and dynamic themes.
 */
final class BarIcon extends View {
    private static final int FALLBACK_DARK_COLOR = 0xFFE3E3E3;
    private static final int FALLBACK_LIGHT_COLOR = 0xFF444746;

    private static volatile Method porterDuffGetColor;
    private static volatile boolean porterDuffChecked;

    enum Symbol {
        CANCEL, PAUSE, RESUME, DONE, SPARKLE
    }

    private final Symbol symbol;
    private final float density;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RippleDrawable ripple;
    private int iconColor;

    private WeakReference<View> anchorRef = new WeakReference<>(null);
    private WeakReference<ImageView> trackedImage = new WeakReference<>(null);
    private WeakReference<TextView> trackedText = new WeakReference<>(null);
    private WeakReference<ColorStateList> lastTint = new WeakReference<>(null);
    private WeakReference<ColorFilter> lastFilter = new WeakReference<>(null);
    private WeakReference<ColorFilter> lastDrawableFilter = new WeakReference<>(null);

    BarIcon(Context context, Symbol symbol) {
        super(context);
        this.symbol = symbol;
        this.density = context.getResources().getDisplayMetrics().density;
        this.iconColor = resolveFallbackColor(context);

        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setStrokeWidth(2f * density);
        paint.setColor(iconColor);

        setClickable(true);
        setFocusable(true);

        GradientDrawable mask = new GradientDrawable();
        mask.setShape(GradientDrawable.OVAL);
        mask.setColor(Color.WHITE);
        ripple = new RippleDrawable(ColorStateList.valueOf(rippleColorOf(iconColor)), null, mask);
        setBackground(ripple);
    }

    static BarIcon createIconButton(Context ctx, Symbol symbol, String descKey) {
        BarIcon btn = new BarIcon(ctx, symbol);
        btn.setContentDescription(label(ctx, descKey));
        return btn;
    }

    /** Text in the phone's language; the views of a keyboard may carry that keyboard's language. */
    static String label(Context ctx, String english) {
        Context app = ctx.getApplicationContext();
        return XiaomiStrings.t(app != null ? app : ctx, english);
    }

    private static int rippleColorOf(int color) {
        return (color & 0x00FFFFFF) | (0x24 << 24);
    }

    int getIconColor() {
        return iconColor;
    }

    void setIconColor(int color) {
        if (color == iconColor) return;
        iconColor = color;
        paint.setColor(color);
        ripple.setColor(ColorStateList.valueOf(rippleColorOf(color)));
        invalidate();
    }

    void bindAnchor(View anchor) {
        if (anchor == anchorRef.get()) return;
        anchorRef = new WeakReference<>(anchor);
        refreshColorFromAnchor();
    }

    void refreshIfUnresolved() {
        if (anchorRef.get() != null && trackedImage.get() == null && trackedText.get() == null) {
            refreshColorFromAnchor();
        }
    }

    void refreshColorFromAnchor() {
        View anchor = anchorRef.get();
        trackedImage = new WeakReference<>(null);
        trackedText = new WeakReference<>(null);
        lastTint = new WeakReference<>(null);
        lastFilter = new WeakReference<>(null);
        lastDrawableFilter = new WeakReference<>(null);

        if (anchor != null) {
            ImageView iv = findFirstVisibleImage(anchor, 0);
            if (iv != null) {
                trackedImage = new WeakReference<>(iv);
                ColorStateList tint = iv.getImageTintList();
                ColorFilter cf = iv.getColorFilter();
                Drawable d = iv.getDrawable();
                ColorFilter dcf = d != null ? d.getColorFilter() : null;
                lastTint = new WeakReference<>(tint);
                lastFilter = new WeakReference<>(cf);
                lastDrawableFilter = new WeakReference<>(dcf);
                Integer color = extractImageColor(iv);
                if (color != null) {
                    setIconColor(color);
                    return;
                }
            }
            TextView tv = findFirstVisibleText(anchor, 0);
            if (tv != null) {
                trackedText = new WeakReference<>(tv);
                int c = tv.getCurrentTextColor();
                if (Color.alpha(c) > 0) {
                    setIconColor(c);
                    return;
                }
            }
        }
        setIconColor(resolveFallbackColor(getContext()));
    }

    /** Allocation-free check invoked from pre-draw to catch anchor tint changes. */
    void checkAnchorTintChanged() {
        ImageView iv = trackedImage.get();
        if (iv != null) {
            Drawable d = iv.getDrawable();
            if (iv.getVisibility() != View.VISIBLE || d == null) {
                refreshColorFromAnchor();
                return;
            }
            ColorStateList tint = iv.getImageTintList();
            ColorFilter cf = iv.getColorFilter();
            ColorFilter dcf = d.getColorFilter();
            boolean changed = tint != lastTint.get()
                    || cf != lastFilter.get()
                    || dcf != lastDrawableFilter.get();
            if (!changed) {
                int own = GlassVectorIcons.getIconColor(d);
                if (Color.alpha(own) > 0) {
                    changed = own != iconColor;
                } else if (tint != null) {
                    changed = iconColor
                            != tint.getColorForState(iv.getDrawableState(), tint.getDefaultColor());
                }
            }
            if (changed) {
                refreshColorFromAnchor();
            }
            return;
        }
        TextView tv = trackedText.get();
        if (tv != null) {
            if (tv.getVisibility() != View.VISIBLE || tv.getCurrentTextColor() != iconColor) {
                refreshColorFromAnchor();
            }
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (anchorRef.get() != null) {
            refreshColorFromAnchor();
        }
    }

    @Override
    public CharSequence getAccessibilityClassName() {
        return Button.class.getName();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;
        float cx = w * 0.5f;
        float cy = h * 0.5f;
        float d = density;
        switch (symbol) {
            case CANCEL -> {
                float r = 5.5f * d;
                canvas.drawLine(cx - r, cy - r, cx + r, cy + r, paint);
                canvas.drawLine(cx + r, cy - r, cx - r, cy + r, paint);
            }
            case PAUSE -> {
                float dx = 3.2f * d;
                float ry = 5.5f * d;
                canvas.drawLine(cx - dx, cy - ry, cx - dx, cy + ry, paint);
                canvas.drawLine(cx + dx, cy - ry, cx + dx, cy + ry, paint);
            }
            case RESUME -> {
                path.rewind();
                path.moveTo(cx - 4.0f * d, cy - 5.5f * d);
                path.lineTo(cx + 5.5f * d, cy);
                path.lineTo(cx - 4.0f * d, cy + 5.5f * d);
                path.close();
                canvas.drawPath(path, paint);
            }
            case DONE -> {
                path.rewind();
                path.moveTo(cx - 5.5f * d, cy + 0.3f * d);
                path.lineTo(cx - 1.5f * d, cy + 4.3f * d);
                path.lineTo(cx + 5.8f * d, cy - 4.2f * d);
                canvas.drawPath(path, paint);
            }
            case SPARKLE -> {
                float r = 8f * d;
                float k = 0.22f * r;
                path.rewind();
                path.moveTo(cx, cy - r);
                path.quadTo(cx + k, cy - k, cx + r, cy);
                path.quadTo(cx + k, cy + k, cx, cy + r);
                path.quadTo(cx - k, cy + k, cx - r, cy);
                path.quadTo(cx - k, cy - k, cx, cy - r);
                path.close();
                canvas.drawPath(path, paint);
            }
        }
    }

    // ---------------------------------------------------------------- colour & layout helpers

    static int resolveFallbackColor(Context ctx) {
        if (ctx != null) {
            int night = ctx.getResources().getConfiguration().uiMode
                    & Configuration.UI_MODE_NIGHT_MASK;
            if (night == Configuration.UI_MODE_NIGHT_YES) {
                return FALLBACK_DARK_COLOR;
            }
        }
        return FALLBACK_LIGHT_COLOR;
    }

    private static ImageView findFirstVisibleImage(View view, int depth) {
        if (view == null || depth > 6 || view.getVisibility() != View.VISIBLE) return null;
        if (view instanceof ImageView iv && iv.getDrawable() != null) return iv;
        if (view instanceof ViewGroup vg) {
            for (int i = 0, n = vg.getChildCount(); i < n; i++) {
                ImageView found = findFirstVisibleImage(vg.getChildAt(i), depth + 1);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static TextView findFirstVisibleText(View view, int depth) {
        if (view == null || depth > 6 || view.getVisibility() != View.VISIBLE) return null;
        if (view instanceof TextView tv) return tv;
        if (view instanceof ViewGroup vg) {
            for (int i = 0, n = vg.getChildCount(); i < n; i++) {
                TextView found = findFirstVisibleText(vg.getChildAt(i), depth + 1);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static Integer extractImageColor(ImageView iv) {
        // An icon the module drew itself carries no tint; its colour is in the drawing.
        int own = GlassVectorIcons.getIconColor(iv.getDrawable());
        if (Color.alpha(own) > 0) return own;
        ColorStateList tint = iv.getImageTintList();
        if (tint != null) {
            int c = tint.getColorForState(iv.getDrawableState(), tint.getDefaultColor());
            if (Color.alpha(c) > 0) return c;
        }
        Integer cfColor = extractColorFilter(iv.getColorFilter());
        if (cfColor != null) return cfColor;
        Drawable d = iv.getDrawable();
        if (d != null) {
            return extractColorFilter(d.getColorFilter());
        }
        return null;
    }

    private static Integer extractColorFilter(ColorFilter cf) {
        if (cf == null) return null;
        if (cf instanceof BlendModeColorFilter bmcf) {
            int c = bmcf.getColor();
            return Color.alpha(c) > 0 ? c : null;
        }
        if (cf instanceof PorterDuffColorFilter) {
            Method getter = resolvePorterDuffGetColor();
            if (getter != null) {
                try {
                    Object res = getter.invoke(cf);
                    if (res instanceof Integer c && Color.alpha(c) > 0) return c;
                } catch (Throwable ignored) { }
            }
        }
        return null;
    }

    private static Method resolvePorterDuffGetColor() {
        if (!porterDuffChecked) {
            porterDuffChecked = true;
            try {
                Method m = PorterDuffColorFilter.class.getMethod("getColor");
                m.setAccessible(true);
                porterDuffGetColor = m;
            } catch (Throwable ignored) { }
        }
        return porterDuffGetColor;
    }

    static int dp(Context ctx, float value) {
        return Math.round(value * ctx.getResources().getDisplayMetrics().density);
    }

    static int clampInt(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
