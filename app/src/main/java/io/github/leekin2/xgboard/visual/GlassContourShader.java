package io.github.leekin2.xgboard.visual;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.util.Log;
import android.util.LruCache;

/**
 * Hardware-accelerated AGSL luminous contour and frosted glass surface renderer (API 33+).
 *
 * <p>Renders super-ellipse (squircle) and circular glass fills, feathered top/bottom optical
 * bevels, 1–2px specular hairlines, and soft-light dithered inward mist with zero per-frame
 * allocations on hardware canvases. Falls back cleanly to a 4MB byte-bounded LRU bitmap cache +
 * preallocated Canvas path if a software canvas is used or if an OEM GPU driver rejects AGSL.
 */
public final class GlassContourShader {
    public static final int STYLE_KEY = 0;
    public static final int STYLE_CIRCLE = 1;
    public static final int STYLE_PANEL_TOP = 2;
    public static final int STYLE_ACTION = 3;
    public static final int STYLE_POPUP = 4;

    private static final String TAG = "XGboardVisual";
    private static final int MAX_SHADER_FAILURES = 3;
    private static final int BITMAP_CACHE_MAX_BYTES = 4 * 1024 * 1024;
    private static final int BITMAP_CACHE_MAX_ENTRY_BYTES = 1024 * 1024;

    private static final LruCache<CacheKey, Bitmap> BITMAP_CACHE =
            new LruCache<>(BITMAP_CACHE_MAX_BYTES) {
                @Override
                protected int sizeOf(CacheKey key, Bitmap value) {
                    return value != null ? Math.max(1, value.getAllocationByteCount()) : 1;
                }
            };
    private static final Object CACHE_KEY_LOCK = new Object();
    private static final CacheKey LOOKUP_KEY = new CacheKey();

    private static final Object SHADER_LOCK = new Object();
    private static final Paint AGSL_PAINT = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Paint SHADOW_PAINT = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final RectF SHADOW_RECT = new RectF();
    private static final Path SHADOW_CLIP_PATH = new Path();
    private static final Path SHADOW_SHAPE_PATH = new Path();
    private static final float[] SHADOW_RADII = new float[8];

    private static final Object FALLBACK_LOCK = new Object();
    private static final Paint FALLBACK_FILL_PAINT = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Paint FALLBACK_STROKE_PAINT = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Paint FALLBACK_GLOW_PAINT = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Path FALLBACK_PATH = new Path();
    private static final RectF FALLBACK_RECT = new RectF();
    private static final float[] FALLBACK_RADII = new float[8];
    private static final int[] FALLBACK_STROKE_COLORS = new int[3];
    private static final float[] FALLBACK_STROKE_POS = new float[3];

    static {
        FALLBACK_STROKE_PAINT.setStyle(Paint.Style.STROKE);
    }

    private static volatile boolean sShaderInitAttempted;
    private static volatile RuntimeShader sCompiledShader;
    private static int sShaderFailures;
    private static volatile boolean sAgslBroken;

    // Last applied AGSL uniform tuple (guarded by SHADER_LOCK) to skip native shader re-creation
    // across identical consecutive keycaps at 120Hz/144Hz.
    private static boolean sLastUniformsValid;
    private static float sLastW;
    private static float sLastH;
    private static float sLastTopR;
    private static float sLastBotR;
    private static float sLastCornerWeight;
    private static int sLastFillArgb;
    private static float sLastTopRimAlpha;
    private static float sLastBotRimAlpha;
    private static float sLastTopRimW;
    private static float sLastBotRimW;
    private static float sLastInnerGlowAlpha;
    private static float sLastInnerGlowDepth;
    private static float sLastSideMin;
    private static float sLastTopOnly;
    private static float sLastActionSheen;
    private static float sLastIsCircle;
    private static float sLastDarkOutlineAlpha;

