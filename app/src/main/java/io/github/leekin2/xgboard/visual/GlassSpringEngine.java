package io.github.leekin2.xgboard.visual;

import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.view.Choreographer;
import android.view.Display;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import io.github.leekin2.xgboard.Prefs;
import java.lang.ref.WeakReference;
import java.util.ArrayList;

/**
 * Single-Choreographer 120/144fps damped harmonic spring, fingertip spotlight bloom, and
 * directional neighbor proximity glow engine for Gboard keys.
 *
 * <p>Zero-GC hot path: pools {@link KeyAnimState} objects, reuses scratch arrays, caches each
 * pressed key's {@link GlassKeyEffectTarget} drawables once on press instead of walking the view
 * tree every frame, supports multi-thumb typing via per-source neighbor tracking, and checks
 * {@link View#isPressed()} each frame so keys never remain visually stuck.
 */
public final class GlassSpringEngine implements Choreographer.FrameCallback {
    private static final GlassSpringEngine INSTANCE = new GlassSpringEngine();

    private static final int POOL_CAPACITY = 32;
    private static final int MAX_CACHED_TARGETS = 4;
    private static final float MIN_DT = 0.0015f;
    private static final float MAX_DT = 0.033f;

    private final ArrayList<KeyAnimState> activeStates = new ArrayList<>(32);
    private final KeyAnimState[] statePool = new KeyAnimState[POOL_CAPACITY];
    private int poolCount;

    private final ArrayList<View> neighborScratch = new ArrayList<>(24);
    private final int[] keyLocScratch = new int[2];
    private final int[] neighborLocScratch = new int[2];

    private boolean frameScheduled;
    private long lastFrameNanos;
    private float defaultFrameDt = 1f / 120f;
    private int lastSpringStrength = Prefs.DEFAULT_SPRING_STRENGTH;

    private float lastTouchScreenX = Float.NaN;
    private float lastTouchScreenY = Float.NaN;
    private long lastTouchUpdateMs;

    private GlassSpringEngine() { }

    public static GlassSpringEngine get() {
        return INSTANCE;
    }

    public void updateLiveTouchScreenPos(float screenX, float screenY) {
        this.lastTouchScreenX = screenX;
        this.lastTouchScreenY = screenY;
        this.lastTouchUpdateMs = SystemClock.uptimeMillis();
    }

    /** True when {@code keyView} currently has an active spring, spotlight, or neighbor glow animation. */
    public boolean isAnimating(View keyView) {
        return keyView != null && findState(keyView) != null;
    }

    /**
     * Softly releases every active key and neighbor glow (called on final ACTION_UP / ACTION_CANCEL).
     */
    public void releaseAllPressed() {
        if (activeStates.isEmpty()) return;
        boolean anyChanged = false;
        for (int i = 0, n = activeStates.size(); i < n; i++) {
            KeyAnimState st = activeStates.get(i);
            if (st.pressed || st.scaleTarget < 0.999f || st.spotTarget > 0.001f || st.neighborTarget > 0.001f) {
                beginRelease(st, lastSpringStrength, true);
                anyChanged = true;
            }
        }
        if (anyChanged) {
            scheduleFrameIfNeeded();
        }
    }

    /**
     * Immediately resets all active animations to resting state (called on keyboard hide / detach).
     */
    public void resetAll() {
        if (!activeStates.isEmpty()) {
            for (int i = 0, n = activeStates.size(); i < n; i++) {
                KeyAnimState st = activeStates.get(i);
                View v = st.viewRef != null ? st.viewRef.get() : null;
                if (v != null) {
                    if (v.getScaleX() != 1.0f || v.getScaleY() != 1.0f) {
                        v.setScaleX(1.0f);
                        v.setScaleY(1.0f);
                    }
                    clearCachedOrTreeDrawables(v, st);
                }
                recycleState(st);
            }
            activeStates.clear();
        }
        if (frameScheduled) {
            try {
                Choreographer.getInstance().removeFrameCallback(this);
            } catch (Throwable ignored) { }
            frameScheduled = false;
        }
        lastFrameNanos = 0L;
        lastTouchScreenX = Float.NaN;
        lastTouchScreenY = Float.NaN;
    }

