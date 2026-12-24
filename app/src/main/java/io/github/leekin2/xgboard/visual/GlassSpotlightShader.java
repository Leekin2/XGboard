package io.github.leekin2.xgboard.visual;

import android.graphics.BlendMode;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.util.Log;

/**
 * Hardware-accelerated AGSL shaders for active fingertip spotlight bloom and zero-GC neighbor
 * proximity illumination (API 33+).
 *
 * <p>Both shaders compile lazily on first use, fail closed to preallocated Canvas fallbacks after
 * 3 consecutive GPU errors, and perform zero heap allocations during 120Hz/144Hz typing.
 */
public final class GlassSpotlightShader {
    private static final String TAG = "XGboardVisual";
    private static final int MAX_FAILURES = 3;

    private static final Object LOCK = new Object();
    private static final Paint SPOTLIGHT_PAINT = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Paint NEIGHBOR_PAINT = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Paint FALLBACK_PAINT = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Paint FALLBACK_RIM_PAINT = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Matrix GRAD_MATRIX = new Matrix();
    private static final Path FALLBACK_CLIP_PATH = new Path();
    private static final RectF FALLBACK_CLIP_RECT = new RectF();
    private static final float[] FALLBACK_CLIP_RADII = new float[8];
    private static final float[] GRAD_POS_SPOT = {0f, 0.50f, 1f};
    private static final float[] GRAD_POS_FILL = {0f, 0.52f, 1f};
    private static final float[] GRAD_POS_RIM = {0f, 0.55f, 1f};
    private static final RadialGradient UNIT_WHITE_FILL_GRAD = new RadialGradient(
            0f, 0f, 1f, new int[]{0xFFFFFFFF, 0x55FFFFFF, 0x00FFFFFF},
            GRAD_POS_FILL, Shader.TileMode.CLAMP);
    private static final RadialGradient UNIT_WHITE_RIM_GRAD = new RadialGradient(
            0f, 0f, 1f, new int[]{0xFFFFFFFF, 0x55FFFFFF, 0x00FFFFFF},
            GRAD_POS_RIM, Shader.TileMode.CLAMP);

    static {
        FALLBACK_RIM_PAINT.setStyle(Paint.Style.STROKE);
    }

    private static volatile boolean sSpotlightInitAttempted;
    private static volatile RuntimeShader sSpotlightShader;
    private static int sSpotlightFailures;
    private static volatile boolean sSpotlightBroken;

    private static volatile boolean sNeighborInitAttempted;
    private static volatile RuntimeShader sNeighborShader;
    private static int sNeighborFailures;
    private static volatile boolean sNeighborBroken;

    private static int sCachedSpotRgb = -1;
    private static RadialGradient sUnitSpotGrad;

    private static final String SPOTLIGHT_AGSL = ""
            + "uniform float2 uHotspot;\n"
            + "uniform float uRadius;\n"
            + "uniform float uAlpha;\n"
            + "uniform float3 uTint;\n"
            + "half4 main(float2 fragCoord) {\n"
            + "    float dist = length(fragCoord - uHotspot);\n"
            + "    float norm = clamp(dist / max(uRadius, 1.0), 0.0, 1.0);\n"
            + "    if (norm >= 0.999) return half4(0.0);\n"
            + "    float core = exp(-norm * norm * 3.8);\n"
            + "    float halo = (1.0 - smoothstep(0.0, 1.0, norm)) * 0.42;\n"
            + "    float a = clamp((core * 0.72 + halo) * uAlpha, 0.0, 1.0);\n"
            + "    return half4(uTint * a, a);\n"
            + "}\n";