    private static final String CONTOUR_AGSL = ""
            + "uniform float2 uSize;\n"
            + "uniform float uTopRadius;\n"
            + "uniform float uBottomRadius;\n"
            + "uniform float uCornerWeight;\n"
            + "uniform float4 uSurfaceColor;\n"
            + "uniform float uTopRimAlpha;\n"
            + "uniform float uBottomRimAlpha;\n"
            + "uniform float uTopRimWidth;\n"
            + "uniform float uBottomRimWidth;\n"
            + "uniform float uInnerGlowAlpha;\n"
            + "uniform float uInnerGlowDepth;\n"
            + "uniform float uSideMinFactor;\n"
            + "uniform float uTopOnly;\n"
            + "uniform float uActionSheen;\n"
            + "uniform float uIsCircle;\n"
            + "uniform float uDarkOutlineAlpha;\n"
            + "const float EPS = 1e-6;\n"
            + "float rand2(vec2 p) {\n"
            + "    return fract(sin(dot(p.yx, vec2(79.1214, 78.233))) * 43760.5453);\n"
            + "}\n"
            + "float softLight(float A, float B) {\n"
            + "    float l = B - (1.0 - 2.0 * A) * B * (1.0 - B);\n"
            + "    float h = B + (2.0 * A - 1.0) * (sqrt(max(B, 0.0)) - B);\n"
            + "    return mix(l, h, step(0.5, A));\n"
            + "}\n"
            + "float powFast(float x, float n) {\n"
            + "    x = max(x, 1e-8);\n"
            + "    return exp2(log2(x) * n);\n"
            + "}\n"
            + "float lpNorm(vec2 v, float n) {\n"
            + "    v = abs(v);\n"
            + "    float m = max(v.x, v.y);\n"
            + "    if (m < 1e-8) return 0.0;\n"
            + "    vec2 u = v / m;\n"
            + "    float s = powFast(u.x, n) + powFast(u.y, n);\n"
            + "    return m * exp2(log2(max(s, EPS)) / n);\n"
            + "}\n"
            + "float sdSquircle(vec2 p, vec2 halfSize, float r, float n) {\n"
            + "    float clampedR = clamp(r, 0.0, min(halfSize.x, halfSize.y));\n"
            + "    vec2 q = abs(p) - halfSize + vec2(clampedR);\n"
            + "    if (q.x > 0.0 && q.y > 0.0) {\n"
            + "        return lpNorm(q, max(n, 2.0)) - clampedR;\n"
            + "    }\n"
            + "    return max(q.x, q.y) - clampedR;\n"
            + "}\n"
            + "half4 main(float2 fragCoord) {\n"
            + "    float2 halfSize = max(uSize * 0.5, float2(1.0));\n"
            + "    float2 p = fragCoord - halfSize;\n"
            + "    float radius = (p.y < 0.0) ? uTopRadius : uBottomRadius;\n"
            + "    float d = sdSquircle(p, halfSize, radius, uCornerWeight);\n"
            + "    float coverage = 1.0 - smoothstep(-1.10, 0.65, d);\n"
            + "    if (coverage <= 0.001) return half4(0.0);\n"
            + "    float3 baseRgb = uSurfaceColor.rgb;\n"
            + "    float baseAlpha = uSurfaceColor.a;\n"
            + "    float ny = clamp(p.y / max(halfSize.y, 1.0), -1.0, 1.0);\n"
            + "    float nx = clamp(abs(p.x) / max(halfSize.x, 1.0), 0.0, 1.0);\n"
            + "    float yNorm = clamp(fragCoord.y / max(uSize.y, 1.0), 0.0, 1.0);\n"
            + "    float dirTop;\n"
            + "    float dirBot;\n"
            + "    if (uTopOnly > 0.5) {\n"
            + "        float cornerSpan = max(uTopRadius * 1.18, 22.0);\n"
            + "        float verticalCurveFade = 1.0 - smoothstep(0.0, cornerSpan, fragCoord.y);\n"
            + "        float stripTailFade = 1.0 - smoothstep(0.42, 0.86, yNorm);\n"
            + "        float edgeTranslucency = mix(1.0, 0.34, smoothstep(0.64, 1.0, nx));\n"
            + "        dirTop = verticalCurveFade * stripTailFade * edgeTranslucency;\n"
            + "        dirBot = 0.0;\n"
            + "    } else if (uIsCircle > 0.5) {\n"
            + "        float2 nDir = normalize(p + float2(1e-5, 0.0));\n"
            + "        float topArc = smoothstep(-0.05, 0.96, dot(nDir, normalize(float2(-0.08, -0.997))));\n"
            + "        float botArc = smoothstep(-0.08, 0.96, dot(nDir, normalize(float2(0.08, 0.997))));\n"
            + "        dirTop = mix(uSideMinFactor, 1.0, topArc);\n"
            + "        dirBot = mix(uSideMinFactor, 1.0, botArc);\n"
            + "    } else {\n"
            + "        float topY = 1.0 - smoothstep(-0.84, 0.14, ny);\n"
            + "        float botY = smoothstep(-0.14, 0.84, ny);\n"
            + "        float midVertical = (1.0 - smoothstep(0.32, 0.94, abs(ny))) * smoothstep(0.62, 0.98, nx);\n"
            + "        float sideAtten = mix(1.0, uSideMinFactor, midVertical);\n"
            + "        dirTop = topY * sideAtten;\n"
            + "        dirBot = botY * sideAtten;\n"
            + "    }\n"
            + "    float outerSoft = 1.0 - smoothstep(-2.45, 0.65, d);\n"
            + "    float topInward = smoothstep(-uTopRimWidth, -1.10, d);\n"
            + "    float topBevel = (powFast(clamp(topInward, 0.0, 1.0), 1.80) * 0.68 + topInward * 0.32) * outerSoft;\n"
            + "    float botInward = smoothstep(-uBottomRimWidth, -1.10, d);\n"
            + "    float botBevel = (powFast(clamp(botInward, 0.0, 1.0), 1.65) * 0.62 + botInward * 0.38) * outerSoft;\n"
            + "    float crispEdge = (1.0 - smoothstep(-1.55, 0.35, d)) * smoothstep(-2.45, -0.50, d);\n"
            + "    float crispTopMul = (uActionSheen > 0.5) ? 2.55 : ((uTopOnly > 0.5) ? 0.88 : 0.72);\n"
            + "    float crispBotMul = (uActionSheen > 0.5) ? 1.05 : 0.62;\n"
            + "    float crispAlpha = crispEdge * (dirTop * uTopRimAlpha * crispTopMul + dirBot * uBottomRimAlpha * crispBotMul);\n"
            + "    float rimAlpha = clamp(topBevel * dirTop * uTopRimAlpha + botBevel * dirBot * uBottomRimAlpha + crispAlpha, 0.0, 0.88);\n"
            + "    float glowBand = smoothstep(-uInnerGlowDepth, 0.0, d);\n"
            + "    float glowCurve = powFast(clamp(glowBand, 0.0, 1.0), 1.95) * 0.72 + glowBand * 0.28;\n"
            + "    float glowDir;\n"
            + "    if (uTopOnly > 0.5) {\n"
            + "        float edgeTranslucency = mix(1.0, 0.30, smoothstep(0.62, 1.0, nx));\n"
            + "        glowDir = (1.0 - smoothstep(0.02, 0.42, yNorm)) * edgeTranslucency;\n"
            + "    } else if (uIsCircle > 0.5) {\n"
            + "        glowDir = smoothstep(-0.30, 0.96, ny) * 0.96 + (1.0 - smoothstep(-0.96, 0.30, ny)) * 0.28;\n"
            + "    } else {\n"
            + "        glowDir = smoothstep(-0.22, 0.96, ny) * 0.92 + (1.0 - smoothstep(-0.96, 0.22, ny)) * 0.36;\n"
            + "    }\n"
            + "    float innerGlow = clamp(glowCurve * glowDir * uInnerGlowAlpha, 0.0, 0.40);\n"
            + "    float n = clamp((rand2(fragCoord * 0.015) - 0.5) * 0.014 + 0.5, 0.0, 1.0);\n"
            + "    innerGlow = clamp(softLight(n, innerGlow), 0.0, 0.40);\n"
            + "    float lightAlpha = clamp(rimAlpha + innerGlow * (1.0 - rimAlpha), 0.0, 1.0);\n"
            + "    float3 premulBase = baseRgb * baseAlpha;\n"
            + "    float3 premulOut = premulBase * (1.0 - lightAlpha) + float3(1.0) * lightAlpha;\n"
            + "    float outAlpha = baseAlpha + lightAlpha * (1.0 - baseAlpha);\n"
            + "    if (uDarkOutlineAlpha > 0.001) {\n"
            + "        float borderBand = (1.0 - smoothstep(-1.85, 0.35, d)) * smoothstep(-3.00, -0.45, d);\n"
            + "        float edgeWeight = mix(0.68, 1.0, smoothstep(-0.85, 0.85, ny));\n"
            + "        float darkA = clamp(borderBand * edgeWeight * uDarkOutlineAlpha, 0.0, 0.32);\n"
            + "        float3 darkRgb = float3(0.11, 0.15, 0.23);\n"
            + "        premulOut = premulOut * (1.0 - darkA) + darkRgb * darkA;\n"
            + "        outAlpha = outAlpha + darkA * (1.0 - outAlpha);\n"
            + "    }\n"
            + "    return half4(premulOut * coverage, outAlpha * coverage);\n"
            + "}\n";

