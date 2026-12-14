package io.github.leekin2.xgboard;

import android.content.SharedPreferences;
import android.inputmethodservice.InputMethodService;
import android.util.Log;
import android.view.Window;
import dev.jason.gboardpatches.extension.flagsettings.GboardFlagRuntimeContext;
import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;
import io.github.libxposed.api.XposedModuleInterface;
import java.lang.reflect.Executable;
import java.lang.reflect.Method;

/**
 * LSPosed entry. Two parts:
 * - HyperClipFix's engine (clipboard access, full-screen keyboard bar, sink layout, unlimited
 *   clipboard, panel colour/material, pin, groups) running as a child module, and
 * - Gboard glass: the MiGlass Frosted Glass runtime, hooked only on public InputMethodService
 *   lifecycle methods, plus the slim HyperOS bottom bar.
 * Any failure leaves the app stock.
 */
public final class XGboardModule extends XposedModule {
    static final String TAG = "XGboard";
    static final String GBOARD = "com.google.android.inputmethod.latin";
    static final String GBOARD_SERVICE = "com.android.inputmethod.latin.LatinIME";
    private ClipFixEngine engine;
    private SharedPreferences prefs;

    @Override
    public void onModuleLoaded(XposedModuleInterface.ModuleLoadedParam param) {
        try {
            prefs = getRemotePreferences(Prefs.GROUP);
            GlassPrefs.remote = prefs;
        } catch (Throwable failure) {
            error("settings unavailable; defaults used", failure);
        }
        try {
            engine = ClipFixEngine.load(this);
            engine.onModuleLoaded(param);
            EngineLocale.install(this, ClipFixEngine.class.getClassLoader());
        } catch (Throwable failure) {
            engine = null;
            error("clipboard engine unavailable", failure);
        }
    }

    @Override
    public void onSystemServerStarting(XposedModuleInterface.SystemServerStartingParam param) {
        ClipFixEngine e = engine;
        if (e != null) try { e.onSystemServerStarting(param); } catch (Throwable f) { error("engine system_server", f); }
    }

    @Override
    public void onPackageLoaded(XposedModuleInterface.PackageLoadedParam param) {
        ClipFixEngine e = engine;
        if (e != null && shouldRunClipFix(param.getPackageName())) {
            try { e.onPackageLoaded(param); } catch (Throwable f) { error("engine " + param.getPackageName(), f); }
        }
    }

    @Override
    public void onPackageReady(XposedModuleInterface.PackageReadyParam param) {
        ClipFixEngine e = engine;
        if (e != null && shouldRunClipFix(param.getPackageName())) {
            try { e.onPackageReady(param); } catch (Throwable f) { error("engine ready " + param.getPackageName(), f); }
        }
        if (param.isFirstPackage() && KashiBridge.enabled(prefs)) {
            try {
                if ("com.miui.phrase".equals(param.getPackageName())) KashiBridge.installPhrase(this, param.getClassLoader());
                else if ("com.android.settings".equals(param.getPackageName())) KashiBridge.installSettings(this, param.getClassLoader());
            } catch (Throwable failure) {
                error("kashi bar " + param.getPackageName(), failure);
            }
        }
        if (!GBOARD.equals(param.getPackageName()) || !param.isFirstPackage()) return;
        // Skip Gboard side processes (e.g. :train): keyboard UI, flags and dictation live in the main process.
        if (!GBOARD.equals(android.app.Application.getProcessName())) return;
        ClassLoader loader = param.getClassLoader();
        try {
            installGlass(loader);
            info("glass hooks ready");
        } catch (Throwable failure) {
            error("glass unavailable", failure);
        }
        try {
            new GboardExtras(this, prefs).install(loader, param.getApplicationInfo());
        } catch (Throwable failure) {
            error("extras unavailable", failure);
        }
        if (KashiBridge.enabled(prefs)) {
            try {
                KashiBridge.installKeyboard(this, flag(Prefs.COMPACT_BAR, true));
            } catch (Throwable failure) {
                error("kashi bar unavailable", failure);
            }
        }
        if (flag(Prefs.COMPACT_BAR, true)) {
            try {
                new CompactBar.Hooks(this).install(loader);
            } catch (Throwable failure) {
                error("compact bar unavailable", failure);
            }
        }
    }

    /**
     * Avoid running the clipboard engine inside com.miui.phrase when the bar already covers
     * unlimited history/pins/colors and clipboard groups are off (prevents redundant DexKit scans).
     */
    private boolean shouldRunClipFix(String pkg) {
        if (!"com.miui.phrase".equals(pkg)) return true;
        if (!KashiBridge.enabled(prefs) && !KashiBridge.externalBarPresent()) return true;
        try {
            SharedPreferences clip = getRemotePreferences(ClipFixEngine.GROUP);
            return clip != null && clip.getBoolean("clipboard_group_filter", false);
        } catch (Throwable t) {
            return false;
        }
    }

    private boolean flag(String key, boolean def) {
        SharedPreferences p = prefs;
        try { return p == null ? def : p.getBoolean(key, def); } catch (Throwable t) { return def; }
    }

    private void installGlass(ClassLoader loader) throws Exception {
        GlassRuntime glass = GlassRuntime.load(getModuleApplicationInfo().sourceDir);
        Class<?> service = Class.forName(GBOARD_SERVICE, false, loader);
        Method configure = service.getMethod("onConfigureWindow", Window.class, boolean.class, boolean.class);
        Method shown = service.getMethod("onWindowShown");
        Method hidden = service.getMethod("onWindowHidden");
        boolean theme = flag(Prefs.GLASS_THEME, true);
        hook(configure, chain -> {
            Object result = chain.proceed();
            if (chain.getThisObject() instanceof InputMethodService ime) {
                prepare(ime, theme);
                glass.afterConfigureWindow((Window) chain.getArg(0), (Boolean) chain.getArg(1), (Boolean) chain.getArg(2));
            }
            return result;
        });
        hook(shown, chain -> {
            if (chain.getThisObject() instanceof InputMethodService ime) {
                prepare(ime, theme);
                glass.onWindowShown(ime);
            }
            return chain.proceed();
        });
        hook(hidden, chain -> {
            Object result = chain.proceed();
            glass.onWindowHidden(chain.getThisObject());
            return result;
        });
    }

    private static void prepare(InputMethodService ime, boolean theme) {
        GboardFlagRuntimeContext.attach(ime);
        if (theme) GlassSetup.ensure(ime);
    }

    void hook(Executable method, XposedInterface.Hooker hooker) {
        method.setAccessible(true);
        hook(method).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(hooker);
    }

    void info(String message) {
        Log.i(TAG, message);
        try { log(Log.INFO, TAG, message); } catch (Throwable ignored) { }
    }

    void error(String message, Throwable failure) {
        Log.e(TAG, message, failure);
        try { log(Log.ERROR, TAG, message + ": " + failure); } catch (Throwable ignored) { }
    }
}
