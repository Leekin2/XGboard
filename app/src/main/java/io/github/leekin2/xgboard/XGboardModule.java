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
        if (e != null) try { e.onPackageLoaded(param); } catch (Throwable f) { error("engine " + param.getPackageName(), f); }
    }

    @Override
    public void onPackageReady(XposedModuleInterface.PackageReadyParam param) {
        ClipFixEngine e = engine;
        if (e != null) try { e.onPackageReady(param); } catch (Throwable f) { error("engine ready " + param.getPackageName(), f); }
        if (!GBOARD.equals(param.getPackageName()) || !param.isFirstPackage()) return;
        ClassLoader loader = param.getClassLoader();
        // The keyboard window lives in the main process; side processes only need the extras.
        boolean main = GBOARD.equals(android.app.Application.getProcessName());
        if (main) try {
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
        if (main && flag(Prefs.COMPACT_BAR, true)) {
            try {
                new CompactBar.Hooks(this).install(loader);
            } catch (Throwable failure) {
                error("compact bar unavailable", failure);
            }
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