    private GlassContourShader() { }

    public static void clearCache() {
        BITMAP_CACHE.evictAll();
    }

    /**
     * Computes bottom shadow reserve in pixels for light-mode keycaps/circles. Returns {@code 0}
     * for dark mode, panels, action keys, popups (which draw their own outer shadow), or tiny views.
     */
    static int computeShadowPadBottomPx(
            int width, int height, float density, int style, boolean dark, int shadowColor) {
        if (dark || shadowColor == 0 || Color.alpha(shadowColor) <= 0) return 0;
        if (style != STYLE_KEY && style != STYLE_CIRCLE) return 0;
        float safeDensity = sanitizePositive(density, 3.0f);
        if (width <= Math.ceil(safeDensity * 3.0f) || height <= Math.ceil(safeDensity * 2.5f)) {
            return 0;
        }
        int pad = Math.max(1, Math.round(safeDensity * 0.9f));
        return pad < height ? pad : 0;
    }

    /** Shared body height excluding any light-mode bottom drop shadow reserve. */
    static int computeSurfaceHeight(
            int width, int height, float density, int style, boolean dark, int shadowColor) {
        int pad = computeShadowPadBottomPx(width, height, density, style, dark, shadowColor);
        return Math.max(1, height - pad);
    }

    /**
     * Convenience 0-GC renderer for floating liquid-glass popup bubbles ({@link #STYLE_POPUP})
     * with AGSL super-ellipse top/bottom bevel, luminous hairline rim, soft inward mist, and
     * automatic Canvas/LRU fallback on software canvases or broken GPU drivers.
     */
    public static void drawPopupSurface(
            Canvas canvas,
            Paint bitmapPaint,
            int width,
            int height,
            float radiusPx,
            float density,
            int fillArgb,
            float lineAlpha,
            float innerGlowAlpha,
            boolean dark,
            int shadowColor) {
        if (canvas == null || width <= 2 || height <= 2) return;
        float safeR = sanitizeNonNeg(radiusPx);
        float safeDensity = sanitizePositive(density, 3.0f);
        drawHardwareOrCached(
                canvas,
                bitmapPaint,
                width,
                height,
                safeR,
                safeR,
                safeDensity,
                STYLE_POPUP,
                fillArgb,
                clamp01(lineAlpha),
                clamp01(innerGlowAlpha),
                dark,
                shadowColor);
    }

