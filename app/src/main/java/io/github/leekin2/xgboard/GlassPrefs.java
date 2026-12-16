package io.github.leekin2.xgboard;

import android.content.SharedPreferences;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArraySet;

/**
 * The glass runtime's settings: XGboard's remote preferences, with first-run defaults standing in
 * for anything the user has not changed and safe cross-type coercion.
 */
public final class GlassPrefs implements SharedPreferences {
    static volatile SharedPreferences remote;
    private static final CopyOnWriteArraySet<OnSharedPreferenceChangeListener> LISTENERS =
            new CopyOnWriteArraySet<>();
    private static final String KEY_SEAMLESS_NAV = "pref_seamless_nav_bar_enabled";
    private static final Map<String, Object> DEFAULTS = new HashMap<>();
    static {
        DEFAULTS.put(Prefs.GLASS, true);
        DEFAULTS.put(Prefs.BAR_GLASS, true);
        DEFAULTS.put(Prefs.GLASS_THEME, true);
        DEFAULTS.put(Prefs.COMPACT_BAR, true);
        DEFAULTS.put(Prefs.GLASS_OPACITY, 40);
        DEFAULTS.put(Prefs.GLASS_BLUR, "20");
        DEFAULTS.put(Prefs.BOTTOM_PADDING, 0);
        DEFAULTS.put("pref_frosted_glass_transparency_mode", "custom");
        DEFAULTS.put("pref_frosted_glass_body_alpha", "153");
        DEFAULTS.put("pref_frosted_glass_keytop_alpha", "153");
        DEFAULTS.put("pref_frosted_glass_header_alpha", "153");
        DEFAULTS.put("pref_frosted_glass_key_transparency_mode", "theme");
        DEFAULTS.put("pref_frosted_glass_key_custom_opacity", 20);
        DEFAULTS.put("pref_miglass_match_oem_bottom_color", false);
        // Disable legacy glass.dex per-key AGSL shaders & heavy dark tint if fallback ever runs.
        DEFAULTS.put("pref_miuix_glass_key_strength", 0);
        DEFAULTS.put("pref_miuix_glass_shell_strength", 0);
        DEFAULTS.put("pref_miglass_dark_tint_percent", 36);
        DEFAULTS.put("pref_miglass_light_tint_percent", 44);
    }
    private static final GlassPrefs INSTANCE = new GlassPrefs();
    private static final Editor NO_OP_EDITOR = new NoOpEditor();

    public static SharedPreferences get() { return INSTANCE; }

    /** Attaches or updates the backing LSPosed remote preferences and replays pending listeners. */
    public static void attach(SharedPreferences prefs) {
        SharedPreferences prev = remote;
        remote = prefs;
        if (prefs != null && prefs != prev) {
            for (OnSharedPreferenceChangeListener l : LISTENERS) {
                try { prefs.registerOnSharedPreferenceChangeListener(l); } catch (Throwable ignored) { }
            }
        }
    }

    /** True when the remote preferences backend has been attached. */
    public static boolean isAttached() {
        return remote != null;
    }

    private static boolean has(SharedPreferences p, String key) {
        try { return p != null && p.contains(key); } catch (Throwable t) { return false; }
    }

    @SuppressWarnings("unchecked")
    private static <T> T fallback(String key, T def) {
        Object v = DEFAULTS.get(key);
        try { return v != null && (def == null || def.getClass().isInstance(v)) ? (T) v : def; }
        catch (Throwable t) { return def; }
    }

