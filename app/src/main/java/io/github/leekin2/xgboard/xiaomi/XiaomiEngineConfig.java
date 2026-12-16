package io.github.leekin2.xgboard.xiaomi;

import android.content.Context;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.util.Log;
import io.github.leekin2.xgboard.Prefs;
import io.github.libxposed.api.XposedInterface;
import java.lang.ref.SoftReference;
import java.lang.reflect.Constructor;
import java.lang.reflect.Executable;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.IntSupplier;
import org.lsposed.hiddenapibypass.HiddenApiBypass;

/**
 * Runtime configuration, glass/theme coordination state, and reflection/hook helpers
 * shared across the pure-Java Xiaomi bottom bar and clipboard engine.
 */
public final class XiaomiEngineConfig {
    public static final String TAG = "XGboardXiaomi";

    /** Authoritative dark/light panel colors matching the single-piece glass theme. */
    public static final int THEME_DARK_COLOR = 0xFF202329;
    public static final int THEME_LIGHT_COLOR = 0xFFF3F5F8;

    private static volatile boolean compactBar = true;
    private static volatile boolean glassActive = true;
    private static volatile boolean glassTheme = true;
    private static volatile boolean barGlass = true;
    private static volatile Boolean explicitNightMode = null;
    private static volatile boolean opaquePopupCoveringBar = false;
    private static volatile int activePanelColor = 0;
    private static volatile IntSupplier clipboardLimitSupplier = () -> Prefs.DEFAULT_CLIPBOARD_LIMIT;
    private static volatile boolean sHiddenApiReady;

    private static final Object MISS = new Object();
    private static final WeakHashMap<Class<?>, SoftReference<ConcurrentHashMap<String, Object>>> FIELD_CACHE =
            new WeakHashMap<>();
    private static final WeakHashMap<Class<?>, SoftReference<ConcurrentHashMap<String, Object>>> METHOD_CACHE =
            new WeakHashMap<>();
    private static final WeakHashMap<Class<?>, SoftReference<ConcurrentHashMap<String, Object>>> MATCH_CACHE =
            new WeakHashMap<>();

    private XiaomiEngineConfig() { }

    /**
     * Configures the engine flags and clipboard limit supplier from host preferences.
     */
    public static void configure(
            boolean compactBarEnabled,
            boolean glassEnabled,
            boolean glassThemeEnabled,
            boolean barGlassEnabled,
            IntSupplier limitSupplier) {
        compactBar = compactBarEnabled;
        glassActive = glassEnabled;
        glassTheme = glassThemeEnabled;
        barGlass = barGlassEnabled;
        if (limitSupplier != null) {
            clipboardLimitSupplier = limitSupplier;
        }
    }

    /** Updates the live clipboard history limit provider (0 = unlimited). */
    public static void setClipboardLimitSupplier(IntSupplier limitSupplier) {
        if (limitSupplier != null) {
            clipboardLimitSupplier = limitSupplier;
        }
    }

    /** Ensures Android hidden API exemptions are registered once per process. */
    public static void ensureHiddenApi() {
        if (sHiddenApiReady) return;
        sHiddenApiReady = true;
        try {
            HiddenApiBypass.addHiddenApiExemptions("L");
        } catch (Throwable ignored) { }
    }

    /** Returns the configured maximum clipboard history item count, or 0 for unlimited. */
    public static int getClipboardLimit() {
        try {
            return Math.max(0, clipboardLimitSupplier.getAsInt());
        } catch (Throwable ignored) {
            return Prefs.DEFAULT_CLIPBOARD_LIMIT;
        }
    }

    /**
     * Synchronizes live glass and night-mode state so bottom bar coloring and popups
     * never fight the single-piece glass layer.
     */
    public static void syncGlassState(boolean glassEnabled, boolean glassThemeEnabled, boolean isNight) {
        glassActive = glassEnabled;
        glassTheme = glassThemeEnabled;
        explicitNightMode = isNight;
    }

    public static void setCompactBar(boolean enabled) {
        compactBar = enabled;
    }

    public static void setBarGlass(boolean enabled) {
        barGlass = enabled;
    }