    private static final String NEIGHBOR_GLOW_AGSL = ""
            + "uniform float2 uSize;\n"
            + "uniform float uTopRadius;\n"
            + "uniform float uBottomRadius;\n"
            + "uniform float uCornerWeight;\n"
            + "uniform float2 uLightPos;\n"
            + "uniform float uRadius;\n"
            + "uniform float uFillAlpha;\n"
            + "uniform float uRimAlpha;\n"
            + "uniform float uRimWidth;\n"
            + "const float EPS = 1e-6;\n"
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
            + "    float dist = length(fragCoord - uLightPos);\n"
            + "    float rFill = max(uRadius, 1.0);\n"
            + "    float tFill = clamp(dist / rFill, 0.0, 1.0);\n"
            + "    if (tFill >= 0.999) return half4(0.0);\n"
            + "    float fillDecay = powFast(1.0 - tFill, 2.15);\n"
            + "    float rRim = max(uRadius * 0.92, 1.0);\n"
            + "    float tRim = clamp(dist / rRim, 0.0, 1.0);\n"
            + "    float rimDecay = (tRim >= 0.999) ? 0.0 : powFast(1.0 - tRim, 1.85);\n"
            + "    float rimBand = smoothstep(-uRimWidth, -0.35, d);\n"
            + "    float fA = uFillAlpha * fillDecay;\n"
            + "    float rA = uRimAlpha * rimDecay * rimBand;\n"
            + "    float a = clamp(fA + rA * (1.0 - fA), 0.0, 0.85) * coverage;\n"
            + "    return half4(half3(a), half(a));\n"
            + "}\n";

    private GlassSpotlightShader() { }

    /** True while GPU neighbor AGSL shader is available (not broken and not failed to compile). */
    public static boolean isNeighborAgslAvailable() {
        return !sNeighborBroken && (!sNeighborInitAttempted || sNeighborShader != null);
    }

    /** Draws fingertip radial spotlight bloom inside {@code clipPath}. */
    public static void drawSpotlight(
            Canvas canvas,
            Path clipPath,
            int width,
            int height,
            float hotspotX,
            float hotspotY,
            float progress,
            float radiusPx,
            boolean dark,
            int tintArgb) {
        if (canvas == null || clipPath == null || width <= 0 || height <= 0
                || !(progress > 0.004f) || !(radiusPx > 1f)) {
            return;
        }
        float safeProgress = clamp01(progress);
        float safeRadius = sanitizePositive(radiusPx, Math.max(width, height));
        float safeHx = sanitizeCoord(hotspotX, width * 0.5f);
        float safeHy = sanitizeCoord(hotspotY, height * 0.5f);
        float effectiveAlpha = safeProgress * (dark ? 0.34f : 0.24f);

        if (!sSpotlightBroken && canvas.isHardwareAccelerated()) {
            RuntimeShader shader = obtainSpotlightShader();
            if (shader != null) {
                try {
                    synchronized (LOCK) {
                        shader.setFloatUniform("uHotspot", safeHx, safeHy);
                        shader.setFloatUniform("uRadius", safeRadius);
                        shader.setFloatUniform("uAlpha", effectiveAlpha);
                        shader.setFloatUniform("uTint",
                                Color.red(tintArgb) / 255f,
                                Color.green(tintArgb) / 255f,
                                Color.blue(tintArgb) / 255f);
                        SPOTLIGHT_PAINT.setShader(shader);
                        SPOTLIGHT_PAINT.setBlendMode(dark ? BlendMode.PLUS : BlendMode.SRC_OVER);
                        canvas.drawPath(clipPath, SPOTLIGHT_PAINT);
                        sSpotlightFailures = 0;
                        return;
                    }
                } catch (Throwable err) {
                    int count;
                    synchronized (LOCK) {
                        count = ++sSpotlightFailures;
                        if (count >= MAX_FAILURES) {
                            sSpotlightBroken = true;
                        }
                    }
                    Log.w(TAG, "spotlight AGSL draw failed (" + count + ")", err);
                }
            }
        }

        // Software / fallback path using cached unit RadialGradient + Matrix (0-GC).
        synchronized (LOCK) {
            int peak = Math.max(0, Math.min(255, Math.round(effectiveAlpha * 255f)));
            if (peak <= 1) return;
            int rgb = tintArgb & 0x00FFFFFF;
            if (sUnitSpotGrad == null || sCachedSpotRgb != rgb) {
                sCachedSpotRgb = rgb;
                sUnitSpotGrad = new RadialGradient(
                        0f, 0f, 1f,
                        new int[]{0xFF000000 | rgb, 0x55000000 | rgb, rgb},
                        GRAD_POS_SPOT, Shader.TileMode.CLAMP);
            }
            GRAD_MATRIX.setScale(safeRadius, safeRadius);
            GRAD_MATRIX.postTranslate(safeHx, safeHy);
            sUnitSpotGrad.setLocalMatrix(GRAD_MATRIX);
            FALLBACK_PAINT.setShader(sUnitSpotGrad);
            FALLBACK_PAINT.setAlpha(peak);
            FALLBACK_PAINT.setBlendMode(dark ? BlendMode.PLUS : BlendMode.SRC_OVER);
            try {
                canvas.drawPath(clipPath, FALLBACK_PAINT);
            } finally {
                FALLBACK_PAINT.setAlpha(255);
            }
        }
    }

