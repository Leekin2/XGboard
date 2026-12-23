package io.github.leekin2.xgboard;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.graphics.Rect;
import android.inputmethodservice.InputMethodService;
import android.os.Build;
import android.os.Vibrator;
import android.os.VibratorManager;
import android.util.DisplayMetrics;
import android.view.WindowManager;
import android.view.WindowMetrics;
import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Locale;
import org.lsposed.hiddenapibypass.HiddenApiBypass;

/**
 * Shared device form-factor and hardware/framework capability detector used by both the settings
 * app ({@code MainActivity}) and Xposed hooks ({@code XGboardModule}, {@code CompactBar},
 * {@code XiaomiBarEngine}, {@code XiaomiClipboardEngine}, {@code XiaomiHyperMaterial},
 * {@code GboardExtras}).
 *
 * <p>Safe to call before a {@link Context} is available (e.g. {@code onModuleLoaded},
 * {@code onSystemServerStarting}, Direct Boot): starts with system-property/framework signals
 * ({@code fullProbed == false}) and upgrades atomically to a full hardware/package snapshot on the
 * first non-null {@link Context}.
 */
public final class DeviceCapabilities {
    private static final String PHRASE_PKG = "com.miui.phrase";
    private static final String MILINK_PKG = "com.milink.service";
    private static final String INJECTOR_CLASS = "android.inputmethodservice.InputMethodServiceInjector";
    private static final String MODULES_CLASS = "android.inputmethodservice.InputMethodModuleManager";

    private static final String[] PHRASE_SYSTEM_PATHS = {
            "/system_ext/priv-app/MiuiPhrase",
            "/system_ext/priv-app/MIUIPhrase",
            "/product/priv-app/MiuiPhrase",
            "/system/priv-app/MiuiPhrase",
            "/system_ext/app/MiuiPhrase",
            "/product/app/MiuiPhrase",
            "/mi_ext/product/priv-app/MiuiPhrase",
            "/mi_ext/product/app/MiuiPhrase"
    };

    private static final int PKG_UNKNOWN = 0;
    private static final int PKG_ENABLED = 1;
    private static final int PKG_DISABLED = -1;

    private static final String[] MILINK_SYSTEM_PATHS = {
            "/system_ext/priv-app/MiLinkService",
            "/product/priv-app/MiLinkService",
            "/system/priv-app/MiLinkService",
            "/system_ext/app/MiLinkService",
            "/product/app/MiLinkService",
            "/product/priv-app/MiLink",
            "/system_ext/priv-app/MiLink"
    };

    private static volatile boolean sHiddenApiReady;
    private static volatile DeviceCapabilities sCached;

    public final boolean isTablet;
    public final boolean isFoldable;
    public final boolean isHyperOs;
    public final boolean hasMiuiInjector;
    public final boolean hasPhraseApp;
    public final boolean hasMilinkApp;
    public final boolean hasVibrator;
    public final boolean miuiBottomPropSupported;
    public final boolean supportsXiaomiBottomBar;
    public final boolean supportsCompactBar;
    public final boolean supportsBarGlass;
    public final boolean supportsXiaomiClipboardPanel;
    public final boolean supportsCrossDeviceClipboard;
    public final boolean supportsHaptics;
    public final boolean supportsOneHandedDialog;
    public final boolean supportsCrossWindowBlur;
    public final boolean fullProbed;

    private DeviceCapabilities(
            boolean isTablet,
            boolean isFoldable,
            boolean isHyperOs,
            boolean hasMiuiInjector,
            boolean hasPhraseApp,
            boolean hasMilinkApp,
            boolean hasVibrator,
            boolean miuiBottomPropSupported,
            boolean supportsCrossWindowBlur,
            boolean fullProbed) {
        this.isTablet = isTablet;
        this.isFoldable = isFoldable;
        this.isHyperOs = isHyperOs;
        this.hasMiuiInjector = hasMiuiInjector;
        this.hasPhraseApp = hasPhraseApp;
        this.hasMilinkApp = hasMilinkApp;
        this.hasVibrator = hasVibrator;
        this.miuiBottomPropSupported = miuiBottomPropSupported;
        this.supportsXiaomiBottomBar = hasMiuiInjector && miuiBottomPropSupported && hasPhraseApp;
        this.supportsCompactBar = this.supportsXiaomiBottomBar;
        this.supportsBarGlass = this.supportsXiaomiBottomBar;
        this.supportsXiaomiClipboardPanel = this.supportsXiaomiBottomBar && hasPhraseApp;
        this.supportsCrossDeviceClipboard = hasMilinkApp;
        this.supportsHaptics = hasVibrator;
        this.supportsOneHandedDialog = !isTablet;
        this.supportsCrossWindowBlur = supportsCrossWindowBlur;
        this.fullProbed = fullProbed;
    }

