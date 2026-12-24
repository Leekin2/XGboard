package io.github.leekin2.xgboard.visual;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.view.MotionEvent;
import android.view.View;
import java.lang.ref.WeakReference;
import java.util.WeakHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Motion and fingertip-tracking coordinator invoked by {@code GlassVisualHooks} (from
 * {@code InputView.dispatchTouchEvent} and {@code SoftKeyView.setPressed}) and directly by
 * {@code GlassKeyDrawable}/{@code GlassActionKeyDrawable} ({@code setHotspot} and fallback
 * {@code onStateChange}).
 *
 * <p>Never consumes or modifies {@link MotionEvent}s and never triggers OEM-specific haptics
 * (XGboard uses its own {@code Prefs.HAPTICS} + {@code DeviceCapabilities.supportsHaptics} path).
 */
public final class GlassMotionRuntime {
    private static final WeakHashMap<Drawable, WeakReference<View>> DRAWABLE_OWNERS = new WeakHashMap<>();
    private static final CopyOnWriteArrayList<WeakReference<Class<?>>> PRESS_HOOKED_CLASSES =
            new CopyOnWriteArrayList<>();
    private static final int[] TOUCH_ORIGIN_SCRATCH = new int[2];

    private static volatile boolean sPressHookActive;

    private GlassMotionRuntime() { }

    public static void setPressHookActive(boolean active) {
        sPressHookActive = active;
    }

    public static boolean isPressHookActive() {
        return sPressHookActive;
    }

    /** Registers a view class whose {@code setPressed(boolean)} is directly hooked by {@link GlassVisualHooks}. */
    public static void registerPressHookedClass(Class<?> cls) {
        if (cls == null) return;
        for (int i = 0, n = PRESS_HOOKED_CLASSES.size(); i < n; i++) {
            if (PRESS_HOOKED_CLASSES.get(i).get() == cls) {
                sPressHookActive = true;
                return;
            }
        }
        PRESS_HOOKED_CLASSES.add(new WeakReference<>(cls));
        sPressHookActive = true;
    }