    /**
     * Draws directional neighbor proximity illumination (inward wash + crisp edge rim) in a single
     * zero-allocation GPU AGSL pass on hardware canvases, falling back cleanly on software canvases.
     */
    public static void drawNeighborGlow(
            Canvas canvas,
            Path clipPath,
            int width,
            int height,
            float topRadiusPx,
            float bottomRadiusPx,
            float cornerWeight,
            float lightX,
            float lightY,
            float progress,
            float radiusPx,
            float density,
            boolean dark,
            boolean rimOnly) {
        if (canvas == null || width <= 0 || height <= 0
                || !(progress > 0.004f) || !(radiusPx > 1f)) {
            return;
        }
        float safeProgress = clamp01(progress);
        float safeRadius = sanitizePositive(radiusPx, 120f);
        float safeDensity = sanitizePositive(density, 3.0f);
        float safeLx = sanitizeCoord(lightX, width * 0.5f);
        float safeLy = sanitizeCoord(lightY, height * 0.5f);
        float safeCornerWeight = Math.max(2.0f, Math.min(8.0f, sanitizePositive(cornerWeight, 2.85f)));

        float fillAlpha = rimOnly ? 0f : clamp01(safeProgress * (dark ? 0.21f : 0.28f));
        float rimAlpha = clamp01(safeProgress * (rimOnly ? (dark ? 0.65f : 0.72f) : (dark ? 0.61f : 0.75f)));
        if (fillAlpha <= 0.004f && rimAlpha <= 0.004f) return;

        if (!sNeighborBroken && canvas.isHardwareAccelerated()) {
            RuntimeShader shader = obtainNeighborShader();
            if (shader != null) {
                try {
                    synchronized (LOCK) {
                        float w = Math.max(1f, (float) width);
                        float h = Math.max(1f, (float) height);
                        float minHalf = Math.min(w, h) * 0.5f;
                        float clampedTopR = Math.max(0f, Math.min(sanitizeNonNeg(topRadiusPx), minHalf));
                        float clampedBotR = Math.max(0f, Math.min(sanitizeNonNeg(bottomRadiusPx), minHalf));
                        // Always >= 2.0px so -uRimWidth < -0.35 in SkSL smoothstep.
                        float rimWidth = Math.max(2.0f, 1.55f * safeDensity);

                        shader.setFloatUniform("uSize", w, h);
                        shader.setFloatUniform("uTopRadius", clampedTopR);
                        shader.setFloatUniform("uBottomRadius", clampedBotR);
                        shader.setFloatUniform("uCornerWeight", safeCornerWeight);
                        shader.setFloatUniform("uLightPos", safeLx, safeLy);
                        shader.setFloatUniform("uRadius", safeRadius);
                        shader.setFloatUniform("uFillAlpha", fillAlpha);
                        shader.setFloatUniform("uRimAlpha", rimAlpha);
                        shader.setFloatUniform("uRimWidth", rimWidth);

                        NEIGHBOR_PAINT.setShader(shader);
                        canvas.drawRect(0f, 0f, w, h, NEIGHBOR_PAINT);
                        sNeighborFailures = 0;
                        return;
                    }
                } catch (Throwable err) {
                    int count;
                    synchronized (LOCK) {
                        count = ++sNeighborFailures;
                        if (count >= MAX_FAILURES) {
                            sNeighborBroken = true;
                        }
                    }
                    Log.w(TAG, "neighbor AGSL draw failed (" + count + ")", err);
                }
            }
        }

        // Software / fallback path using preallocated clip path, unit gradients & Matrix (0-GC).
        synchronized (LOCK) {
            Path drawClip = clipPath;
            if (drawClip == null) {
                float maxR = Math.min(width, height) * 0.5f;
                float tr = Math.max(0f, Math.min(sanitizeNonNeg(topRadiusPx), maxR));
                float br = Math.max(0f, Math.min(sanitizeNonNeg(bottomRadiusPx), maxR));
                FALLBACK_CLIP_RADII[0] = tr;
                FALLBACK_CLIP_RADII[1] = tr;
                FALLBACK_CLIP_RADII[2] = tr;
                FALLBACK_CLIP_RADII[3] = tr;
                FALLBACK_CLIP_RADII[4] = br;
                FALLBACK_CLIP_RADII[5] = br;
                FALLBACK_CLIP_RADII[6] = br;
                FALLBACK_CLIP_RADII[7] = br;
                FALLBACK_CLIP_RECT.set(0f, 0f, width, height);
                FALLBACK_CLIP_PATH.rewind();
                FALLBACK_CLIP_PATH.addRoundRect(FALLBACK_CLIP_RECT, FALLBACK_CLIP_RADII, Path.Direction.CW);
                drawClip = FALLBACK_CLIP_PATH;
            }
            int fillByte = Math.round(fillAlpha * 255f);
            int rimByte = Math.round(rimAlpha * 255f);
            try {
                if (fillByte > 1) {
                    GRAD_MATRIX.setScale(safeRadius, safeRadius);
                    GRAD_MATRIX.postTranslate(safeLx, safeLy);
                    UNIT_WHITE_FILL_GRAD.setLocalMatrix(GRAD_MATRIX);
                    FALLBACK_PAINT.setBlendMode(BlendMode.SRC_OVER);
                    FALLBACK_PAINT.setShader(UNIT_WHITE_FILL_GRAD);
                    FALLBACK_PAINT.setAlpha(fillByte);
                    canvas.drawPath(drawClip, FALLBACK_PAINT);
                }
                if (rimByte > 2) {
                    float rimR = Math.max(1f, safeRadius * 0.92f);
                    GRAD_MATRIX.setScale(rimR, rimR);
                    GRAD_MATRIX.postTranslate(safeLx, safeLy);
                    UNIT_WHITE_RIM_GRAD.setLocalMatrix(GRAD_MATRIX);
                    FALLBACK_RIM_PAINT.setStrokeWidth(Math.max(1.5f, 1.35f * safeDensity));
                    FALLBACK_RIM_PAINT.setShader(UNIT_WHITE_RIM_GRAD);
                    FALLBACK_RIM_PAINT.setAlpha(rimByte);
                    int saved = canvas.save();
                    canvas.clipPath(drawClip);
                    canvas.drawPath(drawClip, FALLBACK_RIM_PAINT);
                    canvas.restoreToCount(saved);
                }
            } finally {
                FALLBACK_PAINT.setAlpha(255);
                FALLBACK_RIM_PAINT.setAlpha(255);
            }
        }
    }

