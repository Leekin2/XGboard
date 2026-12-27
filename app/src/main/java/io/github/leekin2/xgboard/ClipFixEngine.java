package io.github.leekin2.xgboard;

import android.content.SharedPreferences;
import android.os.Looper;
import android.os.Process;
import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;
import io.github.libxposed.api.XposedModuleInterface;
import java.lang.reflect.Executable;
import java.util.concurrent.Executor;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * Runs HyperClipFix's hook engine (com.clipboardfix.XposedInit, jiangshangwan/ClipboardFix,
 * GPL-3.0; for private use, the author asks not to publish re-mods) (packed in as an extra dex) as a
 * child module of XGboard. It reads its switches from XGboard's remote preferences group
 * "clipboardfix_settings", which XGboard's settings screen writes.
 */
final class ClipFixEngine {
    static final String GROUP = "clipboardfix_settings";
    private static final String ENTRY = "com.clipboardfix.XposedInit";
    /** One short-lived thread, so the lines keep their order. */
    private static final Executor LOG_LINES = new ThreadPoolExecutor(
            0, 1, 5, TimeUnit.SECONDS, new LinkedBlockingQueue<>(), task -> {
                Thread thread = new Thread(task, "xgboard-log");
                thread.setDaemon(true);
                return thread;
            });
    private final XposedModule part;

    private ClipFixEngine(XposedModule part) { this.part = part; }

    static ClipFixEngine load(XposedModule host) throws Exception {
        // The engine dex is packed into XGboard's APK as an extra classesN.dex (see build.sh), so
        // LSPosed loads and renames it together with XGboard's own code.
        ClassLoader loader = ClipFixEngine.class.getClassLoader();
        XposedModule part = (XposedModule) loader.loadClass(ENTRY).getDeclaredConstructor().newInstance();
        attachModuleFramework(part, new EngineView(host));
        return new ClipFixEngine(part);
    }

    private static void attachModuleFramework(XposedModule part, XposedInterface view) throws Exception {
        try {
            part.attachFramework(view, () -> { });
        } catch (NoSuchMethodError api101) {
            java.lang.reflect.Method legacy =
                    part.getClass().getMethod("attachFramework", XposedInterface.class);
            legacy.setAccessible(true);
            legacy.invoke(part, view);
        }
    }

    /**
     * The framework as the engine sees it: filters overlapping preferences through
     * {@link KashiBridge#engineView} and surgically blocks unconditional clipfix.dex hooks
     * that would otherwise collide with the pure-Java {@code xiaomi/*} bar & clipboard engine
     * while preserving clipboard group filtering when enabled.
     */
    private static final class EngineView implements XposedInterface {
        private final XposedModule host;
        private volatile SharedPreferences cachedOwn;
        private volatile SharedPreferences cachedClipReal;

        EngineView(XposedModule host) { this.host = host; }

        private SharedPreferences ownPrefs() {
            SharedPreferences p = cachedOwn;
            if (p != null) return p;
            try {
                p = host.getRemotePreferences(Prefs.GROUP);
                if (p != null) cachedOwn = p;
            } catch (Throwable ignored) { }
            return p;
        }

        private SharedPreferences realClipPrefs() {
            SharedPreferences p = cachedClipReal;
            if (p != null) return p;
            try {
                p = host.getRemotePreferences(GROUP);
                if (p != null) cachedClipReal = p;
            } catch (Throwable ignored) { }
            return p;
        }

        private boolean isGroupFilterEnabled() {
            try {
                SharedPreferences clip = realClipPrefs();
                return clip != null && clip.getBoolean("clipboard_group_filter", false);
            } catch (Throwable ignored) {
                return false;
            }
        }

        private boolean isBarOwnerActive() {
            return KashiBridge.isXiaomiBarInstalled() || KashiBridge.enabled(ownPrefs());
        }

        private boolean isUnsupportedDevice() {
            DeviceCapabilities caps = DeviceCapabilities.of(null);
            if (!caps.supportsXiaomiBottomBar) return true;
            // Before Application Context is ready on tablets, never let ClipFix reverse-trigger
            // when KASHI_BAR is explicitly false and phrase paths are absent.
            if (!caps.fullProbed && caps.isTablet && !isBarOwnerActive()) {
                return !hasAnyPhraseSystemPath();
            }
            return false;
        }

        private static boolean hasAnyPhraseSystemPath() {
            String[] paths = {
                    "/system_ext/priv-app/MiuiPhrase",
                    "/product/priv-app/MiuiPhrase",
                    "/system/priv-app/MiuiPhrase",
                    "/system_ext/app/MiuiPhrase",
                    "/product/app/MiuiPhrase",
                    "/mi_ext/product/priv-app/MiuiPhrase"
            };
            for (String path : paths) {
                try {
                    if (new java.io.File(path).exists()) return true;
                } catch (Throwable ignored) { }
            }
            return false;
        }