    public void onKeyPress(
            View keyView,
            boolean pressed,
            boolean enableSpring,
            boolean enableSpotlight,
            boolean enableNeighborGlow,
            int springStrength) {
        if (keyView == null) return;
        this.lastSpringStrength = springStrength;
        updateRefreshRateHint(keyView);

        // Release any stale previously pressed keys that Gboard already cleared internally
        // while preserving genuinely held second-thumb keys during fast multi-touch typing.
        if (pressed && !activeStates.isEmpty()) {
            for (int i = 0, n = activeStates.size(); i < n; i++) {
                KeyAnimState ost = activeStates.get(i);
                View other = ost.viewRef != null ? ost.viewRef.get() : null;
                if (other != null && other != keyView && ost.pressed && !other.isPressed()) {
                    beginRelease(ost, springStrength, false);
                    releaseNeighborGlowsFor(other);
                }
            }
        }

        KeyAnimState state = findState(keyView);
        if (state == null) {
            if (!pressed) {
                if (keyView.getScaleX() != 1.0f || keyView.getScaleY() != 1.0f) {
                    keyView.setScaleX(1.0f);
                    keyView.setScaleY(1.0f);
                }
                clearTreeDrawables(keyView);
                return;
            }
            state = obtainState(keyView);
            activeStates.add(state);
        }

        int w = keyView.getWidth();
        int h = keyView.getHeight();
        float density = keyView.getResources().getDisplayMetrics().density;

        state.pressed = pressed;
        if (pressed) {
            state.pressStartMs = SystemClock.uptimeMillis();
            state.hasHotspot = false;
            cacheTargetsForKey(keyView, state);
        } else if (state.cachedTargetCount == 0) {
            cacheTargetsForKey(keyView, state);
        }

        boolean hasTargets = state.cachedTargetCount > 0;
        if (pressed && !enableSpring && !hasTargets && !enableNeighborGlow) {
            activeStates.remove(state);
            recycleState(state);
            return;
        }

        if (enableSpring && w > 0 && h > 0) {
            keyView.setPivotX(w * 0.5f);
            keyView.setPivotY(h * 0.5f);
            if (pressed) {
                state.scaleTarget = computePressTargetScale(w, h, density, springStrength);
                state.scaleResponse = 0.15f;
                state.scaleBounce = 0.0f;
                state.springActive = true;
            } else {
                state.scaleTarget = 1.0f;
                state.scaleResponse = springStrength == Prefs.SPRING_BOUNCY ? 0.34f : 0.28f;
                state.scaleBounce = springStrength == Prefs.SPRING_SUBTLE ? 0.18f
                        : (springStrength == Prefs.SPRING_BOUNCY ? 0.44f : 0.30f);
                state.springActive = true;
            }
        } else {
            state.scaleValue = 1.0f;
            state.scaleTarget = 1.0f;
            state.scaleVelocity = 0.0f;
            state.springActive = false;
            if (keyView.getScaleX() != 1.0f || keyView.getScaleY() != 1.0f) {
                keyView.setScaleX(1.0f);
                keyView.setScaleY(1.0f);
            }
        }

        if (enableSpotlight && hasTargets && w > 0 && h > 0) {
            state.maxDim = Math.max(w, h);
            if (pressed) {
                state.spotTarget = 1.0f;
                state.spotResponse = 0.13f;
                state.spotExtinguishing = false;
                state.spotActive = true;
            } else {
                state.spotTarget = 0.0f;
                state.spotResponse = 0.34f;
                state.spotExtinguishing = true;
                state.spotActive = true;
            }
        } else if (state.spotActive || state.spotValue > 0f || state.spotTarget > 0f) {
            state.spotValue = 0f;
            state.spotTarget = 0f;
            state.spotVelocity = 0f;
            state.spotActive = false;
            applySpotlightToCached(state, 0f, Float.NaN, Float.NaN, 0f);
        }

        if (enableNeighborGlow && w > 0 && h > 0) {
            if (pressed) {
                triggerNeighborGlow(keyView, state.viewRef, w, h, density);
            } else {
                releaseNeighborGlowsFor(keyView);
            }
        } else if (!pressed) {
            releaseNeighborGlowsFor(keyView);
        }

        scheduleFrameIfNeeded();
    }

