package io.github.leekin2.xgboard;

import android.content.SharedPreferences;
import android.util.Log;
import io.github.leekin2.xgboard.xiaomi.XiaomiBarEngine;
import io.github.leekin2.xgboard.xiaomi.XiaomiClipboardEngine;
import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.Executable;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/**
 * Coordinates the pure-Java HyperOS keyboard bar and clipboard engines (io.github.leekin2.xgboard.xiaomi)
 * with XGboard's preferences and suppresses overlapping hooks in the secondary clipboard engine.
 */
public final class KashiBridge {
    private static final String TAG = "XGboard";
    private static volatile XGboardModule module;
    private static volatile SharedPreferences cachedXgPrefs;
    private static volatile SharedPreferences cachedRealClipPrefs;
    private static volatile SharedPreferences cachedFilteredView;

    private KashiBridge() { }

    static boolean enabled(SharedPreferences prefs) {
        try {
            return prefs == null || prefs.getBoolean(Prefs.KASHI_BAR, true);
        } catch (Throwable t) {
            return true;
        }
    }

    /** Keyboard process: pure-Java HyperOS bar, slot stability, arc menu, glass & clipboard hooks. */
    static void installKeyboard(
            XGboardModule m,
            boolean compact,
            boolean glassActive,
            boolean glassTheme,
            boolean barGlass) {
        module = m;
        refreshCachedPrefs(m);
        XiaomiBarEngine.installKeyboard(m, compact, glassActive, glassTheme, barGlass, KashiBridge::clipboardLimit);
        m.info("bar engine: keyboard hooks ready");
    }

    /** com.miui.phrase: provider access, 72h/local-image retention, configurable history limit. */
    static void installPhrase(XGboardModule m, ClassLoader loader) {
        module = m;
        refreshCachedPrefs(m);
        XiaomiClipboardEngine.installPhrase(m, loader, KashiBridge::clipboardLimit);
        m.info("bar engine: phrase hooks ready");
    }

    /** Settings: keeps the enhanced keyboard bar configuration section unlocked. */
    static void installSettings(XGboardModule m, ClassLoader loader) {
        module = m;
        refreshCachedPrefs(m);
        XiaomiBarEngine.installSettings(m, loader);
        m.info("bar engine: settings hooks ready");
    }

    private static void refreshCachedPrefs(XGboardModule m) {
        if (m == null || cachedXgPrefs != null) return;
        try {
            SharedPreferences p = m.getRemotePreferences(Prefs.GROUP);
            if (p != null) cachedXgPrefs = p;
        } catch (Throwable ignored) { }
    }

    static int clipboardLimit() {
        SharedPreferences p = cachedXgPrefs;
        if (p == null) {
            XGboardModule m = module;
            if (m != null) {
                try {
                    p = m.getRemotePreferences(Prefs.GROUP);
                    if (p != null) cachedXgPrefs = p;
                } catch (Throwable ignored) { }
            }
        }
        if (p == null) return Prefs.DEFAULT_CLIPBOARD_LIMIT;
        try {
            return Math.max(0, p.getInt(Prefs.CLIPBOARD_LIMIT, Prefs.DEFAULT_CLIPBOARD_LIMIT));
        } catch (Throwable ignored) {
            return Prefs.DEFAULT_CLIPBOARD_LIMIT;
        }
    }

    /**
     * Kept only as a minimal binary/source compatibility shim for legacy {@code de.robv.android.xposed.XposedBridge}.
     */
    @Deprecated
    public static void hook(Executable method, XposedInterface.Hooker hooker) {
        XGboardModule m = module;
        if (m == null) throw new IllegalStateException("XGboard not loaded");
        m.hook(method, hooker);
    }

    /**
     * Kept only as a minimal compatibility shim for legacy {@code de.robv.android.xposed.XposedBridge}.
     */
    @Deprecated
    public static void log(String text, Throwable failure) {
        XGboardModule m = module;
        if (m != null && failure != null) m.error("bar engine", failure);
        else if (m != null) m.info(text);
        else Log.i(TAG, text);
    }

    /**
     * Disabled: checking package presence alone false-positives when an external bar APK is installed
     * but disabled in LSPosed, breaking user preference toggles.
     */
    static boolean externalBarPresent() {
        return false;
    }

    /**
     * Preferences seen by the secondary clipboard engine: while the built-in bar is enabled,
     * overlapping keys are always reported off — even if {@code real == null} (Direct Boot).
     */
    static SharedPreferences engineView(SharedPreferences real, SharedPreferences xgboard) {
        if (!enabled(xgboard)) {
            return real;
        }
        if (real == cachedRealClipPrefs && cachedFilteredView != null) {
            return cachedFilteredView;
        }
        SharedPreferences wrapped = new FilteredPrefs(real, xgboard);
        cachedRealClipPrefs = real;
        cachedFilteredView = wrapped;
        return wrapped;
    }

    private static final class FilteredPrefs implements SharedPreferences {
        private static final Set<String> OFF = Set.of(
                "ime_fullscreen_unlock", "ime_sink_layout", "clipboard_unlimit_count",
                "clipboard_unlimit_time", "clipboard_pin_entry", "clipboard_panel_color",
                "clipboard_panel_advanced_material");
        private final SharedPreferences real;
        private final SharedPreferences xgboard;

        FilteredPrefs(SharedPreferences real, SharedPreferences xgboard) {
            this.real = real;
            this.xgboard = xgboard;
        }

        private boolean suppressOverlaps() {
            return enabled(xgboard);
        }

        @Override public boolean getBoolean(String key, boolean def) {
            if (suppressOverlaps() && OFF.contains(key)) return false;
            return real != null ? real.getBoolean(key, def) : def;
        }

        @Override public Map<String, ?> getAll() {
            Map<String, Object> all = real != null ? new HashMap<>(real.getAll()) : new HashMap<>();
            if (suppressOverlaps()) {
                for (String key : OFF) all.put(key, false);
            }
            return all;
        }

        @Override public String getString(String key, String def) {
            return real != null ? real.getString(key, def) : def;
        }

        @Override public Set<String> getStringSet(String key, Set<String> def) {
            return real != null ? real.getStringSet(key, def) : def;
        }

        @Override public int getInt(String key, int def) {
            return real != null ? real.getInt(key, def) : def;
        }

        @Override public long getLong(String key, long def) {
            return real != null ? real.getLong(key, def) : def;
        }

        @Override public float getFloat(String key, float def) {
            return real != null ? real.getFloat(key, def) : def;
        }

        @Override public boolean contains(String key) {
            return (suppressOverlaps() && OFF.contains(key)) || (real != null && real.contains(key));
        }

        @Override public Editor edit() {
            return real != null ? real.edit() : NO_OP_EDITOR;
        }

        @Override public void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) {
            if (real != null && l != null) real.registerOnSharedPreferenceChangeListener(l);
        }

        @Override public void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) {
            if (real != null && l != null) real.unregisterOnSharedPreferenceChangeListener(l);
        }

        private static final Editor NO_OP_EDITOR = new Editor() {
            @Override public Editor putString(String key, String value) { return this; }
            @Override public Editor putStringSet(String key, Set<String> values) { return this; }
            @Override public Editor putInt(String key, int value) { return this; }
            @Override public Editor putLong(String key, long value) { return this; }
            @Override public Editor putFloat(String key, float value) { return this; }
            @Override public Editor putBoolean(String key, boolean value) { return this; }
            @Override public Editor remove(String key) { return this; }
            @Override public Editor clear() { return this; }
            @Override public boolean commit() { return false; }
            @Override public void apply() { }
        };
    }
}
