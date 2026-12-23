package io.github.leekin2.xgboard.visual;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;

/**
 * Vibrant Monet or custom-accent Enter / Search / Action button drawable with AGSL optical bevel,
 * zero-GC neighbor rim glow, and crisp white fingertip spotlight.
 */
public final class GlassActionKeyDrawable extends Drawable implements GlassKeyEffectTarget {
    private final Drawable original;
    private final float density;
    private final Rect inset = new Rect();
    private final Rect padding = new Rect();
    private final boolean hasPadding;
    private final Paint bitmapPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint pressWashPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private int accentArgb;
    private float cornerRadiusPx;
    private float lineAlpha;
    private boolean dark;
    private int configVersion;

    private boolean isPressed;
    private int masterAlpha = 255;
    private float spotlightProgress;
    private float spotlightRadiusPx;
    private float spotlightLocalX = -1f;
    private float spotlightLocalY = -1f;
    private boolean hasSpotlightLocal;
    private float hotspotX = -1f;
    private float hotspotY = -1f;
    private boolean hasHotspot;

    private float neighborGlowProgress;
    private float neighborLightX;
    private float neighborLightY;
    private float neighborRadiusPx;

    private Path clipPath;
    private int clipW = -1;
    private int clipH = -1;
    private float clipR = -1f;

    public GlassActionKeyDrawable(
            Drawable original,
            float density,
            Rect visualInset,
            Rect originalPadding,
            boolean hasOriginalPadding) {
        this.original = original;
        this.density = density;
        if (visualInset != null) {
            this.inset.set(visualInset);
        }
        if (originalPadding != null) {
            this.padding.set(originalPadding);
        }
        this.hasPadding = hasOriginalPadding;
    }

    public Drawable getOriginal() {
        return original;
    }

    public void updateInset(Rect visualInset) {
        int l = visualInset != null ? visualInset.left : 0;
        int t = visualInset != null ? visualInset.top : 0;
        int r = visualInset != null ? visualInset.right : 0;
        int b = visualInset != null ? visualInset.bottom : 0;
        if (inset.left == l && inset.top == t && inset.right == r && inset.bottom == b) {
            return;
        }
        inset.set(l, t, r, b);
        clipW = -1;
        invalidateSelf();
    }

    public void updateStyle(
            int accentArgb,
            float cornerRadiusPx,
            float lineAlpha,
            boolean dark,
            int configVersion) {
        if (this.accentArgb == accentArgb
                && Math.abs(this.cornerRadiusPx - cornerRadiusPx) < 0.25f
                && Math.abs(this.lineAlpha - lineAlpha) < 0.005f
                && this.dark == dark
                && this.configVersion == configVersion) {
            return;
        }
        this.accentArgb = accentArgb;
        this.cornerRadiusPx = cornerRadiusPx;
        this.lineAlpha = lineAlpha;
        this.dark = dark;
        this.configVersion = configVersion;
        clipW = -1;
        invalidateSelf();
    }

    @Override
    public void setSpotlightState(float alpha, float localX, float localY, float radiusPx) {
        float clamped = Math.max(0f, Math.min(1f, Float.isNaN(alpha) ? 0f : alpha));
        boolean hasLocal = !Float.isNaN(localX) && !Float.isInfinite(localX)
                && !Float.isNaN(localY) && !Float.isInfinite(localY);
        float nextX = hasLocal ? localX : -1f;
        float nextY = hasLocal ? localY : -1f;
        if (clamped <= 0.002f && this.spotlightProgress <= 0.002f) {
            return;
        }
        if (Math.abs(this.spotlightProgress - clamped) < 0.002f
                && Math.abs(this.spotlightRadiusPx - radiusPx) < 1f
                && this.hasSpotlightLocal == hasLocal
                && (!hasLocal || (Math.abs(this.spotlightLocalX - nextX) < 1.5f
                && Math.abs(this.spotlightLocalY - nextY) < 1.5f))) {
            return;
        }
        this.spotlightProgress = clamped;
        this.spotlightRadiusPx = radiusPx;
        this.spotlightLocalX = nextX;
        this.spotlightLocalY = nextY;
        this.hasSpotlightLocal = hasLocal;
        invalidateSelf();
    }