    /**
     * Returns the cached capability snapshot for this process, upgrading from a partial early
     * snapshot to a full hardware/package snapshot once a non-null {@link Context} is available.
     */
    public static DeviceCapabilities of(Context context) {
        DeviceCapabilities cur = sCached;
        if (cur != null && cur.fullProbed) {
            return cur;
        }
        Context effective = context != null ? context : currentApplicationContext();
        if (cur != null && effective == null) {
            return cur;
        }
        synchronized (DeviceCapabilities.class) {
            cur = sCached;
            if (cur != null && (cur.fullProbed || effective == null)) {
                return cur;
            }
            DeviceCapabilities probed = probe(effective);
            sCached = probed;
            return probed;
        }
    }

    /** Re-probes all capabilities immediately and replaces the process cache. */
    public static DeviceCapabilities refresh(Context context) {
        Context effective = context != null ? context : currentApplicationContext();
        synchronized (DeviceCapabilities.class) {
            DeviceCapabilities probed = probe(effective);
            sCached = probed;
            return probed;
        }
    }

    /** Convenience helper returning whether this device is a tablet (excluding foldables). */
    public static boolean isTabletDevice(Context context) {
        return of(context).isTablet;
    }

    /**
     * Returns true when the current active display behaves as a large screen (tablets or unfolded
     * foldables with {@code smallestScreenWidthDp >= 600}). Unlike {@link #isTablet}, this reads
     * live {@link Configuration} so foldables update immediately across fold/unfold transitions.
     */
    public static boolean isLargeScreen(Context context) {
        DeviceCapabilities caps = of(context);
        if (caps.isTablet) return true;
        try {
            Resources res = context != null ? context.getResources() : Resources.getSystem();
            if (res != null) {
                Configuration cfg = res.getConfiguration();
                if (cfg != null
                        && cfg.smallestScreenWidthDp != Configuration.SMALLEST_SCREEN_WIDTH_DP_UNDEFINED) {
                    return cfg.smallestScreenWidthDp >= 600;
                }
            }
        } catch (Throwable ignored) { }
        return false;
    }

    /** Compact diagnostic summary for logs. */
    public String summary() {
        return "tablet=" + isTablet
                + ", foldable=" + isFoldable
                + ", hyperOs=" + isHyperOs
                + ", injector=" + hasMiuiInjector
                + ", bottomProp=" + miuiBottomPropSupported
                + ", phrase=" + hasPhraseApp
                + ", milink=" + hasMilinkApp
                + ", vibrator=" + hasVibrator
                + ", xiaomiBar=" + supportsXiaomiBottomBar
                + ", clipPanel=" + supportsXiaomiClipboardPanel
                + ", crossClip=" + supportsCrossDeviceClipboard
                + ", haptics=" + supportsHaptics
                + ", blur=" + supportsCrossWindowBlur
                + ", full=" + fullProbed;
    }