    /**
     * Draws via hardware-accelerated AGSL when available (zero allocations), or falls back to
     * a 4MB-bounded LRU bitmap cache / Canvas path on software canvases or broken GPU drivers.
     */
    public static void drawHardwareOrCached(
            Canvas canvas,
            Paint bitmapPaint,
            int width,
            int height,
            float topRadiusPx,
            float bottomRadiusPx,
            float density,
            int style,
            int fillArgb,
            float lineAlpha,
            float innerGlowAlpha,
            boolean dark,
            int shadowColor) {
        if (canvas == null || width <= 0 || height <= 0) return;
        int paintAlpha = bitmapPaint != null ? bitmapPaint.getAlpha() : 255;
        if (paintAlpha <= 0) return;
        ColorFilter paintFilter = bitmapPaint != null ? bitmapPaint.getColorFilter() : null;

        if (!sAgslBroken && canvas.isHardwareAccelerated()) {
            drawSurfaceToCanvasInternal(canvas, width, height, topRadiusPx, bottomRadiusPx, density,
                    style, fillArgb, lineAlpha, innerGlowAlpha, dark, shadowColor,
                    paintAlpha, paintFilter);
            return;
        }
        Bitmap cached = getOrRenderCachedSurface(
                width, height, topRadiusPx, bottomRadiusPx, density,
                style, fillArgb, lineAlpha, innerGlowAlpha, dark, shadowColor);
        if (cached != null) {
            canvas.drawBitmap(cached, 0f, 0f, bitmapPaint);
        } else {
            drawSoftwareSurfaceToCanvas(canvas, width, height, topRadiusPx, bottomRadiusPx, density,
                    style, fillArgb, lineAlpha, innerGlowAlpha, dark, shadowColor,
                    paintAlpha, paintFilter);
        }
    }

    public static void drawSurfaceToCanvas(
            Canvas canvas,
            int width,
            int height,
            float topRadiusPx,
            float bottomRadiusPx,
            float density,
            int style,
            int fillArgb,
            float lineAlpha,
            float innerGlowAlpha,
            boolean dark,
            int shadowColor) {
        drawSurfaceToCanvasInternal(canvas, width, height, topRadiusPx, bottomRadiusPx, density,
                style, fillArgb, lineAlpha, innerGlowAlpha, dark, shadowColor, 255, null);
    }

    private static void drawSurfaceToCanvasInternal(
            Canvas canvas,
            int width,
            int height,
            float topRadiusPx,
            float bottomRadiusPx,
            float density,
            int style,
            int fillArgb,
            float lineAlpha,
            float innerGlowAlpha,
            boolean dark,
            int shadowColor,
            int paintAlpha,
            ColorFilter paintFilter) {
        if (canvas == null || width <= 0 || height <= 0 || paintAlpha <= 0) return;
        float safeDensity = sanitizePositive(density, 3.0f);
        int shadowPad = computeShadowPadBottomPx(width, height, safeDensity, style, dark, shadowColor);
        int drawH = Math.max(1, height - shadowPad);
        if (shadowPad > 0) {
            drawLightShadow(canvas, width, height, drawH, shadowPad, topRadiusPx, bottomRadiusPx,
                    safeDensity, style, shadowColor, paintAlpha, paintFilter);
        }

        if (!sAgslBroken
                && canvas.isHardwareAccelerated()
                && drawWithAgsl(canvas, width, drawH, topRadiusPx, bottomRadiusPx, safeDensity,
                style, fillArgb, lineAlpha, innerGlowAlpha, dark, paintAlpha, paintFilter)) {
            return;
        }
        drawFallbackCanvas(canvas, width, drawH, topRadiusPx, bottomRadiusPx, safeDensity,
                style, fillArgb, lineAlpha, innerGlowAlpha, dark, paintAlpha, paintFilter);
    }

    private static void drawSoftwareSurfaceToCanvas(
            Canvas canvas,
            int width,
            int height,
            float topRadiusPx,
            float bottomRadiusPx,
            float density,
            int style,
            int fillArgb,
            float lineAlpha,
            float innerGlowAlpha,
            boolean dark,
            int shadowColor,
            int paintAlpha,
            ColorFilter paintFilter) {
        if (canvas == null || width <= 0 || height <= 0 || paintAlpha <= 0) return;
        float safeDensity = sanitizePositive(density, 3.0f);
        int shadowPad = computeShadowPadBottomPx(width, height, safeDensity, style, dark, shadowColor);
        int drawH = Math.max(1, height - shadowPad);
        if (shadowPad > 0) {
            drawLightShadow(canvas, width, height, drawH, shadowPad, topRadiusPx, bottomRadiusPx,
                    safeDensity, style, shadowColor, paintAlpha, paintFilter);
        }
        drawFallbackCanvas(canvas, width, drawH, topRadiusPx, bottomRadiusPx, safeDensity,
                style, fillArgb, lineAlpha, innerGlowAlpha, dark, paintAlpha, paintFilter);
    }