    public void updateHotspot(View keyView, float x, float y) {
        if (keyView == null) return;
        KeyAnimState state = findState(keyView);
        if (state != null) {
            state.hotspotX = x;
            state.hotspotY = y;
            state.hasHotspot = true;
            if (state.cachedTargetCount == 0) {
                cacheTargetsForKey(keyView, state);
            }
            for (int i = 0; i < state.cachedTargetCount; i++) {
                GlassKeyEffectTarget t = state.cachedTargets[i];
                if (t != null) {
                    t.setHotspotCoords(x - state.targetOffsetX[i], y - state.targetOffsetY[i]);
                }
            }
            return;
        }
        propagateHotspotTree(keyView, x, y);
    }

    /**
     * Converts drawable-local hotspot coordinates from {@code target} back into {@code keyView}
     * space before storing, preventing double subtraction of child offsets.
     */
    public void updateHotspotForTarget(
            View keyView, GlassKeyEffectTarget target, float localX, float localY) {
        if (keyView == null) return;
        KeyAnimState state = findState(keyView);
        if (state == null) {
            if (target == null) {
                propagateHotspotTree(keyView, localX, localY);
            }
            return;
        }
        if (state.cachedTargetCount == 0) {
            cacheTargetsForKey(keyView, state);
        }
        float offX = 0f;
        float offY = 0f;
        int matchedIdx = -1;
        if (target != null) {
            for (int i = 0; i < state.cachedTargetCount; i++) {
                if (state.cachedTargets[i] == target) {
                    offX = state.targetOffsetX[i];
                    offY = state.targetOffsetY[i];
                    matchedIdx = i;
                    break;
                }
            }
        }
        float ownerX = localX + offX;
        float ownerY = localY + offY;
        state.hotspotX = ownerX;
        state.hotspotY = ownerY;
        state.hasHotspot = true;
        for (int i = 0; i < state.cachedTargetCount; i++) {
            if (i == matchedIdx) continue;
            GlassKeyEffectTarget t = state.cachedTargets[i];
            if (t != null) {
                t.setHotspotCoords(ownerX - state.targetOffsetX[i], ownerY - state.targetOffsetY[i]);
            }
        }
    }

    private void triggerNeighborGlow(
            View pressedKey, WeakReference<View> pressedKeyRef, int w, int h, float density) {
        pressedKey.getLocationOnScreen(keyLocScratch);
        float centerX = keyLocScratch[0] + w * 0.5f;
        float centerY = keyLocScratch[1] + h * 0.5f;

        float lightScreenX = centerX;
        float lightScreenY = centerY;
        if (!Float.isNaN(lastTouchScreenX)
                && SystemClock.uptimeMillis() - lastTouchUpdateMs < 250L
                && Math.abs(lastTouchScreenX - centerX) <= w * 0.85f
                && Math.abs(lastTouchScreenY - centerY) <= h * 0.85f) {
            lightScreenX = lastTouchScreenX;
            lightScreenY = lastTouchScreenY;
        }

        // Fade neighbor glows belonging to keys that are no longer pressed (keep active second-thumb glows).
        for (int i = 0, n = activeStates.size(); i < n; i++) {
            KeyAnimState ost = activeStates.get(i);
            if (ost.neighborTarget <= 0f) continue;
            View src = ost.neighborSourceRef != null ? ost.neighborSourceRef.get() : null;
            boolean srcStillPressed = src != null && src != pressedKey && isKeyCurrentlyPressed(src);
            if (!srcStillPressed) {
                ost.neighborTarget = 0f;
                ost.neighborResponse = 0.30f;
                ost.neighborActive = true;
            }
        }

        float radiusPx = 76f * density;
        neighborScratch.clear();
        GlassVisualRuntime.collectNeighborKeyViews(pressedKey, neighborScratch);
        WeakReference<View> sourceRef = pressedKeyRef != null
                ? pressedKeyRef : new WeakReference<>(pressedKey);

        for (int i = 0, n = neighborScratch.size(); i < n; i++) {
            View neighbor = neighborScratch.get(i);
            if (neighbor == null || neighbor == pressedKey
                    || !neighbor.isAttachedToWindow() || neighbor.getVisibility() != View.VISIBLE) {
                continue;
            }
            int nw = neighbor.getWidth();
            int nh = neighbor.getHeight();
            if (nw <= 0 || nh <= 0) continue;

            neighbor.getLocationOnScreen(neighborLocScratch);
            float closestX = Math.max(neighborLocScratch[0], Math.min(lightScreenX, neighborLocScratch[0] + nw));
            float closestY = Math.max(neighborLocScratch[1], Math.min(lightScreenY, neighborLocScratch[1] + nh));
            float dx = closestX - lightScreenX;
            float dy = closestY - lightScreenY;
            float dist = (float) Math.hypot(dx, dy);
            if (dist >= radiusPx) continue;

            float proximity = clamp01(1f - dist / radiusPx);
            float target = (float) Math.pow(proximity, 1.75) * 0.90f;
            if (target < 0.08f) continue;

            KeyAnimState nst = findState(neighbor);
            boolean newlyObtained = false;
            if (nst == null) {
                nst = obtainState(neighbor);
                newlyObtained = true;
            }
            if (nst.cachedTargetCount == 0) {
                cacheTargetsForKey(neighbor, nst);
            }
            if (nst.cachedTargetCount == 0) {
                if (newlyObtained) {
                    recycleState(nst);
                }
                continue;
            }
            if (newlyObtained) {
                activeStates.add(nst);
            }
            nst.neighborSourceRef = sourceRef;
            nst.neighborLightX = lightScreenX - neighborLocScratch[0];
            nst.neighborLightY = lightScreenY - neighborLocScratch[1];
            nst.neighborRadiusPx = radiusPx * 1.15f;
            nst.neighborTarget = target;
            nst.neighborResponse = 0.14f;
            nst.neighborActive = true;
        }
        neighborScratch.clear();
    }