        private boolean shouldBlockClassInitializer(Class<?> origin) {
            if (origin == null) return false;
            if (isUnsupportedDevice()) return true;
            if (!isBarOwnerActive()) return false;
            String cls = origin.getName();
            if ("com.miui.inputmethod.InputMethodSwitchPopupView".equals(cls)
                    || "com.miui.inputmethod.MiuiClipboardManager".equals(cls)
                    || "com.android.server.clipboard.ClipboardService".equals(cls)
                    || "com.android.server.am.ActivityManagerService".equals(cls)
                    || cls.startsWith("android.inputmethodservice.InputMethodServiceInjector")
                    || cls.startsWith("android.inputmethodservice.InputMethodServiceStubImpl")
                    || cls.startsWith("com.miui.inputmethod.InputMethodBottomManager")) {
                return true;
            }
            if (("com.miui.inputmethod.InputMethodClipboardAdapter".equals(cls)
                    || "com.miui.inputmethod.InputMethodClipboardPhrasePopupView".equals(cls))
                    && !isGroupFilterEnabled()) {
                return true;
            }
            return false;
        }

        private boolean shouldBlockHook(Executable origin) {
            if (origin == null) return false;
            if (isUnsupportedDevice()) {
                // Unsupported device/tablet: never allow secondary bar/clipboard hooks to wake up
                // just because KASHI_BAR is disabled.
                return true;
            }
            if (!isBarOwnerActive()) return false;
            Class<?> owner = origin.getDeclaringClass();
            if (owner == null) return false;
            String cls = owner.getName();
            String name = origin.getName();

            // 1) SwitchPanelGlassHook: double glass / blur on IME switch popup.
            if ("com.miui.inputmethod.InputMethodSwitchPopupView".equals(cls)) return true;
            if ("android.widget.PopupWindow".equals(cls) && "setContentView".equals(name)) return true;

            // 2) ClipboardCopyDiag: stack-trace + WeChat UID probe on every setPrimaryClip.
            if ("android.content.ClipboardManager".equals(cls) && "setPrimaryClip".equals(name)) return true;

            // 3) ImeUnlockHook: duplicate framework/dex hooks (and loadDex swallowing).
            if ("android.inputmethodservice.InputMethodModuleManager".equals(cls) && "loadDex".equals(name)) return true;
            if (cls.startsWith("android.inputmethodservice.InputMethodServiceInjector")
                    || cls.startsWith("android.inputmethodservice.InputMethodServiceStubImpl")
                    || cls.startsWith("com.miui.inputmethod.InputMethodBottomManager")) {
                return true;
            }
            if ("android.inputmethodservice.InputMethodService".equals(cls)
                    && ("onCreate".equals(name) || "onWindowShown".equals(name)
                    || "onWindowHidden".equals(name) || "onFinishInputView".equals(name))) {
                return true;
            }

            // 4) SystemRelayHook & ClipWriteTraceHook: system_server broadcast/clipboard tracing.
            if ("com.android.server.am.ActivityManagerService".equals(cls)
                    && name.startsWith("broadcastIntent")) {
                return true;
            }
            if ("com.android.server.clipboard.ClipboardService".equals(cls)) return true;

            // 5) ClearConfirmTextHook: global TextView.setText and Resources.getText/getString hooks.
            if ("android.widget.TextView".equals(cls) && "setText".equals(name)) return true;
            if ("android.content.res.Resources".equals(cls)
                    && ("getText".equals(name) || "getString".equals(name))) {
                return true;
            }

            // 6) CrossDeviceClipboardHook colliding hooks (MAX_CLIP_LIST=20 truncation, pin/clear/image races).
            if ("com.miui.inputmethod.InputMethodClipboardAdapter".equals(cls)) {
                if ("setClipboardList".equals(name) || "removeClipboardListItem".equals(name)
                        || "loadVideoOrImage".equals(name) || "getImageItemMode".equals(name)) {
                    return true;
                }
                if (!isGroupFilterEnabled()) {
                    return true;
                }
            }
            if ("com.miui.inputmethod.InputMethodClipboardPhrasePopupView".equals(cls)) {
                if (name.startsWith("lambda$clearClipBoardData$")
                        || "deleteClipboardListItemAndTrack".equals(name)
                        || "deleteSavedFile".equals(name)) {
                    return true;
                }
                if (!isGroupFilterEnabled()) {
                    return true;
                }
            }
            if ("com.miui.inputmethod.MiuiClipboardManager".equals(cls)) {
                if ("getCrossDeviceClipboardData".equals(name)
                        || "getClipboardData".equals(name)
                        || "buildRecyclerViewDisplayList".equals(name)
                        || "addContentListToJsonArray".equals(name)
                        || "getNoExpiredClipboardData".equals(name)
                        || "shouldRemoveCurrentElement".equals(name)
                        || "deleteExpiredImgBasedClipboard".equals(name)
                        || "recordClipboardData".equals(name)) {
                    return true;
                }
            }
            if ("android.widget.PopupWindow".equals(cls) && "showAtLocation".equals(name)) {
                return !isGroupFilterEnabled();
            }
            return false;
        }