    private static void drawLightShadow(
            Canvas canvas,
            int width,
            int height,
            int drawH,
            int shadowPad,
            float topRadiusPx,
            float bottomRadiusPx,
            float safeDensity,
            int style,
            int shadowColor,
            int paintAlpha,
            ColorFilter paintFilter) {
        int effShadow = scaleAlpha(shadowColor, paintAlpha / 255f);
        if (Color.alpha(effShadow) <= 0) return;
        synchronized (SHADER_LOCK) {
            float bodyMaxR = Math.min(width, drawH) * 0.5f;
            float bodyTr = Math.max(0f, Math.min(sanitizeNonNeg(topRadiusPx), bodyMaxR));
            float bodyBr = Math.max(0f, Math.min(sanitizeNonNeg(bottomRadiusPx), bodyMaxR));
            populatePathLocked(SHADOW_CLIP_PATH, SHADOW_RECT, SHADOW_RADII,
                    0f, 0f, width, drawH, bodyTr, bodyBr);

            if (style == STYLE_CIRCLE) {
                float r = Math.min(width, drawH) * 0.5f;
                populatePathLocked(SHADOW_SHAPE_PATH, SHADOW_RECT, SHADOW_RADII,
                        0f, shadowPad, width, drawH + shadowPad, r, r);
            } else {
                float hInset = Math.min(1.2f * safeDensity, width * 0.25f);
                float sw = width - 2f * hInset;
                float sh = height - shadowPad;
                if (sw <= 1f || sh <= 1f) return;
                float smaxR = Math.min(sw, sh) * 0.5f;
                float str = Math.max(0f, Math.min(bodyTr, smaxR));
                float sbr = Math.max(0f, Math.min(bodyBr, smaxR));
                populatePathLocked(SHADOW_SHAPE_PATH, SHADOW_RECT, SHADOW_RADII,
                        hInset, shadowPad, width - hInset, height, str, sbr);
            }

            int saved = canvas.save();
            try {
                canvas.clipOutPath(SHADOW_CLIP_PATH);
                SHADOW_PAINT.setColor(effShadow);
                SHADOW_PAINT.setColorFilter(paintFilter);
                canvas.drawPath(SHADOW_SHAPE_PATH, SHADOW_PAINT);
            } finally {
                SHADOW_PAINT.setColorFilter(null);
                canvas.restoreToCount(saved);
            }
        }
    }

    private static Bitmap getOrRenderCachedSurface(
            int width,
            int height,
            float topRadiusPx,
            float bottomRadiusPx,
            float density,
            int style,
            int fillArgb,
            float lineAlpha,
            float innerGlowAlpha,
            boolean dark,
            int shadowColor) {
        if (width <= 0 || height <= 0 || width > 4096 || height > 2048) {
            return null;
        }
        long byteCost = (long) width * (long) height * 4L;
        if (byteCost <= 0L || byteCost > BITMAP_CACHE_MAX_ENTRY_BYTES) {
            return null;
        }
        float safeDensity = sanitizePositive(density, 3.0f);
        int qTopR = Math.round(sanitizeNonNeg(topRadiusPx) * 2f);
        int qBotR = Math.round(sanitizeNonNeg(bottomRadiusPx) * 2f);
        int qDensity = Math.round(safeDensity * 100f);
        int qLine = Math.round(clamp01(lineAlpha) * 100f);
        int qGlow = Math.round(clamp01(innerGlowAlpha) * 100f);

        Bitmap cached;
        CacheKey missKey = null;
        synchronized (CACHE_KEY_LOCK) {
            LOOKUP_KEY.set(width, height, qTopR, qBotR, qDensity, style,
                    fillArgb, qLine, qGlow, dark, shadowColor);
            cached = BITMAP_CACHE.get(LOOKUP_KEY);
            if (cached != null && !cached.isRecycled()) {
                return cached;
            }
            missKey = LOOKUP_KEY.copy();
        }

        Bitmap bmp;
        try {
            bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        } catch (OutOfMemoryError oom) {
            BITMAP_CACHE.evictAll();
            return null;
        }

        Canvas bmpCanvas = new Canvas(bmp);
        drawSoftwareSurfaceToCanvas(bmpCanvas, width, height, topRadiusPx, bottomRadiusPx,
                safeDensity, style, fillArgb, lineAlpha, innerGlowAlpha, dark, shadowColor,
                255, null);

        BITMAP_CACHE.put(missKey, bmp);
        return bmp;
    }

    private static float computeLightOutlineAlpha(int style, float lineAlpha, boolean dark) {
        if (dark || (style != STYLE_KEY && style != STYLE_CIRCLE && style != STYLE_POPUP)) {
            return 0f;
        }
        float clamped = clamp01(lineAlpha);
        return clamped > 0.005f ? clamp01(0.08f + clamped * 0.22f) : 0.09f;
    }

