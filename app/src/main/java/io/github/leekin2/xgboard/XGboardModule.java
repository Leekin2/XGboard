package io.github.leekin2.xgboard;

import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.inputmethodservice.InputMethodService;
import android.util.Log;
import android.view.View;
import android.view.Window;
import android.view.inputmethod.EditorInfo;
import dev.jason.gboardpatches.extension.flagsettings.GboardFlagRuntimeContext;
import io.github.leekin2.xgboard.visual.GlassVisualHooks;
import io.github.leekin2.xgboard.visual.GlassVisualRuntime;
import io.github.leekin2.xgboard.xiaomi.XiaomiClipboardEngine;
import io.github.leekin2.xgboard.xiaomi.XiaomiHyperMaterial;
import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;
import io.github.libxposed.api.XposedModuleInterface;
import java.lang.reflect.Executable;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * LSPosed entry. Coordinates:
 * - Pure-Java HyperOS bar & clipboard engine (io.github.leekin2.xgboard.xiaomi),
 * - Single-owner keyboard glass (XiaomiHyperMaterial with lazy glass.dex fallback),
 * - Gboard extras (hidden flags, voice/dictation, gestures), and
 * - Optional secondary clipboard group engine only when explicitly needed.
 * Any failure leaves the target app stock.
 */
public final class XGboardModule extends XposedModule {
    static final String TAG = "XGboard";
    static final String GBOARD = "com.google.android.inputmethod.latin";
    static final String GBOARD_SERVICE = "com.android.inputmethod.latin.LatinIME";
    private static final String PHRASE = "com.miui.phrase";
    private static final String MILINK = "com.milink.service";
    private static final String SETTINGS = "com.android.settings";
    private static final String ANDROID_PKG = "android";

    private volatile boolean systemServer;
    private volatile String processName;
    private volatile XposedModuleInterface.ModuleLoadedParam loadedParam;
    private volatile ClipFixEngine engine;
    private volatile boolean clipFixLoadFailed;
    private volatile SharedPreferences prefs;
    private volatile boolean prefsErrorLogged;
    private volatile GboardExtras extras;
    private final Map<Window, Boolean> excludedWindows =
            Collections.synchronizedMap(new WeakHashMap<>());

    @Override
    public void onModuleLoaded(XposedModuleInterface.ModuleLoadedParam param) {
        loadedParam = param;
        systemServer = param.isSystemServer();
        processName = param.getProcessName();
        if (systemServer || isGboardSideProcess()) {
            // Remote preferences and ClipFixEngine are never used in system_server or Gboard side processes.
            return;
        }
        ensurePrefs();
    }

    @Override
    public void onSystemServerStarting(XposedModuleInterface.SystemServerStartingParam param) {
        DeviceCapabilities caps = DeviceCapabilities.of(null);
        if (!caps.supportsXiaomiClipboardPanel && !caps.supportsCrossDeviceClipboard) {
            info("bar engine system_server skipped (" + caps.summary() + ")");
            return;
        }
        try {
            XiaomiClipboardEngine.installSystemServer(this, param.getClassLoader());
        } catch (Throwable f) {
            error("bar engine system_server", f);
        }
    }

    @Override
    public void onPackageLoaded(XposedModuleInterface.PackageLoadedParam param) {
        if (systemServer || isGboardSideProcess() || !param.isFirstPackage()) return;
        String pkg = param.getPackageName();
        if (!shouldRunClipFix(pkg)) return;
        ClipFixEngine e = ensureClipFixEngine();
        if (e != null) {
            try {
                e.onPackageLoaded(param);
            } catch (Throwable f) {
                error("engine " + pkg, f);
            }
            if (GBOARD.equals(pkg) && isGboardMainProcess()) {
                try {
                    EngineLocale.install(this, ClipFixEngine.class.getClassLoader());
                } catch (Throwable f) {
                    error("locale hooks unavailable", f);
                }
            }
        }
    }