    public static void notifyBarGlass(boolean enabled) {
        barGlass = enabled;
    }

    public static boolean isBarGlassEnabled() {
        return barGlass;
    }

    public static void setNightMode(boolean isNight) {
        explicitNightMode = isNight;
    }

    public static void clearExplicitNightMode() {
        explicitNightMode = null;
    }

    public static boolean hasExplicitNightMode() {
        return explicitNightMode != null;
    }

    /**
     * Marks whether an opaque (non-glass) popup window is currently open above the bar.
     * When false and glass/compact mode is active, {@code setBottomColor} must not paint a solid
     * background over the single-piece glass layer.
     */
    public static void setOpaquePopupCoveringBar(boolean covering) {
        opaquePopupCoveringBar = covering;
    }

    public static void setActivePanelColor(int color) {
        activePanelColor = color;
    }

    public static boolean isCompactBar() {
        return compactBar;
    }

    public static boolean isGlassActive() {
        return glassActive;
    }

    public static boolean isGlassTheme() {
        return glassTheme;
    }

    public static boolean isBarGlass() {
        return barGlass;
    }

    public static boolean isNightMode() {
        return isNightMode(null);
    }

    public static boolean isNightMode(Context context) {
        Boolean explicit = explicitNightMode;
        if (explicit != null) {
            return explicit;
        }
        try {
            Resources res = context != null ? context.getResources() : Resources.getSystem();
            if (res != null) {
                return (res.getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                        == Configuration.UI_MODE_NIGHT_YES;
            }
        } catch (Throwable ignored) { }
        return false;
    }

    public static boolean isOpaquePopupCoveringBar() {
        return opaquePopupCoveringBar;
    }

    public static int getActivePanelColor() {
        return activePanelColor;
    }

    /** Returns true when {@code setBottomColor} must leave the bar background transparent. */
    public static boolean shouldKeepBarTransparent() {
        return glassActive && barGlass && !opaquePopupCoveringBar;
    }

    /** Returns true when periodic PixelCopy bar sampling should stay disabled. */
    public static boolean shouldDisableColorSampling() {
        return glassActive && barGlass;
    }

    /** Returns true when {@code color} has luminance below 0.5 (dark surface). */
    public static boolean isDarkColor(int color) {
        double lum = (0.299 * ((color >> 16) & 0xFF)
                + 0.587 * ((color >> 8) & 0xFF)
                + 0.114 * (color & 0xFF)) / 255.0;
        return lum < 0.5;
    }

    /** Returns true when {@code color} is strongly saturated (e.g. a bright chip/button). */
    public static boolean isVividColor(int color) {
        int r = (color >> 16) & 0xFF;
        int g = (color >> 8) & 0xFF;
        int b = color & 0xFF;
        int max = Math.max(r, Math.max(g, b));
        int min = Math.min(r, Math.min(g, b));
        int delta = max - min;
        return delta > 28 && max > 0 && ((float) delta / max) > 0.25f;
    }

    /** Returns the authoritative theme/panel color for sheets and opaque popups. */
    public static int getEffectiveThemeColor() {
        return getEffectiveThemeColor(null);
    }

    /** Returns the authoritative theme/panel color using the given context when night mode is implicit. */
    public static int getEffectiveThemeColor(Context context) {
        boolean night = isNightMode(context);
        if (glassTheme || (glassActive && barGlass)) {
            return night ? THEME_DARK_COLOR : THEME_LIGHT_COLOR;
        }
        int active = activePanelColor;
        if (active != 0 && isDarkColor(active) == night && !isVividColor(active)) {
            return active;
        }
        return night ? THEME_DARK_COLOR : THEME_LIGHT_COLOR;
    }

    // ---- Hook & Logging Helpers ----

    public static void hook(XposedInterface xposed, Executable target, XposedInterface.Hooker hooker) {
        if (xposed == null || target == null || hooker == null) return;
        target.setAccessible(true);
        xposed.hook(target)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(hooker);
    }

    public static void info(XposedInterface xposed, String message) {
        Log.i(TAG, message);
        if (xposed != null) {
            try {
                xposed.log(Log.INFO, TAG, message);
            } catch (Throwable ignored) { }
        }
    }

    public static void error(XposedInterface xposed, String message, Throwable failure) {
        Log.e(TAG, message, failure);
        if (xposed != null) {
            try {
                xposed.log(Log.ERROR, TAG, message + ": " + failure);
            } catch (Throwable ignored) { }
        }
    }

    // ---- Reflection Helpers ----

    public static Class<?> findClass(String name, ClassLoader cl) {
        try {
            return Class.forName(name, false, cl);
        } catch (Throwable t) {
            return null;
        }
    }

    private static ConcurrentHashMap<String, Object> cacheFor(
            WeakHashMap<Class<?>, SoftReference<ConcurrentHashMap<String, Object>>> root,
            Class<?> cls) {
        synchronized (root) {
            SoftReference<ConcurrentHashMap<String, Object>> ref = root.get(cls);
            ConcurrentHashMap<String, Object> map = ref != null ? ref.get() : null;
            if (map == null) {
                map = new ConcurrentHashMap<>();
                root.put(cls, new SoftReference<>(map));
            }
            return map;
        }
    }

    public static Field findField(Class<?> cls, String name) {
        if (cls == null || name == null) return null;
        ConcurrentHashMap<String, Object> map = cacheFor(FIELD_CACHE, cls);
        Object cached = map.get(name);
        if (cached != null) return cached == MISS ? null : (Field) cached;
        for (Class<?> c = cls; c != null; c = c.getSuperclass()) {
            try {
                Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                map.putIfAbsent(name, f);
                return f;
            } catch (NoSuchFieldException ignored) { }
        }
        map.putIfAbsent(name, MISS);
        return null;
    }

    public static Object getObjectField(Object obj, String name) {
        if (obj == null) return null;
        Field f = findField(obj.getClass(), name);
        if (f == null) return null;
        try {
            return f.get(obj);
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static void setObjectField(Object obj, String name, Object value) {
        if (obj == null) return;
        Field f = findField(obj.getClass(), name);
        if (f == null) return;
        try {
            f.set(obj, value);
        } catch (Throwable ignored) { }
    }

    public static Object getStaticField(Class<?> cls, String name) {
        Field f = findField(cls, name);
        if (f == null) return null;
        try {
            return f.get(null);
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static void setStaticField(Class<?> cls, String name, Object value) {
        Field f = findField(cls, name);
        if (f == null) return;
        try {
            f.set(null, value);
        } catch (Throwable ignored) { }
    }

    public static int getStaticInt(Class<?> cls, String name, int fallback) {
        Object v = getStaticField(cls, name);
        return v instanceof Number n ? n.intValue() : fallback;
    }

    public static void setStaticInt(Class<?> cls, String name, int value) {
        Field f = findField(cls, name);
        if (f == null) return;
        try {
            f.setInt(null, value);
        } catch (Throwable ignored) { }
    }

    public static boolean getStaticBoolean(Class<?> cls, String name, boolean fallback) {
        Object v = getStaticField(cls, name);
        return v instanceof Boolean b ? b : fallback;
    }

    public static void setStaticBoolean(Class<?> cls, String name, boolean value) {
        Field f = findField(cls, name);
        if (f == null) return;
        try {
            f.setBoolean(null, value);
        } catch (Throwable ignored) { }
    }

    public static int getIntField(Object obj, String name, int fallback) {
        Object v = getObjectField(obj, name);
        return v instanceof Number n ? n.intValue() : fallback;
    }

    public static void setIntField(Object obj, String name, int value) {
        if (obj == null) return;
        Field f = findField(obj.getClass(), name);
        if (f == null) return;
        try {
            f.setInt(obj, value);
        } catch (Throwable ignored) { }
    }

    public static boolean getBooleanField(Object obj, String name, boolean fallback) {
        Object v = getObjectField(obj, name);
        return v instanceof Boolean b ? b : fallback;
    }

    public static void setBooleanField(Object obj, String name, boolean value) {
        if (obj == null) return;
        Field f = findField(obj.getClass(), name);
        if (f == null) return;
        try {
            f.setBoolean(obj, value);
        } catch (Throwable ignored) { }
    }

    public static Method findMethod(Class<?> cls, String name, Class<?>... params) {
        if (cls == null || name == null) return null;
        String key;
        if (params == null || params.length == 0) {
            key = name + "()";
        } else {
            StringBuilder sb = new StringBuilder(name).append('(');
            for (Class<?> p : params) sb.append(p == null ? "null" : p.getName()).append(',');
            sb.append(')');
            key = sb.toString();
        }
        ConcurrentHashMap<String, Object> map = cacheFor(METHOD_CACHE, cls);
        Object cached = map.get(key);
        if (cached != null) return cached == MISS ? null : (Method) cached;
        for (Class<?> c = cls; c != null; c = c.getSuperclass()) {
            try {
                Method m = c.getDeclaredMethod(name, params);
                m.setAccessible(true);
                map.putIfAbsent(key, m);
                return m;
            } catch (NoSuchMethodException ignored) { }
        }
        map.putIfAbsent(key, MISS);
        return null;
    }

    public static List<Method> findMethodsByName(Class<?> cls, String name) {
        List<Method> result = new ArrayList<>();
        if (cls == null || name == null) return result;
        for (Method m : cls.getDeclaredMethods()) {
            if (name.equals(m.getName())) {
                m.setAccessible(true);
                result.add(m);
            }
        }
        return result;
    }

    public static Object callStaticMethod(Class<?> cls, String name, Object... args) {
        Method m = findMatchingMethod(cls, name, args);
        if (m == null) return null;
        try {
            return m.invoke(null, args);
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static Object callMethod(Object target, String name, Object... args) {
        if (target == null) return null;
        Method m = findMatchingMethod(target.getClass(), name, args);
        if (m == null) return null;
        try {
            return m.invoke(target, args);
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static Constructor<?> findMatchingConstructor(Class<?> cls, Object... args) {
        if (cls == null) return null;
        for (Constructor<?> c : cls.getDeclaredConstructors()) {
            Class<?>[] pt = c.getParameterTypes();
            if (matchesParams(pt, args)) {
                c.setAccessible(true);
                return c;
            }
        }
        return null;
    }

    private static Method findMatchingMethod(Class<?> cls, String name, Object... args) {
        if (cls == null || name == null) return null;
        String key;
        int n = args == null ? 0 : args.length;
        if (n == 0) {
            key = name + "()";
        } else {
            StringBuilder sb = new StringBuilder(name).append('(');
            for (int i = 0; i < n; i++) {
                Object a = args[i];
                sb.append(a == null ? "null" : a.getClass().getName()).append(',');
            }
            sb.append(')');
            key = sb.toString();
        }
        ConcurrentHashMap<String, Object> map = cacheFor(MATCH_CACHE, cls);
        Object cached = map.get(key);
        if (cached != null) return cached == MISS ? null : (Method) cached;
        for (Class<?> c = cls; c != null; c = c.getSuperclass()) {
            for (Method m : c.getDeclaredMethods()) {
                if (name.equals(m.getName()) && matchesParams(m.getParameterTypes(), args)) {
                    m.setAccessible(true);
                    map.putIfAbsent(key, m);
                    return m;
                }
            }
        }
        map.putIfAbsent(key, MISS);
        return null;
    }

    private static boolean matchesParams(Class<?>[] pt, Object[] args) {
        int n = args == null ? 0 : args.length;
        if (pt.length != n) return false;
        for (int i = 0; i < n; i++) {
            Object a = args[i];
            if (a == null) {
                if (pt[i].isPrimitive()) return false;
            } else if (!box(pt[i]).isAssignableFrom(a.getClass())) {
                return false;
            }
        }
        return true;
    }

    private static Class<?> box(Class<?> c) {
        if (!c.isPrimitive()) return c;
        if (c == int.class) return Integer.class;
        if (c == boolean.class) return Boolean.class;
        if (c == long.class) return Long.class;
        if (c == float.class) return Float.class;
        if (c == double.class) return Double.class;
        if (c == byte.class) return Byte.class;
        if (c == short.class) return Short.class;
        if (c == char.class) return Character.class;
        return c;
    }
}