    private static RuntimeShader obtainSpotlightShader() {
        if (sSpotlightBroken) return null;
        if (sSpotlightInitAttempted) {
            return sSpotlightShader;
        }
        synchronized (LOCK) {
            if (!sSpotlightInitAttempted) {
                try {
                    sSpotlightShader = new RuntimeShader(SPOTLIGHT_AGSL);
                } catch (Throwable err) {
                    Log.w(TAG, "spotlight AGSL compile failed; using fallback", err);
                    sSpotlightShader = null;
                    sSpotlightBroken = true;
                } finally {
                    sSpotlightInitAttempted = true;
                }
            }
            return sSpotlightShader;
        }
    }

    private static RuntimeShader obtainNeighborShader() {
        if (sNeighborBroken) return null;
        if (sNeighborInitAttempted) {
            return sNeighborShader;
        }
        synchronized (LOCK) {
            if (!sNeighborInitAttempted) {
                try {
                    sNeighborShader = new RuntimeShader(NEIGHBOR_GLOW_AGSL);
                } catch (Throwable err) {
                    Log.w(TAG, "neighbor AGSL compile failed; using fallback", err);
                    sNeighborShader = null;
                    sNeighborBroken = true;
                } finally {
                    sNeighborInitAttempted = true;
                }
            }
            return sNeighborShader;
        }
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

    private static float sanitizeCoord(float v, float fallback) {
        if (Float.isNaN(v) || Float.isInfinite(v)) return fallback;
        return v;
    }
}