    @Override
    public void onPackageReady(XposedModuleInterface.PackageReadyParam param) {
        if (systemServer || isGboardSideProcess() || !param.isFirstPackage()) return;
        SharedPreferences currentPrefs = ensurePrefs();
        String pkg = param.getPackageName();
        Context appCtx = currentApplicationContext();
        DeviceCapabilities caps = DeviceCapabilities.of(appCtx);
        ClipFixEngine e = engine;
        if (e != null && shouldRunClipFix(pkg)) {
            try {
                e.onPackageReady(param);
            } catch (Throwable f) {
                error("engine ready " + pkg, f);
            }
        }
        boolean barOn = KashiBridge.enabled(currentPrefs);
        try {
            if (PHRASE.equals(pkg)) {
                if (caps.supportsXiaomiClipboardPanel && barOn) {
                    KashiBridge.installPhrase(this, param.getClassLoader());
                }
            } else if (SETTINGS.equals(pkg)) {
                if (caps.supportsXiaomiBottomBar && barOn) {
                    KashiBridge.installSettings(this, param.getClassLoader());
                }
            } else if (MILINK.equals(pkg)) {
                if (caps.supportsCrossDeviceClipboard && (!caps.supportsXiaomiBottomBar || barOn)) {
                    XiaomiClipboardEngine.installMilink(this, param.getClassLoader());
                }
            }
        } catch (Throwable failure) {
            error("bar engine " + pkg, failure);
        }
        if (!GBOARD.equals(pkg)) return;
        // Skip Gboard side processes (e.g. :train): keyboard UI, flags and dictation live in the main process.
        if (!isGboardMainProcess()) return;
        ClassLoader loader = param.getClassLoader();
        try {
            installGlass(loader);
            info("glass hooks ready");
        } catch (Throwable failure) {
            error("glass unavailable", failure);
        }
        if (caps.supportsXiaomiBottomBar) {
            if (barOn) {
                try {
                    KashiBridge.installKeyboard(
                            this,
                            Prefs.isSlimBar(ensurePrefs(), caps),
                            flag(Prefs.GLASS, caps),
                            flag(Prefs.GLASS_THEME, caps),
                            flag(Prefs.BAR_GLASS, caps));
                } catch (Throwable failure) {
                    error("bar engine unavailable", failure);
                }
            }
            // Install CompactBar hooks only when the device supports the HyperOS bottom bar so
            // unsupported tablets incur zero bottom-bar / popup / orientation hooks.
            try {
                new CompactBar.Hooks(this, flag(Prefs.COMPACT_BAR, caps)).install(loader);
            } catch (Throwable failure) {
                error("compact bar unavailable", failure);
            }
        } else {
            info("bar & compact bar skipped (" + caps.summary() + ")");
        }
        // Install native visual/motion/popup hooks before GboardExtras (zero DexKit, fast reflection).
        try {
            GlassVisualHooks.install(this, loader);
        } catch (Throwable failure) {
            error("visual hooks unavailable", failure);
        }
        // Install GboardExtras last so cold DexKit scans never delay bar, glass, or visual hooks.
        try {
            GboardExtras ex = new GboardExtras(this, currentPrefs);
            extras = ex;
            ex.install(loader, param.getApplicationInfo());
        } catch (Throwable failure) {
            error("extras unavailable", failure);
        }
    }

    private SharedPreferences ensurePrefs() {
        if (systemServer) return null;
        SharedPreferences p = prefs;
        if (p != null) {
            if (!GlassPrefs.isAttached()) GlassPrefs.attach(p);
            return p;
        }
        try {
            p = getRemotePreferences(Prefs.GROUP);
            if (p != null) {
                prefs = p;
                GlassPrefs.attach(p);
            }
        } catch (Throwable failure) {
            if (!prefsErrorLogged) {
                prefsErrorLogged = true;
                error("settings unavailable; defaults used", failure);
            }
        }
        return p;
    }

    private ClipFixEngine ensureClipFixEngine() {
        ClipFixEngine e = engine;
        if (e != null || clipFixLoadFailed) return e;
        synchronized (this) {
            e = engine;
            if (e != null || clipFixLoadFailed) return e;
            try {
                e = ClipFixEngine.load(this);
                XposedModuleInterface.ModuleLoadedParam lp = loadedParam;
                if (lp != null) e.onModuleLoaded(lp);
                engine = e;
            } catch (Throwable failure) {
                clipFixLoadFailed = true;
                error("clipboard engine unavailable", failure);
            }
            return engine;
        }
    }

    private boolean isGboardMainProcess() {
        String proc = processName;
        if (proc == null || proc.isEmpty()) {
            try { proc = android.app.Application.getProcessName(); } catch (Throwable ignored) { }
        }
        return GBOARD.equals(proc);
    }