    private static boolean isPressHookedView(View view) {
        if (view == null) return false;
        for (int i = 0, n = PRESS_HOOKED_CLASSES.size(); i < n; i++) {
            Class<?> cls = PRESS_HOOKED_CLASSES.get(i).get();
            if (cls != null && cls.isInstance(view)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Associates a styled key drawable with its owning key {@link View} so zero-hook
     * {@link Drawable#setHotspot(float, float)} and fallback {@code onStateChange} callbacks
     * route straight into {@link GlassSpringEngine}.
     */
    public static void registerKeyDrawableOwner(Drawable drawable, View keyView) {
        if (drawable == null || keyView == null) return;
        synchronized (DRAWABLE_OWNERS) {
            DRAWABLE_OWNERS.put(drawable, new WeakReference<>(keyView));
        }
    }

    /**
     * Read-only touch observer for {@code InputView.dispatchTouchEvent}.
     * Supports multi-thumb typing via {@code ACTION_POINTER_DOWN} with window-to-screen offset
     * translation and releases all keys only on final {@code ACTION_UP} / {@code ACTION_CANCEL}.
     */
    public static void onInputViewTouchEvent(View inputView, MotionEvent event) {
        try {
            if (inputView == null || event == null) return;
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                GlassSpringEngine.get().releaseAllPressed();
                return;
            }
            Context ctx = inputView.getContext();
            if (ctx == null) return;
            GlassVisualConfig cfg = GlassVisualConfig.current(ctx);
            if (!cfg.neighborGlow || cfg.powerSaveMode || cfg.reducedMotion) {
                return;
            }
            if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN) {
                int idx = event.getActionIndex();
                if (idx >= 0 && idx < event.getPointerCount()) {
                    inputView.getLocationOnScreen(TOUCH_ORIGIN_SCRATCH);
                    float sx = TOUCH_ORIGIN_SCRATCH[0] + event.getX(idx);
                    float sy = TOUCH_ORIGIN_SCRATCH[1] + event.getY(idx);
                    GlassSpringEngine.get().updateLiveTouchScreenPos(sx, sy);
                }
            } else if (action == MotionEvent.ACTION_MOVE) {
                int count = event.getPointerCount();
                if (count > 0) {
                    int idx = count - 1;
                    inputView.getLocationOnScreen(TOUCH_ORIGIN_SCRATCH);
                    float sx = TOUCH_ORIGIN_SCRATCH[0] + event.getX(idx);
                    float sy = TOUCH_ORIGIN_SCRATCH[1] + event.getY(idx);
                    GlassSpringEngine.get().updateLiveTouchScreenPos(sx, sy);
                }
            }
        } catch (Throwable ignored) { }
    }

    public static void onKeyPressedChanged(View keyView, boolean pressed) {
        try {
            if (keyView == null) return;
            Context context = keyView.getContext();
            if (context == null) return;

            GlassVisualConfig cfg = GlassVisualConfig.current(context);
            if (!cfg.isAnyMotionFeatureActive() || cfg.powerSaveMode || cfg.reducedMotion) {
                GlassSpringEngine.get().resetAll();
                if (keyView.getScaleX() != 1.0f || keyView.getScaleY() != 1.0f) {
                    keyView.setScaleX(1.0f);
                    keyView.setScaleY(1.0f);
                }
                return;
            }

            // Skip candidate suggestion chips that do not represent tactile keycaps.
            Object tag = keyView.getTag();
            if (tag instanceof String s && s.contains(".for-candidate-key")) {
                return;
            }

            boolean spring = cfg.springPress;
            boolean spotlight = cfg.touchSpotlight;
            boolean neighborGlow = cfg.neighborGlow;
            if (spring || spotlight || neighborGlow) {
                GlassSpringEngine.get().onKeyPress(
                        keyView, pressed, spring, spotlight, neighborGlow, cfg.springStrength);
            }
        } catch (Throwable ignored) {
            // Never disrupt keyboard input handling.
        }
    }

    public static void onKeyHotspotChanged(View keyView, float x, float y) {
        try {
            if (keyView == null) return;
            Context context = keyView.getContext();
            if (context == null) return;
            GlassVisualConfig cfg = GlassVisualConfig.current(context);
            if (!cfg.touchSpotlight || cfg.powerSaveMode || cfg.reducedMotion) return;
            GlassSpringEngine.get().updateHotspot(keyView, x, y);
        } catch (Throwable ignored) { }
    }

    public static void onDrawableHotspot(Drawable drawable, View ownerHint, float x, float y) {
        try {
            GlassKeyEffectTarget target = drawable instanceof GlassKeyEffectTarget t ? t : null;
            if (target != null) {
                target.setHotspotCoords(x, y);
            }
            View owner = ownerHint != null ? ownerHint : lookupDrawableOwner(drawable);
            if (owner != null) {
                Context context = owner.getContext();
                if (context == null) return;
                GlassVisualConfig cfg = GlassVisualConfig.current(context);
                if (!cfg.touchSpotlight || cfg.powerSaveMode || cfg.reducedMotion) return;
                GlassSpringEngine.get().updateHotspotForTarget(owner, target, x, y);
            }
        } catch (Throwable ignored) { }
    }

    public static void onDrawableStatePressed(Drawable drawable, boolean pressed) {
        try {
            View owner = lookupDrawableOwner(drawable);
            if (owner == null || isPressHookedView(owner)) return;
            onKeyPressedChanged(owner, pressed);
        } catch (Throwable ignored) { }
    }

    public static void resetAll() {
        try {
            GlassSpringEngine.get().resetAll();
        } catch (Throwable ignored) { }
    }

    private static View lookupDrawableOwner(Drawable drawable) {
        if (drawable == null) return null;
        synchronized (DRAWABLE_OWNERS) {
            WeakReference<View> ref = DRAWABLE_OWNERS.get(drawable);
            return ref != null ? ref.get() : null;
        }
    }
}