    private void releaseNeighborGlowsFor(View releasedKey) {
        for (int i = 0, n = activeStates.size(); i < n; i++) {
            KeyAnimState st = activeStates.get(i);
            if (st.neighborTarget <= 0f && st.neighborValue <= 0.002f) continue;
            View src = st.neighborSourceRef != null ? st.neighborSourceRef.get() : null;
            if (src == null || (releasedKey != null && src == releasedKey) || !isKeyCurrentlyPressed(src)) {
                st.neighborTarget = 0f;
                st.neighborResponse = 0.34f;
                st.neighborActive = true;
            }
        }
    }

    private boolean isKeyCurrentlyPressed(View keyView) {
        if (keyView == null || !keyView.isAttachedToWindow() || keyView.getVisibility() != View.VISIBLE) {
            return false;
        }
        KeyAnimState st = findState(keyView);
        return st != null && st.pressed && keyView.isPressed();
    }

    private static void beginRelease(KeyAnimState st, int springStrength, boolean releaseNeighbor) {
        st.pressed = false;
        if (st.springActive || Math.abs(st.scaleValue - 1.0f) > 0.001f || st.scaleTarget < 0.999f) {
            st.scaleTarget = 1.0f;
            st.scaleResponse = springStrength == Prefs.SPRING_BOUNCY ? 0.34f : 0.28f;
            st.scaleBounce = springStrength == Prefs.SPRING_SUBTLE ? 0.18f
                    : (springStrength == Prefs.SPRING_BOUNCY ? 0.44f : 0.30f);
            st.springActive = true;
        }

        if (st.spotActive || st.spotValue > 0.001f || st.spotTarget > 0.001f) {
            st.spotTarget = 0.0f;
            st.spotResponse = 0.34f;
            st.spotExtinguishing = true;
            st.spotActive = true;
        }

        if (releaseNeighbor && (st.neighborTarget > 0f || st.neighborValue > 0.002f)) {
            st.neighborTarget = 0.0f;
            st.neighborResponse = 0.34f;
            st.neighborActive = true;
        }
    }

    private static float computePressTargetScale(int width, int height, float density, int strength) {
        float w = (float) width;
        float h = (float) height;
        float minArea = 24f * density * 24f * density;
        float maxArea = 150f * density * 150f * density;
        float areaProgress = clamp01((w * h - minArea) / Math.max(1f, maxArea - minArea));
        float easedArea = 1f - (1f - areaProgress) * (1f - areaProgress) * (1f - areaProgress);
        float areaScale = 0.89f + 0.08f * easedArea;

        float aspect = Math.max(w, h) / Math.max(1f, Math.min(w, h));
        float target;
        if (aspect > 2.0f) {
            float ap = clamp01((aspect - 2f) / 10f);
            float easedAspect = 1f - (1f - ap) * (1f - ap) * (1f - ap);
            float aspectScale = 0.91f + 0.07f * easedAspect;
            target = (areaScale + aspectScale) * 0.5f;
        } else {
            target = areaScale;
        }

        float delta = 1f - target;
        if (strength == Prefs.SPRING_SUBTLE) {
            delta *= 0.62f;
        } else if (strength == Prefs.SPRING_BOUNCY) {
            delta *= 1.30f;
        }
        return Math.max(0.85f, Math.min(0.985f, 1f - delta));
    }

