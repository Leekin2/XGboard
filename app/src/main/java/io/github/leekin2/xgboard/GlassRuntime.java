package io.github.leekin2.xgboard;

import android.view.Window;
import dalvik.system.InMemoryDexClassLoader;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Loads the unmodified Frosted Glass / MiGlass runtime (dev.jason.gboardpatches...frostedglass,
 * GPL-3.0, from Gboard-patches + Gboard-HyperMiGlass) from assets/glass.dex. Its few outside
 * calls (settings, context, hidden-API bypass) resolve to XGboard's shims through the parent
 * class loader.
 */
final class GlassRuntime {
    private static final String LIFECYCLE = "dev.jason.gboardpatches.extension.frostedglass.GboardFrostedGlassLifecycleRuntime";
    private final Method afterConfigure;
    private final Method shown;
    private final Method hidden;

    private GlassRuntime(Class<?> lifecycle) throws NoSuchMethodException {
        afterConfigure = lifecycle.getMethod("afterConfigureWindow", Window.class, boolean.class, boolean.class);
        shown = lifecycle.getMethod("onInputViewStarted", Object.class);
        hidden = lifecycle.getMethod("onInputWindowHidden", Object.class);
    }

    static GlassRuntime load(String moduleApk) throws Exception {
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
        ClassLoader loader = new InMemoryDexClassLoader(ByteBuffer.wrap(dex), GlassRuntime.class.getClassLoader());
        return new GlassRuntime(Class.forName(LIFECYCLE, true, loader));
    }

    void afterConfigureWindow(Window window, boolean fullscreen, boolean candidatesOnly) {
        invoke(afterConfigure, window, fullscreen, candidatesOnly);
    }

    void onWindowShown(Object service) { invoke(shown, service); }

    void onWindowHidden(Object service) { invoke(hidden, service); }

    private static void invoke(Method method, Object... args) {
        try { method.invoke(null, args); } catch (Throwable failure) {
            android.util.Log.w(XGboardModule.TAG, "glass runtime call failed: " + method.getName(), failure);
        }
    }
}