        @Override public SharedPreferences getRemotePreferences(String group) {
            SharedPreferences real = null;
            try { real = host.getRemotePreferences(group); } catch (Throwable ignored) { }
            if (!GROUP.equals(group)) return real;
            if (real != null) cachedClipReal = real;
            return KashiBridge.engineView(real, ownPrefs());
        }
        @Override public int getApiVersion() { return host.getApiVersion(); }
        @Override public String getFrameworkName() { return host.getFrameworkName(); }
        @Override public String getFrameworkVersion() { return host.getFrameworkVersion(); }
        @Override public long getFrameworkVersionCode() { return host.getFrameworkVersionCode(); }
        @Override public long getFrameworkProperties() { return host.getFrameworkProperties(); }
        @Override public HookBuilder hook(Executable origin) {
            if (shouldBlockHook(origin)) {
                return new NoOpHookBuilder(origin);
            }
            return host.hook(origin);
        }
        @Override public HookBuilder hookClassInitializer(Class<?> origin) {
            if (shouldBlockClassInitializer(origin)) {
                return new NoOpHookBuilder(null);
            }
            return host.hookClassInitializer(origin);
        }
        @Override public boolean deoptimize(Executable executable) { return host.deoptimize(executable); }
        @Override public Invoker<?, java.lang.reflect.Method> getInvoker(java.lang.reflect.Method method) { return host.getInvoker(method); }
        @Override public <T> CtorInvoker<T> getInvoker(java.lang.reflect.Constructor<T> constructor) { return host.getInvoker(constructor); }
        /**
         * The framework may pass every line on to its own service and wait for the answer. The engine
         * writes several of them each time the clipboard opens, and the keyboard must not stand still
         * for that.
         */
        @Override public void log(int priority, String tag, String msg) {
            Looper main = Looper.getMainLooper();
            if (main == null || !main.isCurrentThread() || Process.myUid() == Process.SYSTEM_UID) {
                host.log(priority, tag, msg);
                return;
            }
            LOG_LINES.execute(() -> {
                try { host.log(priority, tag, msg); } catch (Throwable ignored) { }
            });
        }
        @Override public void log(int priority, String tag, String msg, Throwable tr) { host.log(priority, tag, msg, tr); }
        @Override public android.content.pm.ApplicationInfo getModuleApplicationInfo() { return host.getModuleApplicationInfo(); }
        @Override public String[] listRemoteFiles() { return host.listRemoteFiles(); }
        @Override public android.os.ParcelFileDescriptor openRemoteFile(String name) throws java.io.FileNotFoundException { return host.openRemoteFile(name); }
    }

    private static final class NoOpHookBuilder implements XposedInterface.HookBuilder {
        private final Executable origin;
        private String id = "xgboard-blocked";

        NoOpHookBuilder(Executable origin) { this.origin = origin; }

        @Override public XposedInterface.HookBuilder setPriority(int priority) { return this; }
        @Override public XposedInterface.HookBuilder setExceptionMode(XposedInterface.ExceptionMode mode) { return this; }
        @Override public XposedInterface.HookBuilder setId(String id) { this.id = id; return this; }
        @Override public XposedInterface.HookHandle intercept(XposedInterface.Hooker hooker) {
            return new XposedInterface.HookHandle() {
                @Override public Executable getExecutable() { return origin; }
                @Override public void unhook() { }
                @Override public String getId() { return id; }
                @Override public XposedInterface.HookHandle replaceHook(XposedInterface.Hooker next) { return this; }
            };
        }
    }

    void onModuleLoaded(XposedModuleInterface.ModuleLoadedParam param) { part.onModuleLoaded(param); }

    void onSystemServerStarting(XposedModuleInterface.SystemServerStartingParam param) { part.onSystemServerStarting(param); }

    void onPackageLoaded(XposedModuleInterface.PackageLoadedParam param) { part.onPackageLoaded(param); }

    void onPackageReady(XposedModuleInterface.PackageReadyParam param) { part.onPackageReady(param); }

}