    private static DeviceCapabilities probe(Context ctx) {
        ensureHiddenApi();
        boolean full = ctx != null;

        boolean foldable = readMiuiBuildBoolean("IS_FOLDABLE")
                || "2".equals(getProp("persist.sys.muiltidisplay_type"))
                || "2".equals(getProp("persist.sys.multidisplay_type"))
                || hasHingeSensorFeature(ctx);

        boolean charTablet = hasTabletCharacteristic(getProp("ro.build.characteristics"));
        boolean miuiTablet = readMiuiBuildBoolean("IS_TABLET");
        int swDp = smallestScreenWidthDp(ctx);
        boolean tablet = charTablet || miuiTablet || (!foldable && swDp >= 600);

        boolean hyperOs = !getProp("ro.mi.os.version.name").isEmpty()
                || !getProp("ro.miui.ui.version.name").isEmpty();

        boolean injector = detectMiuiInjector();
        boolean bottomProp = detectMiuiBottomProp(hyperOs, injector);

        boolean phrase;
        boolean milink;
        boolean vibrator;
        if (full) {
            phrase = detectPhraseApp(ctx);
            milink = detectMilinkApp(ctx);
            vibrator = detectVibrator(ctx);
        } else {
            boolean explicitBottomProp = isExplicitTrueProp("ro.miui.support_miui_ime_bottom");
            phrase = anyPathExists(PHRASE_SYSTEM_PATHS) || (injector && explicitBottomProp);
            milink = anyPathExists(MILINK_SYSTEM_PATHS) || hyperOs;
            vibrator = !tablet;
        }

        boolean crossBlur = detectCrossWindowBlur(ctx);

        return new DeviceCapabilities(
                tablet,
                foldable,
                hyperOs,
                injector,
                phrase,
                milink,
                vibrator,
                bottomProp,
                crossBlur,
                full);
    }

    private static void ensureHiddenApi() {
        if (sHiddenApiReady) return;
        synchronized (DeviceCapabilities.class) {
            if (sHiddenApiReady) return;
            try {
                HiddenApiBypass.addHiddenApiExemptions("L");
                sHiddenApiReady = true;
            } catch (Throwable ignored) { }
        }
    }

    private static Context currentApplicationContext() {
        ensureHiddenApi();
        try {
            Class<?> at = Class.forName("android.app.ActivityThread");
            Object app = at.getMethod("currentApplication").invoke(null);
            if (app instanceof Context c) return c;
            Object thread = at.getMethod("currentActivityThread").invoke(null);
            if (thread != null) {
                Object sysCtx = at.getMethod("getSystemContext").invoke(thread);
                if (sysCtx instanceof Context c) return c;
            }
        } catch (Throwable ignored) { }
        return null;
    }

    private static boolean isExplicitTrueProp(String key) {
        String raw = getProp(key).trim().toLowerCase(Locale.ROOT);
        return "1".equals(raw) || "true".equals(raw);
    }

