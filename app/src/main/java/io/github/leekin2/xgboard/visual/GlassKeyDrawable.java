package io.github.leekin2.xgboard.visual;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

/**
 * Liquid-glass keycap, toolbar pill, chip, and popup drawable with hardware AGSL contour bevels,
 * zero-GC neighbor proximity glow, fingertip spotlight, and centered 7-bar spacebar waveform with
 * subtle colorful ambient glow.
 */
public final class GlassKeyDrawable extends Drawable implements GlassKeyEffectTarget {
    public static final int ROLE_LETTER = 0;
    public static final int ROLE_MODIFIER = 1;
    public static final int ROLE_SPACE = 2;
    public static final int ROLE_CIRCLE_PILL = 3;
    public static final int ROLE_CHIP = 4;
    public static final int ROLE_POPUP = 5;

    public static final int SPACE_EMBLEM_NONE = 0;
    public static final int SPACE_EMBLEM_WAVEFORM = 1;
    public static final int SPACE_EMBLEM_G_LOGO = 2;

    private static final float[] WAVEFORM_RATIOS = {0.18f, 0.50f, 1.00f, 0.68f, 0.30f, 0.50f, 0.18f};
    private static final float[] WAVE_GLOW_POS = {0f, 0.22f, 0.50f, 0.78f, 1f};

    private final Drawable original;
    private final int role;
    private final float density;
    private final Rect inset = new Rect();
    private final Rect padding = new Rect();
    private final boolean hasPadding;
    private final Paint bitmapPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint pressWashPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint waveformPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint waveGlowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint gLogoPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint popupShadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF waveBarRect = new RectF();
    private final RectF waveGlowRect = new RectF();
    private final RectF shadowRectF = new RectF();
    private final Path gLogoPath = new Path();
    private final RectF gLogoOuterRect = new RectF();
    private final RectF gLogoInnerRect = new RectF();

    private int fillArgb;
    private int activatedFillArgb;
    private float cornerRadiusPx;
    private float lineAlpha;
    private float innerGlowAlpha;
    private boolean dark;
    private int shadowColor;
    private int configVersion;
    private int spaceEmblemMode;
    private int maxPillHeightPx;
    private boolean forceCirclePill;
    private int pillCenterOffsetX;
    private int pillCenterOffsetY;

    private boolean stateActivated;
    private boolean forceActivated;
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

    // Cached 0-GC shader/path state for spacebar waveform glow & geometric G logo.
    private int cachedWaveW = -1;
    private int cachedWaveH = -1;
    private boolean cachedWaveDark;
    private int cachedLogoW = -1;
    private int cachedLogoH = -1;

