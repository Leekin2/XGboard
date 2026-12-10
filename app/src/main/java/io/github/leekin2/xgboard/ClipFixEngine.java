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
        part.attachFramework(host, () -> { });
        return new ClipFixEngine(part);
    }

    void onModuleLoaded(XposedModuleInterface.ModuleLoadedParam param) { part.onModuleLoaded(param); }

    void onSystemServerStarting(XposedModuleInterface.SystemServerStartingParam param) { part.onSystemServerStarting(param); }

    void onPackageLoaded(XposedModuleInterface.PackageLoadedParam param) { part.onPackageLoaded(param); }

    void onPackageReady(XposedModuleInterface.PackageReadyParam param) { part.onPackageReady(param); }

}