    private static Object rawValue(SharedPreferences p, String key) {
        if (p == null) return null;
        try {
            Map<String, ?> all = p.getAll();
            return all != null ? all.get(key) : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    @Override public Map<String, ?> getAll() {
        Map<String, Object> all = new HashMap<>(DEFAULTS);
        SharedPreferences p = remote;
        if (p != null) {
            try {
                Map<String, ?> remoteAll = p.getAll();
                if (remoteAll != null) all.putAll(remoteAll);
            } catch (Throwable ignored) { }
        }
        all.put(KEY_SEAMLESS_NAV, getBoolean(Prefs.BAR_GLASS, true));
        return all;
    }

    @Override public String getString(String key, String def) {
        SharedPreferences p = remote;
        if (has(p, key)) {
            try { return p.getString(key, def); }
            catch (ClassCastException wrongType) {
                Object raw = rawValue(p, key);
                if (raw != null) return String.valueOf(raw);
            } catch (Throwable ignored) { }
        }
        Object v = DEFAULTS.get(key);
        if (v instanceof String s) return s;
        if (v != null) return String.valueOf(v);
        return def;
    }

    @Override public Set<String> getStringSet(String key, Set<String> def) {
        SharedPreferences p = remote;
        if (has(p, key)) {
            try { return p.getStringSet(key, def); } catch (Throwable ignored) { }
        }
        return def;
    }

    @Override public int getInt(String key, int def) {
        SharedPreferences p = remote;
        if (has(p, key)) {
            try { return p.getInt(key, def); }
            catch (ClassCastException wrongType) {
                Object raw = rawValue(p, key);
                if (raw instanceof Number n) return n.intValue();
                if (raw instanceof String s) {
                    try { return Integer.parseInt(s.trim()); } catch (Throwable ignored) { }
                }
            } catch (Throwable ignored) { }
        }
        Object v = DEFAULTS.get(key);
        if (v instanceof Number n) return n.intValue();
        if (v instanceof String s) {
            try { return Integer.parseInt(s.trim()); } catch (Throwable ignored) { }
        }
        return def;
    }

    @Override public long getLong(String key, long def) {
        SharedPreferences p = remote;
        if (has(p, key)) {
            try { return p.getLong(key, def); }
            catch (ClassCastException wrongType) {
                Object raw = rawValue(p, key);
                if (raw instanceof Number n) return n.longValue();
                if (raw instanceof String s) {
                    try { return Long.parseLong(s.trim()); } catch (Throwable ignored) { }
                }
            } catch (Throwable ignored) { }
        }
        return fallback(key, def);
    }

    @Override public float getFloat(String key, float def) {
        SharedPreferences p = remote;
        if (has(p, key)) {
            try { return p.getFloat(key, def); }
            catch (ClassCastException wrongType) {
                Object raw = rawValue(p, key);
                if (raw instanceof Number n) return n.floatValue();
                if (raw instanceof String s) {
                    try { return Float.parseFloat(s.trim()); } catch (Throwable ignored) { }
                }
            } catch (Throwable ignored) { }
        }
        return fallback(key, def);
    }

    @Override public boolean getBoolean(String key, boolean def) {
        if (KEY_SEAMLESS_NAV.equals(key)) {
            return getBoolean(Prefs.BAR_GLASS, true);
        }
        SharedPreferences p = remote;
        if (has(p, key)) {
            try { return p.getBoolean(key, def); }
            catch (ClassCastException wrongType) {
                Object raw = rawValue(p, key);
                if (raw instanceof Boolean b) return b;
                if (raw instanceof String s) {
                    if ("true".equalsIgnoreCase(s.trim())) return true;
                    if ("false".equalsIgnoreCase(s.trim())) return false;
                }
            } catch (Throwable ignored) { }
        }
        return fallback(key, def);
    }

    @Override public boolean contains(String key) {
        if (KEY_SEAMLESS_NAV.equals(key)) return true;
        return has(remote, key) || DEFAULTS.containsKey(key);
    }

    @Override public Editor edit() { return NO_OP_EDITOR; }

    @Override public void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) {
        if (l == null) return;
        LISTENERS.add(l);
        SharedPreferences p = remote;
        if (p != null) {
            try { p.registerOnSharedPreferenceChangeListener(l); } catch (Throwable ignored) { }
        }
    }

    @Override public void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) {
        if (l == null) return;
        LISTENERS.remove(l);
        SharedPreferences p = remote;
        if (p != null) {
            try { p.unregisterOnSharedPreferenceChangeListener(l); } catch (Throwable ignored) { }
        }
    }

    private static final class NoOpEditor implements Editor {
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
    }
}
