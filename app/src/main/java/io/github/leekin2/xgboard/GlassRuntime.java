package io.github.leekin2.xgboard;

import android.app.Dialog;
import android.inputmethodservice.InputMethodService;
import android.view.Window;
import dalvik.system.InMemoryDexClassLoader;
import io.github.libxposed.api.XposedInterface;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Lazy-loading bridge to the fallback Frosted Glass runtime ({@code assets/glass.dex}).
 *
 * <p>Avoids loading {@code glass.dex} into memory while {@code XiaomiHyperMaterial} handles all
 * keyboard glass natively, and provides synchronous {@link #disable(Window)} and
 * {@link #isActiveFor(Window)} coordination so the two engines can never run simultaneously or
 * leave stale 500ms hide-restore timers running.
 */
final class GlassRuntime {
    private static final String LIFECYCLE =
            "dev.jason.gboardpatches.extension.frostedglass.GboardFrostedGlassLifecycleRuntime";
    private static final String RUNTIME =
            "dev.jason.gboardpatches.extension.frostedglass.GboardFrostedGlassRuntime";

    private final String moduleApk;
    private final Set<Window> activeWindows =
            Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));

    private volatile boolean loadAttempted;
    private volatile boolean loadFailed;
    private volatile Method afterConfigure;
    private volatile Method shown;
    private volatile Method hidden;
    private volatile Method disableMethod;
    private volatile Field statesField;

    private GlassRuntime(String moduleApk) {
        this.moduleApk = moduleApk;
    }

    /** Returns a lightweight lazy handle; {@code glass.dex} is only loaded on first fallback use. */
    static GlassRuntime load(String moduleApk) {
        return new GlassRuntime(moduleApk);
    }

    /** Overload accepting {@link XposedInterface} directly. */
    static GlassRuntime load(XposedInterface xposed) {
        String apk = null;
        if (xposed != null) {
            try {
                apk = xposed.getModuleApplicationInfo().sourceDir;
            } catch (Throwable ignored) { }
        }
        return new GlassRuntime(apk);
    }

    private boolean ensureLoaded() {
        if (loadAttempted) return !loadFailed;
        synchronized (this) {
            if (loadAttempted) return !loadFailed;
            if (moduleApk == null || moduleApk.isEmpty()) {
                loadFailed = true;
                loadAttempted = true;
                return false;
            }
            try {
                byte[] dex;
                try (ZipFile apk = new ZipFile(moduleApk)) {
                    ZipEntry entry = apk.getEntry("assets/glass.dex");
                    if (entry == null) throw new IllegalStateException("glass.dex missing from module");
                    try (InputStream in = apk.getInputStream(entry)) {
                        ByteArrayOutputStream out = new ByteArrayOutputStream((int) Math.max(entry.getSize(), 1 << 16));
                        byte[] buffer = new byte[1 << 16];
                        for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
                        dex = out.toByteArray();
                    }
                }
                ClassLoader loader = new InMemoryDexClassLoader(
                        ByteBuffer.wrap(dex), GlassRuntime.class.getClassLoader());
                Class<?> lifecycle = Class.forName(LIFECYCLE, true, loader);
                afterConfigure = lifecycle.getMethod("afterConfigureWindow", Window.class, boolean.class, boolean.class);
                shown = lifecycle.getMethod("onInputViewStarted", Object.class);
                hidden = lifecycle.getMethod("onInputWindowHidden", Object.class);
                try {
                    Class<?> runtime = Class.forName(RUNTIME, true, loader);
                    Method dis = runtime.getDeclaredMethod("disable", Window.class);
                    dis.setAccessible(true);
                    disableMethod = dis;
                    Field sf = runtime.getDeclaredField("STATES");
                    sf.setAccessible(true);
                    statesField = sf;
                } catch (Throwable ignored) { }
                return true;
            } catch (Throwable failure) {
                loadFailed = true;
                android.util.Log.w(XGboardModule.TAG, "glass.dex lazy load failed", failure);
                return false;
            } finally {
                loadAttempted = true;
            }
        }
    }

    void afterConfigureWindow(Window window, boolean fullscreen, boolean candidatesOnly) {
        if (window == null) return;
        if (fullscreen || candidatesOnly || !GlassPrefs.get().getBoolean(Prefs.GLASS, true)) {
            if (isActiveFor(window)) disable(window);
            return;
        }
        if (!ensureLoaded()) return;
        activeWindows.add(window);
        invoke(afterConfigure, window, fullscreen, candidatesOnly);
    }

    void onWindowShown(Object service) {
        Window win = windowOf(service);
        if (!GlassPrefs.get().getBoolean(Prefs.GLASS, true)) {
            if (win != null && isActiveFor(win)) disable(win);
            return;
        }
        if (!ensureLoaded()) return;
        if (win != null) activeWindows.add(win);
        invoke(shown, service);
    }

    void onWindowHidden(Object service) {
        Window win = windowOf(service);
        if (win != null) activeWindows.remove(win);
        if (!loadAttempted || loadFailed) return;
        invoke(hidden, service);
    }

    /**
     * Synchronously tears down {@code glass.dex} for {@code window} (cancelling any pending 500ms
     * hide-restore timer, detaching PreDraw/Layout observers, and restoring stock surfaces).
     */
    public void disable(Window window) {
        if (window == null) return;
        activeWindows.remove(window);
        if (!loadAttempted || loadFailed) return;
        Method dis = disableMethod;
        if (dis != null) {
            invoke(dis, window);
        }
    }

    /** True if {@code glass.dex} currently holds active state or pending timers for {@code window}. */
    public boolean isActiveFor(Window window) {
        if (window == null || !loadAttempted || loadFailed) return false;
        Field sf = statesField;
        if (sf != null) {
            try {
                Object mapObj = sf.get(null);
                if (mapObj instanceof Map<?, ?> states) {
                    synchronized (states) {
                        boolean active = states.containsKey(window);
                        if (!active) activeWindows.remove(window);
                        return active;
                    }
                }
            } catch (Throwable ignored) { }
        }
        return activeWindows.contains(window);
    }

    private static Window windowOf(Object serviceOrWindow) {
        if (serviceOrWindow instanceof Window w) return w;
        if (serviceOrWindow instanceof InputMethodService ime) {
            try {
                Dialog dlg = ime.getWindow();
                return dlg != null ? dlg.getWindow() : null;
            } catch (Throwable ignored) { }
        }
        return null;
    }

    private static void invoke(Method method, Object... args) {
        if (method == null) return;
        try {
            method.invoke(null, args);
        } catch (Throwable failure) {
            android.util.Log.w(XGboardModule.TAG, "glass runtime call failed: " + method.getName(), failure);
        }
    }
}