    private void updateRefreshRateHint(View view) {
        try {
            Display d = view.getDisplay();
            if (d != null) {
                float hz = d.getRefreshRate();
                if (hz >= 55f && hz <= 240f) {
                    defaultFrameDt = 1f / hz;
                }
            }
        } catch (Throwable ignored) { }
    }

    private void scheduleFrameIfNeeded() {
        if (!frameScheduled && !activeStates.isEmpty()) {
            frameScheduled = true;
            lastFrameNanos = 0L;
            Choreographer.getInstance().postFrameCallback(this);
        }
    }

    @Override
    public void doFrame(long frameTimeNanos) {
        frameScheduled = false;
        try {
            float dt = lastFrameNanos == 0L
                    ? defaultFrameDt
                    : Math.min(MAX_DT, Math.max(MIN_DT, (frameTimeNanos - lastFrameNanos) / 1_000_000_000f));
            lastFrameNanos = frameTimeNanos;
            long nowMs = SystemClock.uptimeMillis();

            for (int i = activeStates.size() - 1; i >= 0; i--) {
                KeyAnimState st = activeStates.get(i);
                try {
                    View view = st.viewRef != null ? st.viewRef.get() : null;
                    if (view == null || !view.isAttachedToWindow() || view.getVisibility() != View.VISIBLE) {
                        boolean wasPressed = st.pressed;
                        st.pressed = false;
                        if (view != null) {
                            if (view.getScaleX() != 1f || view.getScaleY() != 1f) {
                                view.setScaleX(1f);
                                view.setScaleY(1f);
                            }
                            clearCachedOrTreeDrawables(view, st);
                        }
                        activeStates.remove(i);
                        recycleState(st);
                        if (wasPressed) {
                            releaseNeighborGlowsFor(view);
                        }
                        continue;
                    }

                    // Watchdog: if Gboard clears pressed state internally without dispatching setPressed(false),
                    // detect it on the next frame and release cleanly.
                    if (st.pressed && !view.isPressed() && (nowMs - st.pressStartMs) > 24L) {
                        beginRelease(st, lastSpringStrength, false);
                        releaseNeighborGlowsFor(view);
                    }

                    // Neighbor watchdog: ensure orphaned neighbor glows always fade out to rest.
                    if (st.neighborTarget > 0f || (!st.neighborActive && st.neighborValue >= 0.004f)) {
                        View src = st.neighborSourceRef != null ? st.neighborSourceRef.get() : null;
                        if (src == null || !isKeyCurrentlyPressed(src)) {
                            st.neighborTarget = 0f;
                            st.neighborResponse = 0.34f;
                            st.neighborActive = true;
                        }
                    }

                    if (st.springActive) {
                        stepSpring(st, dt);
                        view.setScaleX(st.scaleValue);
                        view.setScaleY(st.scaleValue);
                    }

                    if (st.spotActive) {
                        stepSpotlight(st, dt);
                        float baseR = st.maxDim * 0.36f;
                        float endR = st.maxDim * 1.15f;
                        float radius = baseR + (endR - baseR) * st.spotValue
                                + (st.spotExtinguishing && st.spotValue > 0f ? endR * 0.55f * (1f - st.spotValue) : 0f);
                        float lx = st.hasHotspot ? st.hotspotX : Float.NaN;
                        float ly = st.hasHotspot ? st.hotspotY : Float.NaN;
                        applySpotlightToCached(st, st.spotValue, lx, ly, radius);
                    }

                    if (st.neighborActive) {
                        stepNeighborGlow(st, dt);
                        applyNeighborGlowToCached(
                                st, st.neighborValue, st.neighborLightX, st.neighborLightY, st.neighborRadiusPx);
                    }

                    boolean atRest = !st.pressed
                            && !st.springActive
                            && !st.spotActive
                            && !st.neighborActive
                            && Math.abs(st.scaleValue - 1f) < 0.003f
                            && st.spotValue < 0.004f
                            && st.neighborValue < 0.004f;
                    if (atRest) {
                        if (view.getScaleX() != 1f || view.getScaleY() != 1f) {
                            view.setScaleX(1f);
                            view.setScaleY(1f);
                        }
                        applySpotlightToCached(st, 0f, Float.NaN, Float.NaN, 0f);
                        applyNeighborGlowToCached(st, 0f, 0f, 0f, 0f);
                        activeStates.remove(i);
                        recycleState(st);
                    }
                } catch (Throwable ignored) {
                    activeStates.remove(i);
                    recycleState(st);
                }
            }

            if (!activeStates.isEmpty()) {
                frameScheduled = true;
                Choreographer.getInstance().postFrameCallback(this);
            }
        } catch (Throwable ignored) {
            resetAll();
        }
    }