    @Override
    public void setNeighborGlowState(float alpha, float sourceLocalX, float sourceLocalY, float radiusPx) {
        float clamped = Math.max(0f, Math.min(1f, Float.isNaN(alpha) ? 0f : alpha));
        if (clamped <= 0.002f && this.neighborGlowProgress <= 0.002f) {
            return;
        }
        if (Math.abs(this.neighborGlowProgress - clamped) < 0.003f
                && Math.abs(this.neighborLightX - sourceLocalX) < 1.5f
                && Math.abs(this.neighborLightY - sourceLocalY) < 1.5f) {
            return;
        }
        this.neighborGlowProgress = clamped;
        this.neighborLightX = sourceLocalX;
        this.neighborLightY = sourceLocalY;
        this.neighborRadiusPx = radiusPx;
        invalidateSelf();
    }

    @Override
    public void setHotspotCoords(float x, float y) {
        boolean valid = !Float.isNaN(x) && !Float.isInfinite(x)
                && !Float.isNaN(y) && !Float.isInfinite(y);
        this.hasHotspot = valid;
        this.hotspotX = valid ? x : -1f;
        this.hotspotY = valid ? y : -1f;
    }

    @Override
    public void clearDynamicEffects() {
        boolean dirty = spotlightProgress > 0f || neighborGlowProgress > 0f || isPressed;
        spotlightProgress = 0f;
        spotlightLocalX = -1f;
        spotlightLocalY = -1f;
        hasSpotlightLocal = false;
        hotspotX = -1f;
        hotspotY = -1f;
        hasHotspot = false;
        neighborGlowProgress = 0f;
        isPressed = false;
        if (dirty) {
            invalidateSelf();
        }
    }

    @Override
    public void setHotspot(float x, float y) {
        super.setHotspot(x, y);
        setHotspotCoords(x, y);
        try {
            GlassMotionRuntime.onDrawableHotspot(this, null, x, y);
        } catch (Throwable ignored) { }
    }

    @Override
    public boolean isStateful() {
        return true;
    }

    @Override
    protected boolean onStateChange(int[] state) {
        boolean pressed = false;
        if (state != null) {
            for (int s : state) {
                if (s == android.R.attr.state_pressed) {
                    pressed = true;
                    break;
                }
            }
        }
        if (pressed != this.isPressed) {
            this.isPressed = pressed;
            try {
                GlassMotionRuntime.onDrawableStatePressed(this, pressed);
            } catch (Throwable ignored) { }
            invalidateSelf();
            return true;
        }
        return false;
    }

