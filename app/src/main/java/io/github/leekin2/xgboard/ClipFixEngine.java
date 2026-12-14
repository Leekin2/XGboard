package io.github.leekin2.xgboard;

import io.github.libxposed.api.XposedModule;
import io.github.libxposed.api.XposedModuleInterface;

/**
 * Runs HyperClipFix's hook engine (com.clipboardfix.XposedInit, jiangshangwan/ClipboardFix,
 * GPL-3.0; for private use, the author asks not to publish re-mods) (packed in as an extra dex) as a
 * child module of XGboard. It reads its switches from XGboard's remote preferences group
 * "clipboardfix_settings", which XGboard's settings screen writes.
 */
final class ClipFixEngine {
    static final String GROUP = "clipboardfix_settings";
    private static final String ENTRY = "com.clipboardfix.XposedInit";
    private final XposedModule part;

    private ClipFixEngine(XposedModule part) { this.part = part; }

    static ClipFixEngine load(XposedModule host) throws Exception {
        // The engine dex is packed into XGboard's APK as an extra classesN.dex (see build.sh), so
        // LSPosed loads and renames it together with XGboard's own code.
        ClassLoader loader = ClipFixEngine.class.getClassLoader();
        XposedModule part = (XposedModule) loader.loadClass(ENTRY).getDeclaredConstructor().newInstance();
        part.attachFramework(new EngineView(host), () -> { });
        return new ClipFixEngine(part);
    }

    /**
     * The framework as the engine sees it: the same, except its own settings group, which goes
     * through KashiBridge.engineView so the parts the Kashi bar already does stay off.
     */
    private static final class EngineView implements io.github.libxposed.api.XposedInterface {
        private final XposedModule host;

        EngineView(XposedModule host) { this.host = host; }

        @Override public android.content.SharedPreferences getRemotePreferences(String group) {
            android.content.SharedPreferences real = host.getRemotePreferences(group);
            if (!GROUP.equals(group)) return real;
            android.content.SharedPreferences own = null;
            try { own = host.getRemotePreferences(Prefs.GROUP); } catch (Throwable ignored) { }
            return KashiBridge.engineView(real, own);
        }
        @Override public int getApiVersion() { return host.getApiVersion(); }
        @Override public String getFrameworkName() { return host.getFrameworkName(); }
        @Override public String getFrameworkVersion() { return host.getFrameworkVersion(); }
        @Override public long getFrameworkVersionCode() { return host.getFrameworkVersionCode(); }
        @Override public long getFrameworkProperties() { return host.getFrameworkProperties(); }
        @Override public HookBuilder hook(java.lang.reflect.Executable origin) { return host.hook(origin); }
        @Override public HookBuilder hookClassInitializer(Class<?> origin) { return host.hookClassInitializer(origin); }
        @Override public boolean deoptimize(java.lang.reflect.Executable executable) { return host.deoptimize(executable); }
        @Override public Invoker<?, java.lang.reflect.Method> getInvoker(java.lang.reflect.Method method) { return host.getInvoker(method); }
        @Override public <T> CtorInvoker<T> getInvoker(java.lang.reflect.Constructor<T> constructor) { return host.getInvoker(constructor); }
        @Override public void log(int priority, String tag, String msg) { host.log(priority, tag, msg); }
        @Override public void log(int priority, String tag, String msg, Throwable tr) { host.log(priority, tag, msg, tr); }
        @Override public android.content.pm.ApplicationInfo getModuleApplicationInfo() { return host.getModuleApplicationInfo(); }
        @Override public String[] listRemoteFiles() { return host.listRemoteFiles(); }
        @Override public android.os.ParcelFileDescriptor openRemoteFile(String name) throws java.io.FileNotFoundException { return host.openRemoteFile(name); }
    }

    void onModuleLoaded(XposedModuleInterface.ModuleLoadedParam param) { part.onModuleLoaded(param); }

    void onSystemServerStarting(XposedModuleInterface.SystemServerStartingParam param) { part.onSystemServerStarting(param); }

    void onPackageLoaded(XposedModuleInterface.PackageLoadedParam param) { part.onPackageLoaded(param); }

    void onPackageReady(XposedModuleInterface.PackageReadyParam param) { part.onPackageReady(param); }

}