    private static void stepSpring(KeyAnimState st, float dt) {
        int steps = Math.max(2, (int) Math.ceil(dt / 0.008f));
        float subDt = dt / steps;
        float omega = (float) (2.0 * Math.PI / Math.max(0.05f, st.scaleResponse));
        float stiffness = omega * omega;
        float damping = 2f * (1f - st.scaleBounce) * omega;

        for (int i = 0; i < steps; i++) {
            float disp = st.scaleValue - st.scaleTarget;
            float accel = -stiffness * disp - damping * st.scaleVelocity;
            st.scaleVelocity += accel * subDt;
            st.scaleValue += st.scaleVelocity * subDt;
        }

        if (Math.abs(st.scaleValue - st.scaleTarget) < 0.0008f
                && Math.abs(st.scaleVelocity) < 0.008f) {
            st.scaleValue = st.scaleTarget;
            st.scaleVelocity = 0f;
            st.springActive = false;
        }
    }

    private static void stepSpotlight(KeyAnimState st, float dt) {
        int steps = Math.max(2, (int) Math.ceil(dt / 0.008f));
        float subDt = dt / steps;
        float omega = (float) (2.0 * Math.PI / Math.max(0.05f, st.spotResponse));
        float stiffness = omega * omega;
        float damping = 2f * omega;

        for (int i = 0; i < steps; i++) {
            float disp = st.spotValue - st.spotTarget;
            float accel = -stiffness * disp - damping * st.spotVelocity;
            st.spotVelocity += accel * subDt;
            st.spotValue = clamp01(st.spotValue + st.spotVelocity * subDt);
        }

        if (Math.abs(st.spotValue - st.spotTarget) < 0.004f
                && Math.abs(st.spotVelocity) < 0.02f) {
            st.spotValue = st.spotTarget;
            st.spotVelocity = 0f;
            st.spotActive = false;
        }
    }

    private static void stepNeighborGlow(KeyAnimState st, float dt) {
        int steps = Math.max(2, (int) Math.ceil(dt / 0.008f));
        float subDt = dt / steps;
        float omega = (float) (2.0 * Math.PI / Math.max(0.05f, st.neighborResponse));
        float stiffness = omega * omega;
        float damping = 2f * omega;

        for (int i = 0; i < steps; i++) {
            float disp = st.neighborValue - st.neighborTarget;
            float accel = -stiffness * disp - damping * st.neighborVelocity;
            st.neighborVelocity += accel * subDt;
            st.neighborValue = clamp01(st.neighborValue + st.neighborVelocity * subDt);
        }

        if (Math.abs(st.neighborValue - st.neighborTarget) < 0.004f
                && Math.abs(st.neighborVelocity) < 0.02f) {
            st.neighborValue = st.neighborTarget;
            st.neighborVelocity = 0f;
            st.neighborActive = false;
        }
    }

    private KeyAnimState findState(View keyView) {
        for (int i = 0, n = activeStates.size(); i < n; i++) {
            KeyAnimState st = activeStates.get(i);
            if (st.viewRef != null && st.viewRef.get() == keyView) {
                return st;
            }
        }
        return null;
    }

    private KeyAnimState obtainState(View keyView) {
        KeyAnimState st = poolCount > 0 ? statePool[--poolCount] : new KeyAnimState();
        if (poolCount >= 0 && poolCount < statePool.length) {
            statePool[poolCount] = null;
        }
        st.reset(keyView);
        return st;
    }

    private void recycleState(KeyAnimState st) {
        st.clearRefs();
        if (poolCount < POOL_CAPACITY) {
            statePool[poolCount++] = st;
        }
    }