    private boolean isGboardSideProcess() {
        String proc = processName;
        if (proc == null || proc.isEmpty()) {
            try { proc = android.app.Application.getProcessName(); } catch (Throwable ignored) { }
        }
        return proc != null && proc.startsWith(GBOARD + ":");
    }

    private boolean isClipboardGroupFilterEnabled() {
        try {
            SharedPreferences clip = getRemotePreferences(ClipFixEngine.GROUP);
            return clip != null && clip.getBoolean("clipboard_group_filter", false);
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * Strict process/package gate for the secondary clipboard engine:
     * - Never runs on devices without HyperOS bottom-bar support (prevents reverse-triggering
     *   clipfix.dex when KASHI_BAR is automatically disabled on unsupported tablets).
     * - Never runs in system_server (android), com.android.settings, or Gboard side processes.
     * - While the built-in bar engine is enabled, never runs in com.miui.phrase or com.milink.service,
     *   and runs in the Gboard main process only when clipboard_group_filter is enabled.
     */
    private boolean shouldRunClipFix(String pkg) {
        if (systemServer || isGboardSideProcess() || pkg == null || ANDROID_PKG.equals(pkg) || SETTINGS.equals(pkg)) {
            return false;
        }
        DeviceCapabilities caps = DeviceCapabilities.of(currentApplicationContext());
        if (!caps.supportsXiaomiBottomBar) {
            return false;
        }
        boolean barOn = KashiBridge.enabled(ensurePrefs());
        if (!caps.fullProbed && caps.isTablet && !barOn) {
            return false;
        }
        if (PHRASE.equals(pkg) || MILINK.equals(pkg)) {
            return !barOn;
        }
        if (GBOARD.equals(pkg)) {
            if (!isGboardMainProcess()) return false;
            return !barOn || isClipboardGroupFilterEnabled();
        }
        return false;
    }

    private boolean flag(String key, DeviceCapabilities caps) {
        return Prefs.isEffectiveEnabled(ensurePrefs(), key, caps);
    }

    private static Context currentApplicationContext() {
        try {
            Class<?> at = Class.forName("android.app.ActivityThread");
            Object app = at.getMethod("currentApplication").invoke(null);
            if (app instanceof Context ctx) return ctx;
            Object thread = at.getMethod("currentActivityThread").invoke(null);
            if (thread != null) {
                Object sysCtx = at.getMethod("getSystemContext").invoke(thread);
                if (sysCtx instanceof Context ctx) return ctx;
            }
        } catch (Throwable ignored) { }
        return null;
    }

    private void setWindowExcluded(Window win, boolean excluded) {
        if (win == null) return;
        if (excluded) {
            excludedWindows.put(win, Boolean.TRUE);
        } else {
            excludedWindows.remove(win);
        }
    }

    private boolean isWindowExcluded(Window win) {
        return win != null && Boolean.TRUE.equals(excludedWindows.get(win));
    }

    private static boolean isFullscreenSafe(InputMethodService ime) {
        if (ime == null) return false;
        try {
            return ime.isFullscreenMode();
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean isInputViewShownSafe(InputMethodService ime) {
        if (ime == null) return false;
        try {
            return ime.isInputViewShown();
        } catch (Throwable ignored) {
            return true;
        }
    }

    private static Window windowOf(InputMethodService ime) {
        if (ime == null) return null;
        try {
            Dialog dlg = ime.getWindow();
            return dlg != null ? dlg.getWindow() : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private void installGlass(ClassLoader loader) throws Exception {
        GlassRuntime glass = GlassRuntime.load(this);
        Class<?> service = Class.forName(GBOARD_SERVICE, false, loader);
        Method configure = service.getMethod("onConfigureWindow", Window.class, boolean.class, boolean.class);
        Method shown = service.getMethod("onWindowShown");
        Method hidden = service.getMethod("onWindowHidden");

        try {
            Method onCreate = service.getMethod("onCreate");
            hook(onCreate, chain -> {
                Object result = chain.proceed();
                Object self = chain.getThisObject();
                if (service.isInstance(self) && self instanceof InputMethodService ime) {
                    try { DeviceCapabilities.of(ime); } catch (Throwable ignored) { }
                    try {
                        GboardExtras ex = extras;
                        if (ex != null) ex.attachIme(ime);
                    } catch (Throwable ignored) { }
                }
                return result;
            });
        } catch (Throwable ignored) { }

        try {
            // Gboard rebuilds its keyboard for a new theme at the end of onStartInput. Selected any
            // later, the theme would only show up the next time the keyboard is opened.
            Method onStartInput = service.getMethod("onStartInput", EditorInfo.class, boolean.class);
            hook(onStartInput, chain -> {
                Object self = chain.getThisObject();
                if (service.isInstance(self) && self instanceof InputMethodService ime) {
                    try { prepare(ime); } catch (Throwable ignored) { }
                    try {
                        GboardExtras ex = extras;
                        if (ex != null) ex.onStartInput(Boolean.TRUE.equals(chain.getArg(1)));
                    } catch (Throwable ignored) { }
                }
                return chain.proceed();
            });
        } catch (Throwable ignored) { }

        try {
            Method onConfigChanged = service.getMethod("onConfigurationChanged", Configuration.class);
            hook(onConfigChanged, chain -> {
                Object self = chain.getThisObject();
                // First of all, because Gboard rebuilds its keyboard in here with the selected theme.
                if (service.isInstance(self) && self instanceof InputMethodService ime) {
                    try { prepare(ime); } catch (Throwable ignored) { }
                }
                Object result = chain.proceed();
                if (service.isInstance(self) && self instanceof InputMethodService ime) {
                    try {
                        GboardExtras ex = extras;
                        if (ex != null) ex.refreshPadding();
                    } catch (Throwable ignored) { }
                    try {
                        Window win = windowOf(ime);
                        View decor = win != null ? win.getDecorView() : null;
                        if (decor != null) {
                            decor.post(() -> {
                                try {
                                    GboardExtras ex = extras;
                                    if (ex != null) ex.refreshPadding();
                                } catch (Throwable ignored) { }
                                try { XiaomiHyperMaterial.requestUpdate(decor); } catch (Throwable ignored) { }
                                try { GlassVisualRuntime.refreshAllSessions(); } catch (Throwable ignored) { }
                            });
                        } else {
                            GlassVisualRuntime.refreshAllSessions();
                        }
                    } catch (Throwable ignored) { }
                }
                return result;
            });
        } catch (Throwable ignored) { }

        hook(configure, chain -> {
            Object result = chain.proceed();
            Object self = chain.getThisObject();
            if (service.isInstance(self) && self instanceof InputMethodService ime) {
                try { prepare(ime); } catch (Throwable ignored) { }
                try {
                    GboardExtras ex = extras;
                    if (ex != null) ex.attachIme(ime);
                } catch (Throwable ignored) { }
                Window win = (Window) chain.getArg(0);
                boolean isFullscreen = Boolean.TRUE.equals(chain.getArg(1));
                boolean isCandidatesOnly = Boolean.TRUE.equals(chain.getArg(2));
                boolean excluded = isFullscreen || isCandidatesOnly;
                setWindowExcluded(win, excluded);
                try { GlassVisualRuntime.setWindowExcluded(win, excluded); } catch (Throwable ignored) { }
                if (excluded) {
                    try { XiaomiHyperMaterial.onConfigureWindow(ime, win, true, null); } catch (Throwable ignored) { }
                    try {
                        if (win != null && glass.isActiveFor(win)) {
                            glass.disable(win);
                        }
                    } catch (Throwable ignored) { }
                    if (win == null) {
                        try { GlassVisualRuntime.onWindowHidden(); } catch (Throwable ignored) { }
                    }
                    return result;
                }
                boolean glassOn = flag(Prefs.GLASS, DeviceCapabilities.of(ime));
                if (!glassOn) {
                    if (win != null) {
                        try { XiaomiHyperMaterial.disable(win); } catch (Throwable ignored) { }
                        try {
                            if (glass.isActiveFor(win)) glass.disable(win);
                        } catch (Throwable ignored) { }
                    }
                    return result;
                }
                Runnable fallback = () -> {
                    try {
                        if (flag(Prefs.GLASS, DeviceCapabilities.of(ime))) {
                            glass.afterConfigureWindow(win, isFullscreen, isCandidatesOnly);
                        }
                    } catch (Throwable ignored) { }
                };
                boolean handled = false;
                try {
                    handled = XiaomiHyperMaterial.onConfigureWindow(ime, win, false, fallback);
                } catch (Throwable ignored) { }
                if (handled) {
                    try {
                        if (win != null && glass.isActiveFor(win)) {
                            glass.disable(win);
                        }
                    } catch (Throwable ignored) { }
                } else {
                    try {
                        glass.afterConfigureWindow(win, isFullscreen, isCandidatesOnly);
                    } catch (Throwable ignored) { }
                }
            }
            return result;
        });

        hook(shown, chain -> {
            Object self = chain.getThisObject();
            if (service.isInstance(self) && self instanceof InputMethodService ime) {
                try { prepare(ime); } catch (Throwable ignored) { }
            }
            Object result = chain.proceed();
            if (service.isInstance(self) && self instanceof InputMethodService ime) {
                GboardExtras ex = extras;
                Window win = windowOf(ime);
                boolean fullscreenNow = isFullscreenSafe(ime);
                boolean excluded = isWindowExcluded(win) || fullscreenNow || !isInputViewShownSafe(ime);
                if (excluded) {
                    try { if (ex != null) ex.attachIme(ime); } catch (Throwable ignored) { }
                    if (win != null) {
                        if (fullscreenNow) {
                            setWindowExcluded(win, true);
                            try { XiaomiHyperMaterial.onConfigureWindow(ime, win, true, null); } catch (Throwable ignored) { }
                        } else {
                            try { XiaomiHyperMaterial.disable(win); } catch (Throwable ignored) { }
                        }
                        try {
                            if (glass.isActiveFor(win)) {
                                glass.disable(win);
                            }
                        } catch (Throwable ignored) { }
                        try { GlassVisualRuntime.setWindowExcluded(win, true); } catch (Throwable ignored) { }
                    } else {
                        try { GlassVisualRuntime.onWindowHidden(); } catch (Throwable ignored) { }
                    }
                    return result;
                }
                if (win != null) {
                    try { GlassVisualRuntime.setWindowExcluded(win, false); } catch (Throwable ignored) { }
                }
                try { if (ex != null) ex.onWindowShown(ime); } catch (Throwable ignored) { }
                if (win != null) {
                    if (ex != null) {
                        try {
                            View decor = win.getDecorView();
                            if (decor != null) {
                                decor.post(ex::refreshPadding);
                            }
                        } catch (Throwable ignored) { }
                    }
                    boolean glassOn = flag(Prefs.GLASS, DeviceCapabilities.of(ime));
                    if (!glassOn) {
                        try { XiaomiHyperMaterial.disable(win); } catch (Throwable ignored) { }
                        try {
                            if (glass.isActiveFor(win)) glass.disable(win);
                        } catch (Throwable ignored) { }
                    } else {
                        Runnable fallback = () -> {
                            try {
                                if (flag(Prefs.GLASS, DeviceCapabilities.of(ime))) {
                                    glass.onWindowShown(ime);
                                }
                            } catch (Throwable ignored) { }
                        };
                        boolean handled = false;
                        try {
                            handled = XiaomiHyperMaterial.onWindowShown(ime, win, fallback);
                        } catch (Throwable ignored) { }
                        if (handled) {
                            try {
                                if (glass.isActiveFor(win)) {
                                    glass.disable(win);
                                }
                            } catch (Throwable ignored) { }
                        } else {
                            try { glass.onWindowShown(ime); } catch (Throwable ignored) { }
                        }
                    }
                }
                try { GlassVisualRuntime.onWindowShown(ime); } catch (Throwable ignored) { }
            }
            return result;
        });

        hook(hidden, chain -> {
            Object result = chain.proceed();
            Object self = chain.getThisObject();
            if (service.isInstance(self) && self instanceof InputMethodService ime) {
                try {
                    GboardExtras ex = extras;
                    if (ex != null) ex.onWindowHidden();
                } catch (Throwable ignored) { }
                Window win = windowOf(ime);
                if (win != null) {
                    try { XiaomiHyperMaterial.onWindowHidden(win); } catch (Throwable ignored) { }
                    try {
                        if (glass.isActiveFor(win)) {
                            glass.onWindowHidden(ime);
                        }
                    } catch (Throwable ignored) { }
                }
                try { GlassVisualRuntime.onWindowHidden(); } catch (Throwable ignored) { }
            }
            return result;
        });
    }

    private void prepare(InputMethodService ime) {
        ensurePrefs();
        DeviceCapabilities caps = DeviceCapabilities.of(ime);
        GboardFlagRuntimeContext.attach(ime);
        GlassSetup.sync(ime, flag(Prefs.GLASS_THEME, caps));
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