    private static boolean drawWithAgsl(
            Canvas canvas,
            int width,
            int height,
            float topRadiusPx,
            float bottomRadiusPx,
            float density,
            int style,
            int fillArgb,
            float lineAlpha,
            float innerGlowAlpha,
            boolean dark,
            int paintAlpha,
            ColorFilter paintFilter) {
        RuntimeShader shader = obtainContourShader();
        if (shader == null) {
            return false;
        }
        try {
            synchronized (SHADER_LOCK) {
                float w = Math.max(1f, (float) width);
                float h = Math.max(1f, (float) height);
                float minHalf = Math.min(w, h) * 0.5f;
                float clampedTopR = Math.max(0f, Math.min(sanitizeNonNeg(topRadiusPx), minHalf));
                float clampedBotR = Math.max(0f, Math.min(sanitizeNonNeg(bottomRadiusPx), minHalf));
                boolean isCircle = style == STYLE_CIRCLE;
                boolean isPanel = style == STYLE_PANEL_TOP;
                boolean isPopup = style == STYLE_POPUP;

                // Strictly >= 4.0px so -uTopRimWidth / -uBottomRimWidth < -1.10 in SkSL smoothstep.
                float topRimW = isPanel
                        ? Math.max(4.0f, 2.0f * density)
                        : (isPopup ? Math.max(5.4f, 2.8f * density)
                        : (isCircle ? Math.max(5.2f, 2.7f * density) : Math.max(5.0f, 2.6f * density)));
                float botRimW = isPanel
                        ? 5.0f
                        : (isPopup ? Math.max(7.4f, 3.9f * density)
                        : (isCircle ? Math.max(7.2f, 3.8f * density) : Math.max(6.8f, 3.5f * density)));

                float topRimAlpha = clamp01(lineAlpha);
                float botRimAlpha = isPanel
                        ? 0f
                        : clamp01(lineAlpha * (style == STYLE_ACTION ? 0.65f
                        : (isPopup ? 1.16f : 1.12f)));

                float innerGlow = clamp01(innerGlowAlpha);
                float innerDepth = Math.max(4f, isPanel
                        ? Math.min(h * 0.42f, 11f * density)
                        : (isPopup ? Math.min(minHalf * 0.88f, 15f * density)
                        : (isCircle ? Math.min(minHalf * 0.92f, 15f * density)
                        : Math.min(minHalf * 0.75f, 12f * density))));

                float sideMin = isCircle ? 0.07f : (isPopup ? 0.18f : 0.10f);
                boolean isFullPill = !isPanel
                        && clampedTopR >= minHalf - 0.75f
                        && clampedBotR >= minHalf - 0.75f;
                float cornerWeight = (isCircle || isPanel || isFullPill) ? 2.0f : 2.85f;
                float topOnly = isPanel ? 1f : 0f;
                float actionSheen = style == STYLE_ACTION ? 1f : 0f;
                float isCircleF = isCircle ? 1f : 0f;
                float darkOutlineAlpha = computeLightOutlineAlpha(style, lineAlpha, dark);

                boolean sameUniforms = sLastUniformsValid
                        && sLastW == w
                        && sLastH == h
                        && sLastTopR == clampedTopR
                        && sLastBotR == clampedBotR
                        && sLastCornerWeight == cornerWeight
                        && sLastFillArgb == fillArgb
                        && sLastTopRimAlpha == topRimAlpha
                        && sLastBotRimAlpha == botRimAlpha
                        && sLastTopRimW == topRimW
                        && sLastBotRimW == botRimW
                        && sLastInnerGlowAlpha == innerGlow
                        && sLastInnerGlowDepth == innerDepth
                        && sLastSideMin == sideMin
                        && sLastTopOnly == topOnly
                        && sLastActionSheen == actionSheen
                        && sLastIsCircle == isCircleF
                        && sLastDarkOutlineAlpha == darkOutlineAlpha;

                if (!sameUniforms) {
                    shader.setFloatUniform("uSize", w, h);
                    shader.setFloatUniform("uTopRadius", clampedTopR);
                    shader.setFloatUniform("uBottomRadius", clampedBotR);
                    shader.setFloatUniform("uCornerWeight", cornerWeight);
                    shader.setFloatUniform("uSurfaceColor",
                            Color.red(fillArgb) / 255f,
                            Color.green(fillArgb) / 255f,
                            Color.blue(fillArgb) / 255f,
                            Color.alpha(fillArgb) / 255f);
                    shader.setFloatUniform("uTopRimAlpha", topRimAlpha);
                    shader.setFloatUniform("uBottomRimAlpha", botRimAlpha);
                    shader.setFloatUniform("uTopRimWidth", topRimW);
                    shader.setFloatUniform("uBottomRimWidth", botRimW);
                    shader.setFloatUniform("uInnerGlowAlpha", innerGlow);
                    shader.setFloatUniform("uInnerGlowDepth", innerDepth);
                    shader.setFloatUniform("uSideMinFactor", sideMin);
                    shader.setFloatUniform("uTopOnly", topOnly);
                    shader.setFloatUniform("uActionSheen", actionSheen);
                    shader.setFloatUniform("uIsCircle", isCircleF);
                    shader.setFloatUniform("uDarkOutlineAlpha", darkOutlineAlpha);

                    sLastW = w;
                    sLastH = h;
                    sLastTopR = clampedTopR;
                    sLastBotR = clampedBotR;
                    sLastCornerWeight = cornerWeight;
                    sLastFillArgb = fillArgb;
                    sLastTopRimAlpha = topRimAlpha;
                    sLastBotRimAlpha = botRimAlpha;
                    sLastTopRimW = topRimW;
                    sLastBotRimW = botRimW;
                    sLastInnerGlowAlpha = innerGlow;
                    sLastInnerGlowDepth = innerDepth;
                    sLastSideMin = sideMin;
                    sLastTopOnly = topOnly;
                    sLastActionSheen = actionSheen;
                    sLastIsCircle = isCircleF;
                    sLastDarkOutlineAlpha = darkOutlineAlpha;
                    sLastUniformsValid = true;
                }

                AGSL_PAINT.setShader(shader);
                AGSL_PAINT.setAlpha(paintAlpha);
                AGSL_PAINT.setColorFilter(paintFilter);
                try {
                    canvas.drawRect(0f, 0f, w, h, AGSL_PAINT);
                } finally {
                    AGSL_PAINT.setAlpha(255);
                    AGSL_PAINT.setColorFilter(null);
                }
                sShaderFailures = 0;
                return true;
            }
        } catch (Throwable err) {
            int count;
            synchronized (SHADER_LOCK) {
                sLastUniformsValid = false;
                count = ++sShaderFailures;
                if (count >= MAX_SHADER_FAILURES) {
                    sAgslBroken = true;
                }
            }
            Log.w(TAG, "contour AGSL draw failed (" + count + ")", err);
            return false;
        }
    }

