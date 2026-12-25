package io.github.leekin2.xgboard.visual;

import android.util.Log;
import android.view.MotionEvent;
import android.view.View;
import io.github.leekin2.xgboard.xiaomi.XiaomiHyperMaterial;
import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.Constructor;
import java.lang.reflect.Executable;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Installs targeted LSPosed hooks on Gboard's core keyboard, key, popup, and toolbox panel views
 * without ever hooking global {@code android.view.View} methods.
 *
 * <p>Every target class is isolated in its own {@code try-catch} block so Gboard beta/stable
 * renames leave remaining features and stock Gboard intact. Chained constructors are deduplicated
 * via private non-app view tag IDs ({@code 0x6e0b5a10..12}).
 */
public final class GlassVisualHooks {
    private static final String TAG = "XGboard";

    private static final String INPUT_VIEW_CLASS =
            "com.google.android.libraries.inputmethod.inputview.InputView";
    private static final String SOFT_KEY_VIEW_CLASS =
            "com.google.android.libraries.inputmethod.widgets.SoftKeyView";
    private static final String[] POPUP_VIEW_CLASSES = {
            "com.google.android.libraries.inputmethod.popup.BasicPopupView",
            "com.google.android.libraries.inputmethod.popup.SilkRectangularPopupView",
            "com.google.android.libraries.inputmethod.popup.MaterialRectangularPopupView"
    };
    private static final String ACCESS_POINTS_PANEL_CLASS =
            "com.google.android.libraries.inputmethod.accesspoint.widget.AccessPointsPanelV2";
    private static final String SHADOWED_VIEW_CLASS =
            "com.google.android.libraries.inputmethod.widgets.ShadowedSoftKeyboardView";
    private static final String MINIMIZED_BAR_CLASS =
            "com.google.android.libraries.inputmethod.companionwidget.widget.WidgetSoftKeyboardView";

    // Non-app package byte (0x6e) avoids Gboard's 0x7f R.id space and GboardExtras' 0x6e0b5a01..05.
    private static final int TAG_INPUT_VIEW_WATCHED = 0x6e0b5a10;
    private static final int TAG_POPUP_WATCHED = 0x6e0b5a11;
    private static final int TAG_PANEL_WATCHED = 0x6e0b5a12;

