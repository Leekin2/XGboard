package io.github.leekin2.xgboard.visual;

/**
 * Contract implemented by liquid-glass key drawables ({@code GlassKeyDrawable},
 * {@code GlassActionKeyDrawable}) so {@link GlassSpringEngine} and {@link GlassMotionRuntime}
 * can drive fingertip spotlight bloom and neighbor proximity illumination at 120/144fps
 * without tight coupling or per-frame view hierarchy traversal.
 */
public interface GlassKeyEffectTarget {
    void setSpotlightState(float alpha, float localX, float localY, float radiusPx);

    void setNeighborGlowState(float alpha, float sourceLocalX, float sourceLocalY, float radiusPx);

    void setHotspotCoords(float x, float y);

    void clearDynamicEffects();
}