    private static RuntimeShader obtainContourShader() {
        if (sAgslBroken) return null;
        if (sShaderInitAttempted) {
            return sCompiledShader;
        }
        synchronized (SHADER_LOCK) {
            if (!sShaderInitAttempted) {
                try {
                    sCompiledShader = new RuntimeShader(CONTOUR_AGSL);
                } catch (Throwable err) {
                    Log.w(TAG, "contour AGSL compile failed; using Canvas fallback", err);
                    sCompiledShader = null;
                    sAgslBroken = true;
                } finally {
                    sShaderInitAttempted = true;
                }
            }
            return sCompiledShader;
        }
    }

    private static void drawFallbackCanvas(
            Canvas canvas,
            int width,
            int height,
            float topRadiusPx,
            float bottomRadiusPx,
            float density,
            int style,
            int fillArgb,
            float lineAlpha,
            float innerGlowAlpha,
            boolean dark,
            int paintAlpha,
            ColorFilter paintFilter) {
        if (paintAlpha <= 0) return;
        float alphaMul = paintAlpha / 255f;
        synchronized (FALLBACK_LOCK) {
            populateRoundedPath(FALLBACK_PATH, width, height, topRadiusPx, bottomRadiusPx);
            try {
                int effFill = scaleAlpha(fillArgb, alphaMul);
                if (Color.alpha(effFill) > 0) {
                    FALLBACK_FILL_PAINT.setColor(effFill);
                    FALLBACK_FILL_PAINT.setColorFilter(paintFilter);
                    canvas.drawPath(FALLBACK_PATH, FALLBACK_FILL_PAINT);
                }
                float clampedLine = clamp01(lineAlpha * alphaMul);
                if (clampedLine > 0.01f) {
                    float strokeW = Math.max(2.5f, density * 2.1f);
                    FALLBACK_STROKE_PAINT.setStrokeWidth(strokeW);
                    FALLBACK_STROKE_PAINT.setColorFilter(paintFilter);
                    FALLBACK_STROKE_COLORS[0] = Color.argb(Math.round(clampedLine * 255f), 255, 255, 255);
                    FALLBACK_STROKE_COLORS[1] = style == STYLE_PANEL_TOP
                            ? 0x00FFFFFF
                            : Color.argb(Math.round(clamp01(clampedLine * 0.12f) * 255f), 255, 255, 255);
                    FALLBACK_STROKE_COLORS[2] = style == STYLE_PANEL_TOP
                            ? 0x00FFFFFF
                            : Color.argb(Math.round(clamp01(clampedLine * 1.10f) * 255f), 255, 255, 255);
                    FALLBACK_STROKE_POS[0] = 0f;
                    FALLBACK_STROKE_POS[1] = style == STYLE_PANEL_TOP ? 0.55f : 0.5f;
                    FALLBACK_STROKE_POS[2] = 1f;
                    FALLBACK_STROKE_PAINT.setShader(new LinearGradient(
                            0f, 0f, 0f, Math.max(1f, (float) height),
                            FALLBACK_STROKE_COLORS, FALLBACK_STROKE_POS, Shader.TileMode.CLAMP));
                    int saved = canvas.save();
                    canvas.clipPath(FALLBACK_PATH);
                    canvas.drawPath(FALLBACK_PATH, FALLBACK_STROKE_PAINT);
                    canvas.restoreToCount(saved);
                }
                float clampedGlow = clamp01(innerGlowAlpha * alphaMul);
                if (clampedGlow > 0.01f) {
                    int glowCol = Color.argb(Math.round(clampedGlow * 255f), 255, 255, 255);
                    FALLBACK_GLOW_PAINT.setColorFilter(paintFilter);
                    if (style == STYLE_PANEL_TOP) {
                        FALLBACK_GLOW_PAINT.setShader(new LinearGradient(
                                0f, 0f, 0f, Math.max(1f, Math.min(height * 0.55f, density * 14f)),
                                glowCol, 0x00FFFFFF, Shader.TileMode.CLAMP));
                    } else {
                        FALLBACK_GLOW_PAINT.setShader(new LinearGradient(
                                0f, height, 0f, Math.max(0f, height - density * 14f),
                                glowCol, 0x00FFFFFF, Shader.TileMode.CLAMP));
                    }
                    canvas.drawPath(FALLBACK_PATH, FALLBACK_GLOW_PAINT);
                }
                float darkOutline = computeLightOutlineAlpha(style, lineAlpha, dark) * alphaMul;
                if (darkOutline > 0.01f) {
                    FALLBACK_STROKE_PAINT.setShader(null);
                    FALLBACK_STROKE_PAINT.setStrokeWidth(Math.max(1.5f, density * 1.15f));
                    FALLBACK_STROKE_PAINT.setColorFilter(paintFilter);
                    FALLBACK_STROKE_PAINT.setColor(Color.argb(Math.round(clamp01(darkOutline) * 255f), 28, 38, 59));
                    int saved = canvas.save();
                    canvas.clipPath(FALLBACK_PATH);
                    canvas.drawPath(FALLBACK_PATH, FALLBACK_STROKE_PAINT);
                    canvas.restoreToCount(saved);
                }
            } finally {
                FALLBACK_FILL_PAINT.setColorFilter(null);
                FALLBACK_STROKE_PAINT.setColorFilter(null);
                FALLBACK_STROKE_PAINT.setShader(null);
                FALLBACK_GLOW_PAINT.setColorFilter(null);
                FALLBACK_GLOW_PAINT.setShader(null);
            }
        }
    }