    private static final Set<ClassLoader> INSTALLED_LOADERS =
            Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));

    private GlassVisualHooks() { }

    /** Installs all visual, motion, popup, and panel hooks for the given Gboard ClassLoader. */
    public static void install(XposedInterface xposed, ClassLoader loader) {
        if (xposed == null || loader == null || !INSTALLED_LOADERS.add(loader)) return;

        Set<Executable> hooked = new HashSet<>();
        boolean inputReady = hookInputView(xposed, loader, hooked);
        boolean softKeyPressHooked = hookSoftKeyView(xposed, loader, hooked);
        int popupCount = hookPopupViews(xposed, loader, hooked);
        boolean panelReady = hookAccessPointsPanel(xposed, loader, hooked);
        boolean barShadowHooked = hookMinimizedBarShadow(xposed, loader, hooked);

        String summary = "visual hooks ready: input=" + inputReady
                + ", softKeyPress=" + softKeyPressHooked
                + ", popups=" + popupCount
                + ", panel=" + panelReady
                + ", barShadow=" + barShadowHooked;
        Log.i(TAG, summary);
        try { xposed.log(Log.INFO, TAG, summary); } catch (Throwable ignored) { }
    }

    private static boolean hookInputView(
            XposedInterface xposed, ClassLoader loader, Set<Executable> hooked) {
        try {
            Class<?> cls = Class.forName(INPUT_VIEW_CLASS, false, loader);
            int ctors = 0;
            for (Constructor<?> ctor : cls.getDeclaredConstructors()) {
                if (!hooked.add(ctor)) continue;
                doHook(xposed, ctor, chain -> {
                    Object result = chain.proceed();
                    Object self = chain.getThisObject();
                    if (cls.isInstance(self) && self instanceof View v
                            && v.getTag(TAG_INPUT_VIEW_WATCHED) == null) {
                        v.setTag(TAG_INPUT_VIEW_WATCHED, Boolean.TRUE);
                        v.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                            @Override
                            public void onViewAttachedToWindow(View view) {
                                try { GlassVisualRuntime.onInputViewAttached(view); }
                                catch (Throwable ignored) { }
                            }

                            @Override
                            public void onViewDetachedFromWindow(View view) {
                                try { GlassVisualRuntime.onInputViewDetached(view); }
                                catch (Throwable ignored) { }
                            }
                        });
                    }
                    return result;
                });
                ctors++;
            }

            Method winVis = findNonAndroidMethod(cls, "onWindowVisibilityChanged", int.class);
            if (winVis != null && hooked.add(winVis)) {
                doHook(xposed, winVis, chain -> {
                    Object result = chain.proceed();
                    Object self = chain.getThisObject();
                    if (cls.isInstance(self) && self instanceof View v
                            && chain.getArg(0) instanceof Integer visibility) {
                        try {
                            GlassVisualRuntime.onInputViewWindowVisibilityChanged(v, visibility);
                        } catch (Throwable ignored) { }
                    }
                    return result;
                });
            }

            Method dispatchTouch = findNonAndroidMethod(cls, "dispatchTouchEvent", MotionEvent.class);
            if (dispatchTouch != null && hooked.add(dispatchTouch)) {
                doHook(xposed, dispatchTouch, chain -> {
                    Object self = chain.getThisObject();
                    View view = cls.isInstance(self) && self instanceof View v ? v : null;
                    MotionEvent ev = chain.getArg(0) instanceof MotionEvent me ? me : null;
                    int action = ev != null ? ev.getActionMasked() : -1;
                    boolean releaseAction = action == MotionEvent.ACTION_UP
                            || action == MotionEvent.ACTION_CANCEL;
                    if (view != null && ev != null && !releaseAction) {
                        try { GlassMotionRuntime.onInputViewTouchEvent(view, ev); }
                        catch (Throwable ignored) { }
                    }
                    try {
                        return chain.proceed();
                    } finally {
                        if (view != null && ev != null && releaseAction) {
                            try { GlassMotionRuntime.onInputViewTouchEvent(view, ev); }
                            catch (Throwable ignored) { }
                        }
                    }
                });
            }
            return ctors > 0;
        } catch (Throwable failure) {
            logWarn(xposed, "visual InputView hook skipped", failure);
            return false;
        }
    }

    private static boolean hookSoftKeyView(
            XposedInterface xposed, ClassLoader loader, Set<Executable> hooked) {
        try {
            Class<?> cls = Class.forName(SOFT_KEY_VIEW_CLASS, false, loader);
            // Do not hook drawableHotspotChanged: Android delivers hotspot coordinates directly
            // to GlassKeyDrawable.setHotspot / GlassActionKeyDrawable.setHotspot with zero hook overhead.
            Method setPressed = findNonAndroidMethod(cls, "setPressed", boolean.class);
            if (setPressed != null && hooked.add(setPressed)) {
                doHook(xposed, setPressed, chain -> {
                    Object result = chain.proceed();
                    Object self = chain.getThisObject();
                    if (cls.isInstance(self) && self instanceof View v
                            && chain.getArg(0) instanceof Boolean pressed) {
                        try { GlassMotionRuntime.onKeyPressedChanged(v, pressed); }
                        catch (Throwable ignored) { }
                    }
                    return result;
                });
                GlassMotionRuntime.registerPressHookedClass(cls);
                return true;
            }
            return false;
        } catch (Throwable failure) {
            logWarn(xposed, "visual SoftKeyView hook skipped", failure);
            return false;
        }
    }

    private static int hookPopupViews(
            XposedInterface xposed, ClassLoader loader, Set<Executable> hooked) {
        List<Class<?>> loaded = new ArrayList<>(POPUP_VIEW_CLASSES.length);
        for (String name : POPUP_VIEW_CLASSES) {
            try {
                loaded.add(Class.forName(name, false, loader));
            } catch (Throwable ignored) {
                // Missing popup variant on this Gboard version; continue with remaining variants.
            }
        }
        if (loaded.isEmpty()) return 0;

        int ready = 0;
        for (Class<?> popupCls : loaded) {
            try {
                boolean hookedAnyCtor = false;
                for (Constructor<?> ctor : popupCls.getDeclaredConstructors()) {
                    if (!hooked.add(ctor)) continue;
                    doHook(xposed, ctor, chain -> {
                        Object result = chain.proceed();
                        Object self = chain.getThisObject();
                        if (popupCls.isInstance(self) && self instanceof View v
                                && v.getTag(TAG_POPUP_WATCHED) == null) {
                            v.setTag(TAG_POPUP_WATCHED, Boolean.TRUE);
                            v.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                                @Override
                                public void onViewAttachedToWindow(View view) {
                                    try { GlassPopupRuntime.onPopupAttached(view); }
                                    catch (Throwable ignored) { }
                                }

                                @Override
                                public void onViewDetachedFromWindow(View view) {
                                    try { GlassPopupRuntime.onPopupDetached(view); }
                                    catch (Throwable ignored) { }
                                }
                            });
                        }
                        return result;
                    });
                    hookedAnyCtor = true;
                }

                Method onVis = findNonAndroidMethod(popupCls, "onVisibilityChanged", View.class, int.class);
                if (onVis != null && hooked.add(onVis)) {
                    doHook(xposed, onVis, chain -> {
                        Object result = chain.proceed();
                        Object self = chain.getThisObject();
                        if (self instanceof View v && isInstanceOfAny(v, loaded)
                                && chain.getArg(1) instanceof Integer visibility) {
                            int effVis = (visibility == View.VISIBLE && v.isShown())
                                    ? View.VISIBLE : View.GONE;
                            try { GlassPopupRuntime.onPopupVisibilityChanged(v, effVis); }
                            catch (Throwable ignored) { }
                        }
                        return result;
                    });
                }

                if (hookedAnyCtor) ready++;
            } catch (Throwable failure) {
                logWarn(xposed, "visual popup hook skipped: " + popupCls.getSimpleName(), failure);
            }
        }
        return ready;
    }

    private static boolean hookAccessPointsPanel(
            XposedInterface xposed, ClassLoader loader, Set<Executable> hooked) {
        try {
            Class<?> panelCls = Class.forName(ACCESS_POINTS_PANEL_CLASS, false, loader);
            int ctors = 0;
            for (Constructor<?> ctor : panelCls.getDeclaredConstructors()) {
                if (!hooked.add(ctor)) continue;
                doHook(xposed, ctor, chain -> {
                    Object result = chain.proceed();
                    Object self = chain.getThisObject();
                    if (panelCls.isInstance(self) && self instanceof View v
                            && v.getTag(TAG_PANEL_WATCHED) == null) {
                        v.setTag(TAG_PANEL_WATCHED, Boolean.TRUE);
                        v.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                            @Override
                            public void onViewAttachedToWindow(View view) {
                                try { GlassVisualRuntime.onAccessPointsPanelAttached(view); }
                                catch (Throwable ignored) { }
                            }

                            @Override
                            public void onViewDetachedFromWindow(View view) {
                                try { GlassVisualRuntime.onAccessPointsPanelDetached(view); }
                                catch (Throwable ignored) { }
                            }
                        });
                    }
                    return result;
                });
                ctors++;
            }

            Method onVis = findNonAndroidMethod(panelCls, "onVisibilityChanged", View.class, int.class);
            if (onVis != null && hooked.add(onVis)) {
                doHook(xposed, onVis, chain -> {
                    Object result = chain.proceed();
                    Object self = chain.getThisObject();
                    if (panelCls.isInstance(self) && self instanceof View v
                            && chain.getArg(1) instanceof Integer visibility) {
                        int effVis = (visibility == View.VISIBLE && v.isShown())
                                ? View.VISIBLE : View.GONE;
                        try { GlassVisualRuntime.onAccessPointsPanelVisibilityChanged(v, effVis); }
                        catch (Throwable ignored) { }
                    }
                    return result;
                });
            }
            return ctors > 0;
        } catch (Throwable failure) {
            logWarn(xposed, "visual AccessPointsPanelV2 hook skipped", failure);
            return false;
        }
    }

    /**
     * The minimized voice bar paints a soft shadow behind itself, meant for a solid body. On glass it
     * would fill the whole bar with grey. The bar asks one overridable method for its shadow and
     * draws none when that returns null.
     */
    private static boolean hookMinimizedBarShadow(
            XposedInterface xposed, ClassLoader loader, Set<Executable> hooked) {
        try {
            Class<?> base = Class.forName(SHADOWED_VIEW_CLASS, false, loader);
            Class<?> bar = Class.forName(MINIMIZED_BAR_CLASS, false, loader);
            int count = 0;
            for (Method declared : base.getDeclaredMethods()) {
                if (!Modifier.isProtected(declared.getModifiers()) || declared.getParameterCount() != 0
                        || declared.getReturnType().isPrimitive()) {
                    continue;
                }
                Method shadow = findNonAndroidMethod(bar, declared.getName());
                if (shadow == null || shadow.getReturnType() != declared.getReturnType()
                        || !hooked.add(shadow)) {
                    continue;
                }
                doHook(xposed, shadow, chain -> chain.getThisObject() instanceof View v
                        && XiaomiHyperMaterial.isMinimizedBar(v) && XiaomiHyperMaterial.isActive(v)
                        ? null : chain.proceed());
                count++;
            }
            return count > 0;
        } catch (Throwable failure) {
            logWarn(xposed, "visual minimized bar hook skipped", failure);
            return false;
        }
    }

    /**
     * Resolves a concrete instance method declared on {@code cls} or one of its Gboard superclasses,
     * stopping before {@code android.*}, {@code androidx.*}, or {@code java.*} so global framework
     * {@code View} methods are never hooked.
     */
    private static Method findNonAndroidMethod(Class<?> cls, String name, Class<?>... params) {
        for (Class<?> c = cls; c != null && c != Object.class; c = c.getSuperclass()) {
            String className = c.getName();
            if (className.startsWith("android.")
                    || className.startsWith("androidx.")
                    || className.startsWith("java.")) {
                return null;
            }
            try {
                Method m = c.getDeclaredMethod(name, params);
                int mods = m.getModifiers();
                if (!Modifier.isAbstract(mods) && !Modifier.isStatic(mods)
                        && !m.isSynthetic() && !m.isBridge()) {
                    return m;
                }
            } catch (NoSuchMethodException ignored) {
                // Keep walking Gboard's own class hierarchy.
            }
        }
        return null;
    }

    private static boolean isInstanceOfAny(Object obj, List<Class<?>> types) {
        if (obj == null) return false;
        for (int i = 0, n = types.size(); i < n; i++) {
            if (types.get(i).isInstance(obj)) return true;
        }
        return false;
    }

    private static void doHook(
            XposedInterface xposed, Executable target, XposedInterface.Hooker hooker) {
        target.setAccessible(true);
        xposed.hook(target)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(hooker);
    }

    private static void logWarn(XposedInterface xposed, String message, Throwable failure) {
        Log.w(TAG, message, failure);
        try { xposed.log(Log.WARN, TAG, message + ": " + failure); } catch (Throwable ignored) { }
    }
}