    /**
     * Caches up to {@link #MAX_CACHED_TARGETS} {@link GlassKeyEffectTarget} drawables and their
     * offsets relative to {@code keyView} once per press so {@link #doFrame(long)} runs in O(1).
     */
    private static void cacheTargetsForKey(View keyView, KeyAnimState st) {
        st.cachedTargetCount = 0;
        addIfTarget(keyView.getBackground(), 0f, 0f, st);
        if (keyView instanceof ImageView img) {
            addIfTarget(img.getDrawable(), 0f, 0f, st);
        }
        if (keyView instanceof ViewGroup group) {
            for (int i = 0, c = group.getChildCount(); i < c && st.cachedTargetCount < MAX_CACHED_TARGETS; i++) {
                View child = group.getChildAt(i);
                float cx = child.getLeft();
                float cy = child.getTop();
                addIfTarget(child.getBackground(), cx, cy, st);
                if (child instanceof ImageView img) {
                    addIfTarget(img.getDrawable(), cx, cy, st);
                }
                if (child instanceof ViewGroup sub && st.cachedTargetCount < MAX_CACHED_TARGETS) {
                    for (int j = 0, sc = sub.getChildCount(); j < sc && st.cachedTargetCount < MAX_CACHED_TARGETS; j++) {
                        View grand = sub.getChildAt(j);
                        float gx = cx + grand.getLeft();
                        float gy = cy + grand.getTop();
                        addIfTarget(grand.getBackground(), gx, gy, st);
                        if (grand instanceof ImageView img2) {
                            addIfTarget(img2.getDrawable(), gx, gy, st);
                        }
                    }
                }
            }
        }
    }

    private static void addIfTarget(Drawable d, float offX, float offY, KeyAnimState st) {
        if (!(d instanceof GlassKeyEffectTarget target) || st.cachedTargetCount >= MAX_CACHED_TARGETS) {
            return;
        }
        for (int i = 0; i < st.cachedTargetCount; i++) {
            if (st.cachedTargets[i] == target) return;
        }
        int idx = st.cachedTargetCount++;
        st.cachedTargets[idx] = target;
        st.targetOffsetX[idx] = offX;
        st.targetOffsetY[idx] = offY;
    }

    private static void applySpotlightToCached(
            KeyAnimState st, float alpha, float localX, float localY, float radiusPx) {
        boolean hasCoords = !Float.isNaN(localX) && !Float.isNaN(localY);
        for (int i = 0; i < st.cachedTargetCount; i++) {
            GlassKeyEffectTarget t = st.cachedTargets[i];
            if (t != null) {
                float tx = hasCoords ? (localX - st.targetOffsetX[i]) : Float.NaN;
                float ty = hasCoords ? (localY - st.targetOffsetY[i]) : Float.NaN;
                t.setSpotlightState(alpha, tx, ty, radiusPx);
            }
        }
    }

    private static void applyNeighborGlowToCached(
            KeyAnimState st, float alpha, float localLightX, float localLightY, float radiusPx) {
        for (int i = 0; i < st.cachedTargetCount; i++) {
            GlassKeyEffectTarget t = st.cachedTargets[i];
            if (t != null) {
                t.setNeighborGlowState(
                        alpha, localLightX - st.targetOffsetX[i], localLightY - st.targetOffsetY[i], radiusPx);
            }
        }
    }

    private static void clearCachedOrTreeDrawables(View root, KeyAnimState st) {
        if (st.cachedTargetCount > 0) {
            for (int i = 0; i < st.cachedTargetCount; i++) {
                GlassKeyEffectTarget t = st.cachedTargets[i];
                if (t != null) t.clearDynamicEffects();
            }
        } else {
            clearTreeDrawables(root);
        }
    }

    private static void clearTreeDrawables(View root) {
        clearDrawable(root.getBackground());
        if (root instanceof ImageView img) clearDrawable(img.getDrawable());
        if (root instanceof ViewGroup group) {
            for (int i = 0, c = group.getChildCount(); i < c; i++) {
                View child = group.getChildAt(i);
                clearDrawable(child.getBackground());
                if (child instanceof ImageView img) clearDrawable(img.getDrawable());
                if (child instanceof ViewGroup sub) {
                    for (int j = 0, sc = sub.getChildCount(); j < sc; j++) {
                        View grand = sub.getChildAt(j);
                        clearDrawable(grand.getBackground());
                        if (grand instanceof ImageView img2) clearDrawable(img2.getDrawable());
                    }
                }
            }
        }
    }

