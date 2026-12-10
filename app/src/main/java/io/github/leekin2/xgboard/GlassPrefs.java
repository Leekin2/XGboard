package io.github.leekin2.xgboard;

import android.content.SharedPreferences;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/**
 * The glass runtime's settings: XGboard's remote preferences, with the Gboard-HyperMiGlass
 * first-run values standing in for anything the user has not changed.
 */
public final class GlassPrefs implements SharedPreferences {
    static volatile SharedPreferences remote;
    private static final Map<String, Object> DEFAULTS = new HashMap<>();
    static {
        DEFAULTS.put(Prefs.GLASS, true);
        DEFAULTS.put("pref_frosted_glass_transparency_mode", "custom");
        DEFAULTS.put(Prefs.GLASS_OPACITY, 40);
        DEFAULTS.put("pref_frosted_glass_body_alpha", "153");
        DEFAULTS.put("pref_frosted_glass_keytop_alpha", "153");
        DEFAULTS.put("pref_frosted_glass_header_alpha", "153");
        DEFAULTS.put("pref_frosted_glass_key_transparency_mode", "theme");
        DEFAULTS.put("pref_frosted_glass_key_custom_opacity", 20);
        DEFAULTS.put(Prefs.GLASS_BLUR, "20");
        DEFAULTS.put("pref_miglass_match_oem_bottom_color", false);
    }
    private static final GlassPrefs INSTANCE = new GlassPrefs();

    public static SharedPreferences get() { return INSTANCE; }

    private static boolean has(String key) {
        SharedPreferences p = remote;
        try { return p != null && p.contains(key); } catch (Throwable t) { return false; }
    }

    @SuppressWarnings("unchecked")
    private static <T> T fallback(String key, T def) {
        Object v = DEFAULTS.get(key);
        try { return v != null && (def == null || def.getClass().isInstance(v)) ? (T) v : def; }
        catch (Throwable t) { return def; }
    }

    @Override public Map<String, ?> getAll() {
        Map<String, Object> all = new HashMap<>(DEFAULTS);
        SharedPreferences p = remote;
        if (p != null) try { all.putAll(p.getAll()); } catch (Throwable ignored) { }
        return all;
    }
    @Override public String getString(String key, String def) {
        if (has(key)) try { return remote.getString(key, def); } catch (Throwable ignored) { }
        return fallback(key, def);
    }
    @Override public Set<String> getStringSet(String key, Set<String> def) {
        if (has(key)) try { return remote.getStringSet(key, def); } catch (Throwable ignored) { }
        return def;
    }
    @Override public int getInt(String key, int def) {
        if (has(key)) try { return remote.getInt(key, def); } catch (Throwable ignored) { }
        return fallback(key, def);
    }
    @Override public long getLong(String key, long def) {
        if (has(key)) try { return remote.getLong(key, def); } catch (Throwable ignored) { }
        return fallback(key, def);
    }
    @Override public float getFloat(String key, float def) {
        if (has(key)) try { return remote.getFloat(key, def); } catch (Throwable ignored) { }
        return fallback(key, def);
    }
    @Override public boolean getBoolean(String key, boolean def) {
        if (has(key)) try { return remote.getBoolean(key, def); } catch (Throwable ignored) { }
        return fallback(key, def);
    }
    @Override public boolean contains(String key) { return has(key) || DEFAULTS.containsKey(key); }
    @Override public Editor edit() { throw new UnsupportedOperationException("read-only"); }
    @Override public void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) {
        SharedPreferences p = remote;
        if (p != null) try { p.registerOnSharedPreferenceChangeListener(l); } catch (Throwable ignored) { }
    }
    @Override public void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) {
        SharedPreferences p = remote;
        if (p != null) try { p.unregisterOnSharedPreferenceChangeListener(l); } catch (Throwable ignored) { }
    }
}