    public GlassKeyDrawable(
            Drawable original,
            int role,
            float density,
            Rect visualInset,
            Rect originalPadding,
            boolean hasOriginalPadding) {
        this.original = original;
        this.role = role;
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

    public int getRole() {
        return role;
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
        cachedWaveW = -1;
        cachedLogoW = -1;
        invalidateSelf();
    }

    public void setPillConstraints(int maxHeightPx, boolean forceCircle) {
        int clampedH = Math.max(0, maxHeightPx);
        if (this.maxPillHeightPx == clampedH && this.forceCirclePill == forceCircle) {
            return;
        }
        this.maxPillHeightPx = clampedH;
        this.forceCirclePill = forceCircle;
        clipW = -1;
        invalidateSelf();
    }

    /** Moves the circle sideways inside its view, for keys whose icon does not sit in the middle. */
    void setPillCenterOffsetX(int offsetPx) {
        if (this.pillCenterOffsetX == offsetPx) return;
        this.pillCenterOffsetX = offsetPx;
        invalidateSelf();
    }

    /** Moves the circle up or down inside its view, as far as there is room. */
    void setPillCenterOffsetY(int offsetPx) {
        if (this.pillCenterOffsetY == offsetPx) return;
        this.pillCenterOffsetY = offsetPx;
        invalidateSelf();
    }

    public void updateStyle(
            int fillArgb,
            int activatedFillArgb,
            float cornerRadiusPx,
            float lineAlpha,
            float innerGlowAlpha,
            boolean dark,
            int shadowColor,
            boolean showSpacebarWaveform,
            int configVersion) {
        updateStyle(fillArgb, activatedFillArgb, cornerRadiusPx, lineAlpha, innerGlowAlpha,
                dark, shadowColor,
                showSpacebarWaveform ? SPACE_EMBLEM_WAVEFORM : SPACE_EMBLEM_NONE,
                configVersion);
    }

    public void updateStyle(
            int fillArgb,
            int activatedFillArgb,
            float cornerRadiusPx,
            float lineAlpha,
            float innerGlowAlpha,
            boolean dark,
            int shadowColor,
            int spaceEmblemMode,
            int configVersion) {
        if (this.fillArgb == fillArgb
                && this.activatedFillArgb == activatedFillArgb
                && Math.abs(this.cornerRadiusPx - cornerRadiusPx) < 0.25f
                && Math.abs(this.lineAlpha - lineAlpha) < 0.005f
                && Math.abs(this.innerGlowAlpha - innerGlowAlpha) < 0.005f
                && this.dark == dark
                && this.shadowColor == shadowColor
                && this.spaceEmblemMode == spaceEmblemMode
                && this.configVersion == configVersion) {
            return;
        }
        this.fillArgb = fillArgb;
        this.activatedFillArgb = activatedFillArgb;
        this.cornerRadiusPx = cornerRadiusPx;
        this.lineAlpha = lineAlpha;
        this.innerGlowAlpha = innerGlowAlpha;
        this.dark = dark;
        this.shadowColor = shadowColor;
        this.spaceEmblemMode = spaceEmblemMode;
        this.configVersion = configVersion;
        clipW = -1;
        cachedWaveW = -1;
        cachedLogoW = -1;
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

    public void setForceActivated(boolean forceActivated) {
        boolean prev = this.stateActivated || this.forceActivated;
        this.forceActivated = forceActivated;
        if ((this.stateActivated || this.forceActivated) != prev) {
            invalidateSelf();
        }
    }

    @Override
    protected boolean onStateChange(int[] state) {
        boolean pressed = false;
        boolean activated = false;
        if (state != null) {
            for (int s : state) {
                if (s == android.R.attr.state_pressed) {
                    pressed = true;
                } else if (s == android.R.attr.state_activated
                        || s == android.R.attr.state_selected
                        || s == android.R.attr.state_checked) {
                    activated = true;
                }
            }
        }
        boolean prevEffectiveAct = this.stateActivated || this.forceActivated;
        boolean pressChanged = pressed != this.isPressed;
        this.isPressed = pressed;
        this.stateActivated = activated;
        boolean nextEffectiveAct = this.stateActivated || this.forceActivated;
        boolean changed = pressChanged || (nextEffectiveAct != prevEffectiveAct);
        if (pressChanged) {
            try {
                GlassMotionRuntime.onDrawableStatePressed(this, pressed);
            } catch (Throwable ignored) { }
        }
        if (changed) {
            invalidateSelf();
        }
        return changed;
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

        int effShadowColor = role == ROLE_POPUP ? 0 : shadowColor;

        // Cap toolbar/side-bar circular pills to header height with vertical breathing room
        // (and max 43.5dp), while keeping wide labeled capsules full-width.
        // Never cap height on ROLE_CHIP so clipboard cards and multi-line chips keep full height.
        int effectiveH = h;
        if (role == ROLE_CIRCLE_PILL) {
            if (maxPillHeightPx > 0 && effectiveH > maxPillHeightPx) {
                effectiveH = maxPillHeightPx;
            }
            int vMargin = effectiveH > Math.round(20f * density)
                    ? Math.max(Math.round(2.5f * density), Math.round(effectiveH * 0.08f))
                    : Math.round(1.5f * density);
            effectiveH = Math.max(2, effectiveH - 2 * vMargin);
        }
        boolean isCirclePill = role == ROLE_CIRCLE_PILL
                && (forceCirclePill || w <= Math.round(effectiveH * 2.25f));
        if (isCirclePill) {
            int shadowReserve = GlassContourShader.computeShadowPadBottomPx(
                    w, effectiveH, density, GlassContourShader.STYLE_CIRCLE, dark, effShadowColor);
            int hMargin = w > Math.round(24f * density) ? Math.round(1.5f * density) : 0;
            int availW = Math.max(2, w - 2 * hMargin);
            int availH = Math.max(2, effectiveH - shadowReserve);
            int size = Math.min(Math.min(availW, availH), Math.round(43.5f * density));
            if (size > 0) {
                int totalH = Math.min(h, size + shadowReserve);
                int room = (w - size) / 2;
                left += room + Math.max(-room, Math.min(room, pillCenterOffsetX));
                int roomY = (h - totalH) / 2;
                top += roomY + Math.max(-roomY, Math.min(roomY, pillCenterOffsetY));
                w = size;
                h = totalH;
            }
        } else if (role == ROLE_CIRCLE_PILL) {
            int maxH = Math.min(effectiveH, Math.round(43.5f * density));
            if (h > maxH) {
                top += (h - maxH) / 2;
                h = maxH;
            }
        }

        int style = isCirclePill
                ? GlassContourShader.STYLE_CIRCLE
                : (role == ROLE_POPUP ? GlassContourShader.STYLE_POPUP : GlassContourShader.STYLE_KEY);
        int surfaceH = GlassContourShader.computeSurfaceHeight(
                w, h, density, style, dark, effShadowColor);
        float effRadius = (isCirclePill || role == ROLE_CIRCLE_PILL)
                ? Math.min(w, surfaceH) * 0.5f
                : cornerRadiusPx;
        boolean effectiveActivated = stateActivated || forceActivated;
        int baseFill = (effectiveActivated && activatedFillArgb != 0) ? activatedFillArgb : fillArgb;
        if (baseFill == Color.TRANSPARENT && !isPressed && spotlightProgress <= 0.005f) {
            return;
        }
        float drawLineAlpha = (effectiveActivated && activatedFillArgb != 0)
                ? Math.min(1f, lineAlpha * 1.25f)
                : lineAlpha;
        float drawGlowAlpha = (effectiveActivated && activatedFillArgb != 0)
                ? Math.min(1f, innerGlowAlpha * 1.20f)
                : innerGlowAlpha;
        float alphaFrac = masterAlpha / 255f;

        int saved = canvas.save();
        canvas.translate(left, top);
        try {
            if (role == ROLE_POPUP && w > 8 && surfaceH > 8) {
                float padOut = 2.5f * density;
                popupShadowPaint.setColor(scaleAlpha(dark ? 0x38000000 : 0x1E000000, alphaFrac));
                shadowRectF.set(-padOut * 0.4f, padOut * 0.7f, w + padOut * 0.4f, surfaceH + padOut * 1.3f);
                canvas.drawRoundRect(shadowRectF, effRadius + padOut * 0.3f,
                        effRadius + padOut * 0.3f, popupShadowPaint);
                popupShadowPaint.setColor(scaleAlpha(dark ? 0x22000000 : 0x10000000, alphaFrac));
                shadowRectF.set(-padOut, padOut * 1.1f, w + padOut, surfaceH + padOut * 2.1f);
                canvas.drawRoundRect(shadowRectF, effRadius + padOut * 0.6f,
                        effRadius + padOut * 0.6f, popupShadowPaint);
            }

            GlassContourShader.drawHardwareOrCached(
                    canvas, bitmapPaint, w, h, effRadius, effRadius, density, style, baseFill,
                    drawLineAlpha, drawGlowAlpha, dark, effShadowColor);

            // Directional neighbor proximity illumination (0-GC GPU AGSL on hardware canvases).
            float effNeighbor = neighborGlowProgress * alphaFrac;
            if (effNeighbor > 0.004f && neighborRadiusPx > 1f) {
                boolean isFullPill = effRadius >= Math.min(w, surfaceH) * 0.5f - 0.75f;
                float cornerWeight = (isCirclePill || isFullPill) ? 2.0f : 2.85f;
                Path fallbackClip = (canvas.isHardwareAccelerated()
                        && GlassSpotlightShader.isNeighborAgslAvailable())
                        ? null : ensureClipPath(w, surfaceH, effRadius);
                GlassSpotlightShader.drawNeighborGlow(
                        canvas, fallbackClip, w, surfaceH, effRadius, effRadius, cornerWeight,
                        neighborLightX - left, neighborLightY - top,
                        effNeighbor, neighborRadiusPx, density, dark, false);
            }

            // Active press wash + AGSL fingertip radial spotlight bloom.
            float pressIntensity = Math.max(spotlightProgress, isPressed ? 0.48f : 0f);
            if (pressIntensity > 0.005f) {
                Path path = ensureClipPath(w, surfaceH, effRadius);
                int washAlpha = Math.round(pressIntensity * alphaFrac * (dark ? 40f : 20f));
                if (washAlpha > 0) {
                    pressWashPaint.setColor(dark
                            ? Color.argb(washAlpha, 255, 255, 255)
                            : Color.argb(washAlpha, 0, 0, 0));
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
                        hy = surfaceH * 0.5f;
                    }
                    hx = Math.max(0f, Math.min(w, hx));
                    hy = Math.max(0f, Math.min(surfaceH, hy));
                    GlassSpotlightShader.drawSpotlight(
                            canvas, path, w, surfaceH, hx, hy,
                            effSpot, spotlightRadiusPx,
                            dark, dark ? Color.WHITE : 0xFFE6EEFF);
                }
            }

            // Centered spacebar emblem: 7-bar audio waveform OR clean geometric translucent G logo.
            if (role == ROLE_SPACE && w > 40 && surfaceH > 20) {
                if (spaceEmblemMode == SPACE_EMBLEM_WAVEFORM) {
                    drawSpacebarWaveform(canvas, w, surfaceH, pressIntensity, alphaFrac);
                } else if (spaceEmblemMode == SPACE_EMBLEM_G_LOGO) {
                    drawSpacebarGLogo(canvas, w, surfaceH, pressIntensity, alphaFrac);
                }
            }
        } catch (Throwable ignored) {
            // Never escape View draw traversal.
        } finally {
            canvas.restoreToCount(saved);
        }
    }

    static void drawWaveformEmblem(
            Canvas canvas,
            Paint glowPaint,
            Paint barPaint,
            RectF glowRect,
            RectF barRect,
            int w,
            int h,
            float density,
            boolean dark,
            float pressIntensity,
            boolean refreshShader) {
        drawWaveformEmblem(canvas, glowPaint, barPaint, glowRect, barRect,
                w, h, density, dark, pressIntensity, 1f, refreshShader);
    }

    static void drawWaveformEmblem(
            Canvas canvas,
            Paint glowPaint,
            Paint barPaint,
            RectF glowRect,
            RectF barRect,
            int w,
            int h,
            float density,
            boolean dark,
            float pressIntensity,
            float alphaFrac,
            boolean refreshShader) {
        float maxStep = 4.05f * density;
        float step = Math.min(maxStep, (w * 0.48f) / Math.max(1, WAVEFORM_RATIOS.length - 1));
        float barW = Math.min(Math.max(1.8f, 2.15f * density), Math.max(1.6f, step * 0.56f));
        float maxBarH = Math.min(h * 0.52f, 17.5f * density);
        float totalW = step * (WAVEFORM_RATIOS.length - 1);
        float startX = (w - totalW) * 0.5f;
        float cy = h * 0.5f;
        float capR = barW * 0.5f;

        float glowPadX = Math.max(18f * density, totalW * 0.95f);
        float glowHalfW = Math.min(w * 0.44f, totalW * 0.5f + glowPadX);
        float glowHalfH = Math.min(h * 0.40f, maxBarH * 0.62f);
        float gl = Math.max(2f, w * 0.5f - glowHalfW);
        float gr = Math.min(w - 2f, w * 0.5f + glowHalfW);
        if (refreshShader) {
            int[] cols = dark
                    ? new int[]{0x0038BDF8, 0xCC38BDF8, 0xE6818CF8, 0xCCF472B6, 0x00F472B6}
                    : new int[]{0x000EA5E9, 0xB80EA5E9, 0xCC6366F1, 0xB8EC4899, 0x00EC4899};
            glowPaint.setShader(new LinearGradient(
                    gl, cy, gr, cy, cols, WAVE_GLOW_POS, Shader.TileMode.CLAMP));
        }
        float glowFactor = ((dark ? 0.14f : 0.11f) + pressIntensity * (dark ? 0.24f : 0.16f)) * alphaFrac;
        glowPaint.setAlpha(Math.max(0, Math.min(255, Math.round(glowFactor * 255f))));
        glowRect.set(gl, cy - glowHalfH, gr, cy + glowHalfH);
        // Colored glow removed: it muddied the waveform on glass keys (user feedback).

        barPaint.setColor(scaleAlpha(dark ? 0xDEFFFFFF : 0xB8000000, alphaFrac));
        for (int i = 0; i < WAVEFORM_RATIOS.length; i++) {
            float bh = Math.max(barW, maxBarH * WAVEFORM_RATIOS[i]);
            float cx = startX + i * step;
            barRect.set(cx - capR, cy - bh * 0.5f, cx + capR, cy + bh * 0.5f);
            canvas.drawRoundRect(barRect, capR, capR, barPaint);
        }
    }

    private void drawSpacebarWaveform(
            Canvas canvas, int w, int h, float pressIntensity, float alphaFrac) {
        boolean refresh = cachedWaveW != w || cachedWaveH != h || cachedWaveDark != dark;
        if (refresh) {
            cachedWaveW = w;
            cachedWaveH = h;
            cachedWaveDark = dark;
        }
        drawWaveformEmblem(
                canvas, waveGlowPaint, waveformPaint, waveGlowRect, waveBarRect,
                w, h, density, dark, pressIntensity, alphaFrac, refresh);
    }

    private void drawSpacebarGLogo(
            Canvas canvas, int w, int h, float pressIntensity, float alphaFrac) {
        if (cachedLogoW != w || cachedLogoH != h) {
            cachedLogoW = w;
            cachedLogoH = h;
            buildGeometricGPath(gLogoPath, gLogoOuterRect, gLogoInnerRect, w, h, density);
        }
        float alpha = ((dark ? 0.55f : 0.48f) + pressIntensity * 0.14f) * alphaFrac;
        int a = Math.max(0, Math.min(255, Math.round(alpha * 255f)));
        gLogoPaint.setColor(dark ? ((a << 24) | 0x00FFFFFF) : (a << 24));
        canvas.drawPath(gLogoPath, gLogoPaint);
    }

    /**
     * Populates a crisp analytical geometric {@code G} glyph centered inside {@code w x h}
     * (scaled gracefully for narrow split-tablet spacebars) with zero heap allocations.
     */
    static void buildGeometricGPath(
            Path out, RectF outerRect, RectF innerRect, int w, int h, float density) {
        out.rewind();
        float size = Math.min(Math.min(h * 0.50f, 19.0f * density), w * 0.36f);
        if (size <= 4f) return;
        float cx = w * 0.5f;
        float cy = h * 0.5f;
        float outerR = size * 0.50f;
        float innerR = size * 0.30f;
        float barHalfH = size * 0.092f;
        float barTopY = cy - barHalfH;
        float barBotY = cy + barHalfH;

        outerRect.set(cx - outerR, cy - outerR, cx + outerR, cy + outerR);
        innerRect.set(cx - innerR, cy - innerR, cx + innerR, cy + innerR);

        float outerBarAngleDeg = -(float) Math.toDegrees(Math.asin(barHalfH / outerR));
        float topCutAngleDeg = 316.0f;
        float innerBarAngleDeg = (float) Math.toDegrees(Math.asin(barHalfH / innerR));

        out.moveTo(cx, barTopY);
        out.arcTo(outerRect, outerBarAngleDeg, topCutAngleDeg - outerBarAngleDeg, false);
        out.arcTo(innerRect, topCutAngleDeg, innerBarAngleDeg - topCutAngleDeg, false);
        out.lineTo(cx, barBotY);
        out.close();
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

    private static int scaleAlpha(int argb, float factor) {
        if (factor >= 0.999f) return argb;
        int a = Math.round(((argb >>> 24) & 0xFF) * Math.max(0f, Math.min(1f, factor)));
        return (a << 24) | (argb & 0x00FFFFFF);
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
            int ow = right - left;
            int oh = bottom - top;
            int effOh = oh;
            if (role == ROLE_CIRCLE_PILL) {
                if (maxPillHeightPx > 0 && effOh > maxPillHeightPx) {
                    effOh = maxPillHeightPx;
                }
                int vMargin = effOh > Math.round(20f * density)
                        ? Math.max(Math.round(2.5f * density), Math.round(effOh * 0.08f))
                        : Math.round(1.5f * density);
                effOh = Math.max(2, effOh - 2 * vMargin);
            }
            if (role == ROLE_CIRCLE_PILL && (forceCirclePill || ow <= Math.round(effOh * 2.25f))) {
                int hMargin = ow > Math.round(24f * density) ? Math.round(1.5f * density) : 0;
                int availW = Math.max(2, ow - 2 * hMargin);
                int size = Math.min(Math.min(availW, effOh), Math.round(43.5f * density));
                int cl = left + (ow - size) / 2;
                int ct = top + (oh - size) / 2;
                outline.setRoundRect(cl, ct, cl + size, ct + size, size * 0.5f);
            } else if (role == ROLE_CIRCLE_PILL) {
                int maxH = Math.min(effOh, Math.round(43.5f * density));
                if (oh > maxH) {
                    top += (oh - maxH) / 2;
                    oh = maxH;
                    bottom = top + oh;
                }
                float r = Math.min(ow, oh) * 0.5f;
                outline.setRoundRect(left, top, right, bottom, r);
            } else {
                float r = Math.min(cornerRadiusPx, Math.min(ow, oh) * 0.5f);
                outline.setRoundRect(left, top, right, bottom, r);
            }
            boolean effectiveActivated = stateActivated || forceActivated;
            int baseFill = (effectiveActivated && activatedFillArgb != 0) ? activatedFillArgb : fillArgb;
            if (masterAlpha <= 0 || (baseFill == Color.TRANSPARENT && !isPressed && spotlightProgress <= 0.005f)) {
                outline.setAlpha(0f);
            } else {
                outline.setAlpha(((baseFill >>> 24) / 255f) * (masterAlpha / 255f));
            }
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
        waveformPaint.setColorFilter(colorFilter);
        waveGlowPaint.setColorFilter(colorFilter);
        gLogoPaint.setColorFilter(colorFilter);
        popupShadowPaint.setColorFilter(colorFilter);
        invalidateSelf();
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