    private static void clearDrawable(Drawable d) {
        if (d instanceof GlassKeyEffectTarget target) {
            target.clearDynamicEffects();
        }
    }

    private static void propagateHotspotTree(View root, float x, float y) {
        setDrawableHotspot(root.getBackground(), x, y);
        if (root instanceof ImageView img) {
            setDrawableHotspot(img.getDrawable(), x, y);
        }
        if (root instanceof ViewGroup group) {
            for (int i = 0, c = group.getChildCount(); i < c; i++) {
                View child = group.getChildAt(i);
                float cx = x - child.getLeft();
                float cy = y - child.getTop();
                setDrawableHotspot(child.getBackground(), cx, cy);
                if (child instanceof ImageView img) {
                    setDrawableHotspot(img.getDrawable(), cx, cy);
                }
                if (child instanceof ViewGroup sub) {
                    for (int j = 0, sc = sub.getChildCount(); j < sc; j++) {
                        View grand = sub.getChildAt(j);
                        float gx = cx - grand.getLeft();
                        float gy = cy - grand.getTop();
                        setDrawableHotspot(grand.getBackground(), gx, gy);
                        if (grand instanceof ImageView img2) {
                            setDrawableHotspot(img2.getDrawable(), gx, gy);
                        }
                    }
                }
            }
        }
    }

    private static void setDrawableHotspot(Drawable d, float x, float y) {
        if (d instanceof GlassKeyEffectTarget target) {
            target.setHotspotCoords(x, y);
        }
    }

    private static float clamp01(float v) {
        return Math.max(0f, Math.min(1f, v));
    }

    private static final class KeyAnimState {
        WeakReference<View> viewRef;
        WeakReference<View> neighborSourceRef;
        final GlassKeyEffectTarget[] cachedTargets = new GlassKeyEffectTarget[MAX_CACHED_TARGETS];
        final float[] targetOffsetX = new float[MAX_CACHED_TARGETS];
        final float[] targetOffsetY = new float[MAX_CACHED_TARGETS];
        int cachedTargetCount;

        boolean pressed;
        long pressStartMs;

        float scaleValue = 1.0f;
        float scaleVelocity;
        float scaleTarget = 1.0f;
        float scaleResponse = 0.15f;
        float scaleBounce;
        boolean springActive;

        float spotValue;
        float spotVelocity;
        float spotTarget;
        float spotResponse = 0.13f;
        boolean spotExtinguishing;
        boolean spotActive;
        float maxDim = 96f;
        float hotspotX;
        float hotspotY;
        boolean hasHotspot;

        float neighborValue;
        float neighborVelocity;
        float neighborTarget;
        float neighborResponse = 0.14f;
        float neighborLightX;
        float neighborLightY;
        float neighborRadiusPx;
        boolean neighborActive;

        void reset(View keyView) {
            clearRefs();
            this.viewRef = new WeakReference<>(keyView);
            this.pressed = false;
            this.pressStartMs = 0L;
            this.scaleValue = 1.0f;
            this.scaleVelocity = 0f;
            this.scaleTarget = 1.0f;
            this.scaleResponse = 0.15f;
            this.scaleBounce = 0f;
            this.springActive = false;
            this.spotValue = 0f;
            this.spotVelocity = 0f;
            this.spotTarget = 0f;
            this.spotResponse = 0.13f;
            this.spotExtinguishing = false;
            this.spotActive = false;
            this.maxDim = 96f;
            this.hotspotX = 0f;
            this.hotspotY = 0f;
            this.hasHotspot = false;
            this.neighborValue = 0f;
            this.neighborVelocity = 0f;
            this.neighborTarget = 0f;
            this.neighborResponse = 0.14f;
            this.neighborLightX = 0f;
            this.neighborLightY = 0f;
            this.neighborRadiusPx = 0f;
            this.neighborActive = false;
        }

        void clearRefs() {
            this.viewRef = null;
            this.neighborSourceRef = null;
            for (int i = 0; i < cachedTargetCount; i++) {
                cachedTargets[i] = null;
            }
            cachedTargetCount = 0;
        }
    }
}