    public static Path buildRoundedPath(float width, float height, float topR, float botR) {
        Path path = new Path();
        populateRoundedPathPublic(path, width, height, topR, botR);
        return path;
    }

    /** Rewinds and populates an existing {@link Path} with zero heap allocations. */
    static void populateRoundedPathPublic(Path out, float width, float height, float topR, float botR) {
        synchronized (FALLBACK_LOCK) {
            populateRoundedPath(out, width, height, topR, botR);
        }
    }

    private static void populateRoundedPath(Path path, float width, float height, float topR, float botR) {
        float maxR = Math.min(width, height) * 0.5f;
        float tr = Math.max(0f, Math.min(sanitizeNonNeg(topR), maxR));
        float br = Math.max(0f, Math.min(sanitizeNonNeg(botR), maxR));
        populatePathLocked(path, FALLBACK_RECT, FALLBACK_RADII, 0f, 0f, width, height, tr, br);
    }

    private static void populatePathLocked(
            Path path,
            RectF rect,
            float[] radii,
            float left,
            float top,
            float right,
            float bottom,
            float tr,
            float br) {
        path.rewind();
        radii[0] = tr;
        radii[1] = tr;
        radii[2] = tr;
        radii[3] = tr;
        radii[4] = br;
        radii[5] = br;
        radii[6] = br;
        radii[7] = br;
        rect.set(left, top, right, bottom);
        path.addRoundRect(rect, radii, Path.Direction.CW);
    }

    private static int scaleAlpha(int argb, float factor) {
        if (factor >= 0.999f) return argb;
        int a = Math.round(((argb >>> 24) & 0xFF) * clamp01(factor));
        return (a << 24) | (argb & 0x00FFFFFF);
    }

    private static float clamp01(float v) {
        if (Float.isNaN(v) || Float.isInfinite(v)) return 0f;
        return Math.max(0f, Math.min(1f, v));
    }

    private static float sanitizeNonNeg(float v) {
        if (Float.isNaN(v) || Float.isInfinite(v) || v < 0f) return 0f;
        return v;
    }

    private static float sanitizePositive(float v, float fallback) {
        if (Float.isNaN(v) || Float.isInfinite(v) || v <= 0f) return fallback;
        return v;
    }

    private static final class CacheKey {
        int width;
        int height;
        int qTopR;
        int qBotR;
        int qDensity;
        int style;
        int fillArgb;
        int qLine;
        int qGlow;
        boolean dark;
        int shadowColor;
        int hash;

        void set(
                int width,
                int height,
                int qTopR,
                int qBotR,
                int qDensity,
                int style,
                int fillArgb,
                int qLine,
                int qGlow,
                boolean dark,
                int shadowColor) {
            this.width = width;
            this.height = height;
            this.qTopR = qTopR;
            this.qBotR = qBotR;
            this.qDensity = qDensity;
            this.style = style;
            this.fillArgb = fillArgb;
            this.qLine = qLine;
            this.qGlow = qGlow;
            this.dark = dark;
            this.shadowColor = shadowColor;
            int h = width;
            h = 31 * h + height;
            h = 31 * h + qTopR;
            h = 31 * h + qBotR;
            h = 31 * h + qDensity;
            h = 31 * h + style;
            h = 31 * h + fillArgb;
            h = 31 * h + qLine;
            h = 31 * h + qGlow;
            h = 31 * h + (dark ? 1 : 0);
            h = 31 * h + shadowColor;
            this.hash = h;
        }

        CacheKey copy() {
            CacheKey c = new CacheKey();
            c.set(width, height, qTopR, qBotR, qDensity, style,
                    fillArgb, qLine, qGlow, dark, shadowColor);
            return c;
        }

        @Override
        public int hashCode() {
            return hash;
        }

        @Override
        public boolean equals(Object obj) {
            if (this == obj) return true;
            if (!(obj instanceof CacheKey o)) return false;
            return width == o.width
                    && height == o.height
                    && qTopR == o.qTopR
                    && qBotR == o.qBotR
                    && qDensity == o.qDensity
                    && style == o.style
                    && fillArgb == o.fillArgb
                    && qLine == o.qLine
                    && qGlow == o.qGlow
                    && dark == o.dark
                    && shadowColor == o.shadowColor;
        }
    }
}