    private static boolean hasHingeSensorFeature(Context ctx) {
        if (ctx == null) return false;
        try {
            PackageManager pm = ctx.getPackageManager();
            return pm != null && pm.hasSystemFeature(PackageManager.FEATURE_SENSOR_HINGE_ANGLE);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static String getProp(String key) {
        try {
            Class<?> sp = Class.forName("android.os.SystemProperties");
            Method get = sp.getMethod("get", String.class, String.class);
            Object val = get.invoke(null, key, "");
            return val instanceof String s ? s : "";
        } catch (Throwable ignored) {
            return "";
        }
    }

    private static boolean readMiuiBuildBoolean(String fieldName) {
        try {
            Class<?> buildCls = Class.forName("miui.os.Build");
            Field f = buildCls.getDeclaredField(fieldName);
            f.setAccessible(true);
            return f.getBoolean(null);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean hasTabletCharacteristic(String raw) {
        if (raw == null || raw.isEmpty()) return false;
        String[] parts = raw.split(",");
        for (String part : parts) {
            if ("tablet".equalsIgnoreCase(part.trim())) {
                return true;
            }
        }
        return false;
    }

    private static int smallestScreenWidthDp(Context ctx) {
        if (ctx != null) {
            try {
                WindowManager wm = ctx.getSystemService(WindowManager.class);
                Resources res = ctx.getResources();
                if (wm != null && res != null) {
                    WindowMetrics maxMetrics = wm.getMaximumWindowMetrics();
                    Rect bounds = maxMetrics != null ? maxMetrics.getBounds() : null;
                    DisplayMetrics dm = res.getDisplayMetrics();
                    if (bounds != null && dm != null && dm.density > 0f) {
                        int minPx = Math.min(bounds.width(), bounds.height());
                        if (minPx > 0) {
                            return Math.round(minPx / dm.density);
                        }
                    }
                }
            } catch (Throwable ignored) { }
        }
        try {
            Resources res = ctx != null ? ctx.getResources() : Resources.getSystem();
            if (res == null) return 0;
            Configuration cfg = res.getConfiguration();
            if (cfg != null && cfg.smallestScreenWidthDp != Configuration.SMALLEST_SCREEN_WIDTH_DP_UNDEFINED) {
                return cfg.smallestScreenWidthDp;
            }
        } catch (Throwable ignored) { }
        return 0;
    }

    private static boolean detectMiuiInjector() {
        try {
            Class.forName(INJECTOR_CLASS, false, InputMethodService.class.getClassLoader());
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean detectMiuiBottomProp(boolean isHyperOs, boolean hasMiuiInjector) {
        String raw = getProp("ro.miui.support_miui_ime_bottom").trim().toLowerCase(Locale.ROOT);
        if ("0".equals(raw) || "false".equals(raw)) {
            return false;
        }
        if ("1".equals(raw) || "true".equals(raw)) {
            return true;
        }
        return isHyperOs && hasMiuiInjector;
    }

    private static boolean detectPhraseApp(Context ctx) {
        int pkgState = queryPackageState(ctx, PHRASE_PKG);
        if (pkgState == PKG_ENABLED) {
            return true;
        }
        if (pkgState == PKG_DISABLED) {
            return false;
        }
        try {
            Class<?> modMgr = Class.forName(
                    MODULES_CLASS, false, InputMethodService.class.getClassLoader());
            Method getApkPath = modMgr.getDeclaredMethod("getApkPath", Context.class, String.class);
            getApkPath.setAccessible(true);
            Object res = getApkPath.invoke(null, ctx, PHRASE_PKG);
            if (res instanceof String s && !s.isEmpty()) {
                return true;
            }
        } catch (Throwable ignored) { }
        return anyPathExists(PHRASE_SYSTEM_PATHS);
    }

    private static boolean detectMilinkApp(Context ctx) {
        int pkgState = queryPackageState(ctx, MILINK_PKG);
        if (pkgState == PKG_ENABLED) {
            return true;
        }
        if (pkgState == PKG_DISABLED) {
            return false;
        }
        return anyPathExists(MILINK_SYSTEM_PATHS);
    }

    private static int queryPackageState(Context ctx, String pkg) {
        if (ctx == null || pkg == null) return PKG_UNKNOWN;
        try {
            PackageManager pm = ctx.getPackageManager();
            if (pm == null) return PKG_UNKNOWN;
            PackageInfo info = pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0));
            if (info == null) return PKG_UNKNOWN;
            if (info.applicationInfo != null && !info.applicationInfo.enabled) {
                return PKG_DISABLED;
            }
            return PKG_ENABLED;
        } catch (Throwable ignored) {
            return PKG_UNKNOWN;
        }
    }

    private static boolean anyPathExists(String[] paths) {
        for (String path : paths) {
            try {
                if (new File(path).exists()) return true;
            } catch (Throwable ignored) { }
        }
        return false;
    }

    private static boolean detectVibrator(Context ctx) {
        if (ctx == null) return true;
        try {
            VibratorManager vm = ctx.getSystemService(VibratorManager.class);
            if (vm != null) {
                int[] ids = vm.getVibratorIds();
                if (ids == null || ids.length == 0) {
                    return false;
                }
                Vibrator def = vm.getDefaultVibrator();
                return def != null && def.hasVibrator();
            }
        } catch (Throwable ignored) { }
        try {
            @SuppressWarnings("deprecation")
            Vibrator v = ctx.getSystemService(Vibrator.class);
            return v != null && v.hasVibrator();
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean detectCrossWindowBlur(Context ctx) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            return false;
        }
        String sfProp = getProp("ro.surface_flinger.supports_background_blur")
                .trim()
                .toLowerCase(Locale.ROOT);
        if ("1".equals(sfProp) || "true".equals(sfProp)) {
            return true;
        }
        if (ctx != null) {
            try {
                WindowManager wm = ctx.getSystemService(WindowManager.class);
                if (wm != null && wm.isCrossWindowBlurEnabled()) {
                    return true;
                }
            } catch (Throwable ignored) { }
        }
        return false;
    }
}