    @Override
    public void draw(Canvas canvas) {
        if (masterAlpha <= 0) return;
        Rect b = getBounds();
        int left = b.left + inset.left;
        int top = b.top + inset.top;
        int right = b.right - inset.right;
        int bottom = b.bottom - inset.bottom;
        int w = right - left;
        int h = bottom - top;
        if (w <= 1 || h <= 1) return;

        float effRadius = Math.min(cornerRadiusPx, Math.min(w, h) * 0.5f);
        int fill = isPressed ? GlassHctColor.darken(accentArgb, 0.08f) : accentArgb;
        float alphaFrac = masterAlpha / 255f;

        int saved = canvas.save();
        canvas.translate(left, top);
        try {
            GlassContourShader.drawHardwareOrCached(
                    canvas, bitmapPaint, w, h, effRadius, effRadius, density,
                    GlassContourShader.STYLE_ACTION,
                    fill, lineAlpha, 0f, dark, 0);

            // Directional neighbor rim glow along the side facing an adjacent pressed key (0-GC AGSL).
            float effNeighbor = neighborGlowProgress * alphaFrac;
            if (effNeighbor > 0.004f && neighborRadiusPx > 1f) {
                boolean isFullPill = effRadius >= Math.min(w, h) * 0.5f - 0.75f;
                float cornerWeight = isFullPill ? 2.0f : 2.85f;
                Path fallbackClip = (canvas.isHardwareAccelerated()
                        && GlassSpotlightShader.isNeighborAgslAvailable())
                        ? null : ensureClipPath(w, h, effRadius);
                GlassSpotlightShader.drawNeighborGlow(
                        canvas, fallbackClip, w, h, effRadius, effRadius, cornerWeight,
                        neighborLightX - left, neighborLightY - top,
                        effNeighbor, neighborRadiusPx, density, dark, true);
            }

            float pressIntensity = Math.max(spotlightProgress, isPressed ? 0.50f : 0f);
            if (pressIntensity > 0.005f) {
                Path path = ensureClipPath(w, h, effRadius);
                int washAlpha = Math.round(pressIntensity * alphaFrac * 34f);
                if (washAlpha > 0) {
                    pressWashPaint.setColor(Color.argb(washAlpha, 255, 255, 255));
                    canvas.drawPath(path, pressWashPaint);
                }

                float effSpot = spotlightProgress * alphaFrac;
                if (effSpot > 0.005f && spotlightRadiusPx > 1f) {
                    float hx;
                    float hy;
                    if (hasSpotlightLocal) {
                        hx = spotlightLocalX - left;
                        hy = spotlightLocalY - top;
                    } else if (hasHotspot) {
                        hx = hotspotX - left;
                        hy = hotspotY - top;
                    } else {
                        hx = w * 0.5f;
                        hy = h * 0.5f;
                    }
                    hx = Math.max(0f, Math.min(w, hx));
                    hy = Math.max(0f, Math.min(h, hy));
                    GlassSpotlightShader.drawSpotlight(
                            canvas, path, w, h, hx, hy,
                            effSpot, spotlightRadiusPx,
                            true, Color.WHITE);
                }
            }
        } catch (Throwable ignored) {
            // Never escape View draw traversal.
        } finally {
            canvas.restoreToCount(saved);
        }
    }

    private Path ensureClipPath(int w, int h, float r) {
        if (clipPath == null) {
            clipPath = new Path();
            clipW = -1;
        }
        if (clipW != w || clipH != h || Math.abs(clipR - r) > 0.25f) {
            GlassContourShader.populateRoundedPathPublic(clipPath, w, h, r, r);
            clipW = w;
            clipH = h;
            clipR = r;
        }
        return clipPath;
    }

    @Override
    public int getIntrinsicWidth() {
        return original != null ? original.getIntrinsicWidth() : -1;
    }

    @Override
    public int getIntrinsicHeight() {
        return original != null ? original.getIntrinsicHeight() : -1;
    }

    @Override
    public int getMinimumWidth() {
        return original != null ? original.getMinimumWidth() : super.getMinimumWidth();
    }

    @Override
    public int getMinimumHeight() {
        return original != null ? original.getMinimumHeight() : super.getMinimumHeight();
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
    public void getOutline(Outline outline) {
        Rect b = getBounds();
        int left = b.left + inset.left;
        int top = b.top + inset.top;
        int right = b.right - inset.right;
        int bottom = b.bottom - inset.bottom;
        if (right > left && bottom > top) {
            float r = Math.min(cornerRadiusPx, Math.min(right - left, bottom - top) * 0.5f);
            outline.setRoundRect(left, top, right, bottom, r);
            outline.setAlpha(((accentArgb >>> 24) / 255f) * (masterAlpha / 255f));
        } else {
            outline.setEmpty();
        }
    }

    @Override
    public void setAlpha(int alpha) {
        int clamped = Math.max(0, Math.min(255, alpha));
        if (clamped != masterAlpha) {
            masterAlpha = clamped;
            bitmapPaint.setAlpha(clamped);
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
        pressWashPaint.setColorFilter(colorFilter);
        invalidateSelf();
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
