package io.github.leekin2.xgboard;

import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.util.ArrayList;

/**
 * Single SoftKeyboardView.dispatchTouchEvent hook shared by our floating header buttons and
 * BarOverlay views. Gboard hands every touch on a SoftKeyboardView directly to its key handler,
 * so normal child views would never receive clicks without this routing. Main thread only.
 */
final class BarTouch {
    private static final String SOFT_KEYBOARD_VIEW =
            "com.google.android.libraries.inputmethod.widgets.SoftKeyboardView";

    private final XGboardModule module;
    private final ClassLoader loader;
    private final ArrayList<WeakReference<View>> views = new ArrayList<>(4);

    private Runnable onKeysTouched;
    private boolean hookAttempted;
    private boolean gestureActive;
    private WeakReference<ViewGroup> activeHost = new WeakReference<>(null);
    private WeakReference<View> activeTarget = new WeakReference<>(null);

    BarTouch(XGboardModule module, ClassLoader loader) {
        this.module = module;
        this.loader = loader;
    }

    void add(View v) {
        if (v == null) return;
        ensureHook();
        boolean present = false;
        for (int i = views.size() - 1; i >= 0; i--) {
            View existing = views.get(i).get();
            if (existing == null) {
                views.remove(i);
            } else if (existing == v) {
                present = true;
            }
        }
        if (!present) {
            views.add(new WeakReference<>(v));
        }
    }

    void remove(View v) {
        if (v == null) return;
        for (int i = views.size() - 1; i >= 0; i--) {
            View existing = views.get(i).get();
            if (existing == null || existing == v) {
                views.remove(i);
            }
        }
    }

    /** Runs {@code r} on every new touch of a keyboard that holds none of our views. Null ends it. */
    void setOnKeysTouched(Runnable r) {
        onKeysTouched = r;
    }

    private void ensureHook() {
        if (hookAttempted) return;
        hookAttempted = true;
        if (loader == null) return;
        try {
            Class<?> cls = loader.loadClass(SOFT_KEYBOARD_VIEW);
            Method dispatch = findDispatchTouchEvent(cls);
            if (dispatch == null) return;
            module.hook(dispatch, chain -> {
                // Fast path: zero allocations when none of our views live in this host.
                if (gestureActive && activeHost.get() == null) {
                    clearGesture();
                }
                if (views.isEmpty() && !gestureActive) {
                    return chain.proceed();
                }
                Object self = chain.getThisObject();
                if (!(self instanceof ViewGroup host)) {
                    return chain.proceed();
                }
                boolean isGestureHost = gestureActive && activeHost.get() == host;
                Object arg = chain.getArg(0);
                if (!isGestureHost && !hasOwnChild(host)) {
                    Runnable touched = onKeysTouched;
                    if (touched != null && arg instanceof MotionEvent ev
                            && ev.getActionMasked() == MotionEvent.ACTION_DOWN) {
                        try {
                            touched.run();
                        } catch (Throwable ignored) { }
                    }
                    return chain.proceed();
                }
                if (arg instanceof MotionEvent ev) {
                    try {
                        if (handleTouch(host, ev, isGestureHost)) {
                            return Boolean.TRUE;
                        }
                    } catch (Throwable ignored) { }
                }
                return chain.proceed();
            });
        } catch (Throwable failure) {
            module.error("bar touch hook unavailable", failure);
        }
    }

    /** Only a method of Gboard's own: Android's would put the hook on every view there is. */
    private static Method findDispatchTouchEvent(Class<?> cls) {
        for (Class<?> c = cls; c != null && !c.getName().startsWith("android."); c = c.getSuperclass()) {
            try {
                return c.getDeclaredMethod("dispatchTouchEvent", MotionEvent.class);
            } catch (NoSuchMethodException ignored) { }
        }
        return null;
    }

    private boolean hasOwnChild(ViewGroup host) {
        for (int i = views.size() - 1; i >= 0; i--) {
            View v = views.get(i).get();
            if (v == null) {
                views.remove(i);
            } else if (v.getParent() == host) {
                return true;
            }
        }
        return false;
    }

    private boolean isOwnView(View candidate) {
        for (int i = views.size() - 1; i >= 0; i--) {
            View v = views.get(i).get();
            if (v == null) {
                views.remove(i);
            } else if (v == candidate) {
                return true;
            }
        }
        return false;
    }

    private boolean handleTouch(ViewGroup host, MotionEvent ev, boolean isGestureHost) {
        int action = ev.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            clearGesture();
            View hit = hitTopOwnView(host, ev.getX(), ev.getY());
            if (hit == null) return false;
            gestureActive = true;
            activeHost = new WeakReference<>(host);
            activeTarget = new WeakReference<>(hit);
            dispatchTo(hit, ev);
            return true;
        }

        if (!isGestureHost) {
            return false;
        }

        View target = activeTarget.get();
        boolean ending = action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL;
        try {
            if (target != null && target.getParent() == host && target.isAttachedToWindow()) {
                dispatchTo(target, ev);
            }
        } finally {
            if (ending) {
                clearGesture();
            }
        }
        // Swallow the rest of our gesture even if the target left the host meanwhile.
        return true;
    }

    private View hitTopOwnView(ViewGroup host, float x, float y) {
        for (int i = host.getChildCount() - 1; i >= 0; i--) {
            View child = host.getChildAt(i);
            if (!isOwnView(child)) continue;
            // One that is switched off takes the touch too: Gboard would press the nearest key.
            if (child.getVisibility() != View.VISIBLE || child.getAlpha() <= 0.05f) continue;
            // A bar of ours stands for its whole host, also where the host has padding: Gboard would
            // press the nearest key below it.
            if (child instanceof BarOverlay) return child;
            float cx = child.getX();
            float cy = child.getY();
            if (x >= cx && x < cx + child.getWidth() && y >= cy && y < cy + child.getHeight()) {
                return child;
            }
        }
        return null;
    }

    private void clearGesture() {
        gestureActive = false;
        activeHost = new WeakReference<>(null);
        activeTarget = new WeakReference<>(null);
    }

    private static void dispatchTo(View target, MotionEvent ev) {
        MotionEvent copy = MotionEvent.obtain(ev);
        copy.offsetLocation(-target.getX(), -target.getY());
        try {
            target.dispatchTouchEvent(copy);
        } finally {
            copy.recycle();
        }
    }
}
