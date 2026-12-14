package io.github.leekin2.xgboard;

import android.content.Context;
import android.content.SharedPreferences;
import android.inputmethodservice.InputMethodService;
import android.util.Log;
import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.Executable;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Runs the HyperOS part of Kashi's KashiImeBar (com.kashi.imebar, used with the author's permission)
 * inside XGboard. Its dex is packed into the APK like the clipboard engine (see build.sh) and talks
 * to XGboard's hooks through the small classic-Xposed stand-in in de.robv.android.xposed.
 *
 * What it brings to the HyperOS keyboard bar:
 * - the bar under any keyboard, Settings' keyboard section unlocked, the phrase provider open,
 * - 13 extra functions for the bar's two buttons (emoji, translate, copy, paste, undo, ...) and the
 *   long-press arc menu, a grid picker for them,
 * - the bar colour sampled from the keyboard, the clipboard panel tinted to match, no gap under
 *   the keys, voice and language buttons that work with Gboard,
 * - clipboard pins and no 20-item / time limit.
 *
 * The clipboard engine's overlapping parts (full-screen unlock, sink layout, limits, pins, panel
 * colour) are switched off while this is on, so the same thing is never done twice.
 */
public final class KashiBridge {
    private static final String TAG = "XGboard";
    private static final String HOOKS = "com.kashi.imebar.KashiPhraseHooks";
    private static volatile XGboardModule module;
    private static volatile boolean compactBar;
    private static volatile Boolean externalBar;

    private KashiBridge() { }

    static boolean enabled(SharedPreferences prefs) {
        try { return prefs == null || prefs.getBoolean(Prefs.KASHI_BAR, true); } catch (Throwable t) { return true; }
    }

    /** Keyboard process: function hooks inside the HyperOS bar code, colour, padding, voice. */
    static void installKeyboard(XGboardModule m, boolean compact) throws Exception {
        module = m;
        compactBar = compact;
        Class<?> hooks = Class.forName(HOOKS);
        Method keyboard = hooks.getDeclaredMethod("hookKeyboard");
        keyboard.setAccessible(true);
        keyboard.invoke(null);
        hideImeNavButtons(hooks);
        ensureArcFunctionsReady();
        m.info("kashi bar: keyboard hooks ready");
    }

    /**
     * On the very first long-press after a reboot or module update, HyperOS has not called
     * InputMethodUtil.initBottomFunctionRes yet, so KashiArc.items() sees an empty list and falls
     * back to the stock 5-icon bar. Hook InputMethodModuleManager.loadDex ->
     * InputMethodBottomManager.addMiuiBottomViewInner & SwitchFunctionLongClickListener.onLongClick
     * (target classes, not our own dex) to pre-initialize InputMethodUtil before the first press.
     */
    private static void ensureArcFunctionsReady() {
        try {
            Class<?> modules = Class.forName("android.inputmethodservice.InputMethodModuleManager");
            Method load = modules.getDeclaredMethod("loadDex", ClassLoader.class, String.class);
            java.util.Set<ClassLoader> done = java.util.Collections.synchronizedSet(
                    java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>()));
            hook(load, chain -> {
                Object res = chain.proceed();
                try {
                    if (chain.getArg(0) instanceof ClassLoader cl && done.add(cl)) {
                        hookTargetArcPreInit(cl);
                        hookTargetClipboardDedupe(cl);
                    }
                } catch (Throwable t) {
                    log("target bar hooks failed: " + t, null);
                }
                return res;
            });
        } catch (Throwable t) {
            log("arc pre-init hook unavailable: " + t, null);
        }
    }

    private static void hookTargetArcPreInit(ClassLoader cl) {
        try {
            Class<?> util = Class.forName("com.miui.inputmethod.InputMethodUtil", false, cl);
            // sBottomValueList is pre-populated in <clinit>, whereas sFunctionTitleList stays null
            // until initBottomFunctionRes() runs (normally on the first stock 5-icon menu open).
            java.lang.reflect.Field titleField = util.getDeclaredField("sFunctionTitleList");
            titleField.setAccessible(true);
            Method initMethod = null;
            for (Method m : util.getDeclaredMethods()) {
                if (m.getName().equals("initBottomFunctionRes") && m.getParameterCount() == 1
                        && Context.class.isAssignableFrom(m.getParameterTypes()[0])) {
                    m.setAccessible(true);
                    initMethod = m;
                    break;
                }
            }
            if (initMethod == null) return;
            final Method init = initMethod;
            Class<?> mgr = Class.forName("com.miui.inputmethod.InputMethodBottomManager", false, cl);
            Method createCtxMethod = null;
            try {
                createCtxMethod = mgr.getDeclaredMethod("createPhraseFollowThemeContext", Context.class);
                createCtxMethod.setAccessible(true);
            } catch (Throwable ignored) { }
            final Method createCtx = createCtxMethod;
            // Pre-initialize as soon as the bottom bar is added, so the very first long-press opens the arc menu.
            for (Method m : mgr.getDeclaredMethods()) {
                if (!m.getName().equals("addMiuiBottomViewInner") && !m.getName().equals("onWindowShown")) continue;
                hook(m, c -> {
                    Object r = c.proceed();
                    try {
                        Object titles = titleField.get(null);
                        if (!(titles instanceof java.util.List<?>) || ((java.util.List<?>) titles).isEmpty()) {
                            Context ctx = null;
                            for (Object a : c.getArgs()) {
                                if (a instanceof Context cx) { ctx = cx; break; }
                                if (a instanceof android.view.View v) { ctx = v.getContext(); break; }
                            }
                            if (ctx == null) {
                                try {
                                    java.lang.reflect.Field f = mgr.getDeclaredField("sLeftLayout");
                                    f.setAccessible(true);
                                    Object v = f.get(null);
                                    if (v instanceof android.view.View view) ctx = view.getContext();
                                } catch (Throwable ignored) { }
                            }
                            if (ctx != null) {
                                Context phraseCtx = null;
                                if (createCtx != null) {
                                    try { phraseCtx = (Context) createCtx.invoke(null, ctx); } catch (Throwable ignored) { }
                                }
                                if (phraseCtx == null) {
                                    phraseCtx = "com.miui.phrase".equals(ctx.getPackageName())
                                            ? ctx
                                            : ctx.createPackageContext("com.miui.phrase", Context.CONTEXT_IGNORE_SECURITY);
                                }
                                init.invoke(null, phraseCtx);
                                Object ready = titleField.get(null);
                                int count = ready instanceof java.util.List<?> list ? list.size() : -1;
                                log("arc pre-init ok: titles=" + count, null);
                            }
                        }
                    } catch (Throwable t) {
                        log("arc pre-init invoke failed: " + t, null);
                    }
                    return r;
                });
            }
        } catch (Throwable t) {
            log("arc target pre-init skipped: " + t, null);
        }
    }

    /**
     * Prevents cross-device cloud clipboard placeholders ("from my PC" with empty content) from
     * duplicating endlessly every time the clipboard panel opens when both engines run together.
     */
    private static void hookTargetClipboardDedupe(ClassLoader cl) {
        try {
            Class<?> clipMgr = Class.forName("com.miui.inputmethod.MiuiClipboardManager", false, cl);
            for (Method m : clipMgr.getDeclaredMethods()) {
                if (!m.getName().equals("addContentListToJsonArray")) continue;
                hook(m, chain -> {
                    Object res = chain.proceed();
                    if (!(res instanceof String json) || json.length() < 3) return res;
                    try {
                        org.json.JSONArray arr = new org.json.JSONArray(json);
                        org.json.JSONArray out = new org.json.JSONArray();
                        java.util.HashSet<String> seen = new java.util.HashSet<>();
                        int emptyCloudCount = 0;
                        for (int i = 0; i < arr.length(); i++) {
                            org.json.JSONObject o = arr.optJSONObject(i);
                            if (o == null) continue;
                            String content = o.optString("content", "");
                            String device = o.optString("deviceId", o.optString("deviceName", ""));
                            String uri = o.optString("uri", o.optString("imageUri", o.optString("filePath", "")));
                            long time = o.optLong("time", 0L);
                            int type = o.optInt("type", 0);
                            boolean empty = content.trim().isEmpty() && uri.trim().isEmpty();
                            if (empty) {
                                String emptyKey = "EMPTY|" + device + "|" + type;
                                if (!seen.add(emptyKey) || emptyCloudCount >= 1) continue;
                                emptyCloudCount++;
                            } else {
                                String key = type + "|" + device + "|" + content + "|" + uri;
                                if (!seen.add(key)) continue;
                                if (time > 0 && !seen.add("T|" + time + "|" + content + "|" + uri)) continue;
                            }
                            out.put(o);
                        }
                        return out.toString();
                    } catch (Throwable ignored) {
                        return res;
                    }
                });
            }
        } catch (Throwable t) {
            log("clipboard target dedupe skipped: " + t, null);
        }
    }

    /** com.miui.phrase: provider accepts the keyboard, unlimited clipboard history. */
    static void installPhrase(XGboardModule m, ClassLoader loader) throws Exception {
        module = m;
        Method phrase = Class.forName(HOOKS).getDeclaredMethod("hookPhraseApp", ClassLoader.class);
        phrase.setAccessible(true);
        phrase.invoke(null, loader);
        m.info("kashi bar: phrase hooks ready");
    }

    /** Settings: keeps the "enhanced keyboard" section (bar button functions) visible. */
    static void installSettings(XGboardModule m, ClassLoader loader) throws Exception {
        module = m;
        Method settings = Class.forName(HOOKS).getDeclaredMethod("hookSettings", ClassLoader.class);
        settings.setAccessible(true);
        settings.invoke(null, loader);
        m.info("kashi bar: settings hooks ready");
    }

    /** With the HyperOS bar in charge, the IME must not draw its own gesture-nav buttons. */
    private static void hideImeNavButtons(Class<?> hooks) {
        try {
            Method hide = InputMethodService.class.getDeclaredMethod("hideImeRenderGesturalNavButtons", String.class);
            Method miui = hooks.getDeclaredMethod("miui", Context.class);
            miui.setAccessible(true);
            hook(hide, chain -> {
                if (chain.getThisObject() instanceof InputMethodService ime
                        && Boolean.TRUE.equals(miui.invoke(null, ime))) {
                    return true;
                }
                return chain.proceed();
            });
        } catch (NoSuchMethodException ignored) {
            // Older Android: nothing to hide.
        } catch (Throwable failure) {
            log("nav buttons: " + failure, failure);
        }
    }

    public static void hook(Executable method, XposedInterface.Hooker hooker) {
        XGboardModule m = module;
        if (m == null) throw new IllegalStateException("XGboard not loaded");
        m.hook(method, hooker);
    }

    public static void log(String text, Throwable failure) {
        XGboardModule m = module;
        if (m != null && failure != null) m.error("kashi bar", failure);
        else if (m != null) m.info(text);
        else Log.i(TAG, text);
    }

    /**
     * Called from Kashi's padding pass: its 6dp top margin for the bar buttons is for the stock
     * 55dp bar. XGboard's slim bar centres the buttons itself; both writing would loop on layout.
     */
    public static boolean iconMargins() { return !compactBar; }

    // Turkish for Kashi's built-in strings (it ships 12 other languages).
    private static final Map<String, String> TR = new HashMap<>();
    static {
        String[][] t = {
                {"Emoji", "Emoji"}, {"Translate", "Çevir"}, {"Hide keyboard", "Klavyeyi gizle"},
                {"Paste", "Yapıştır"}, {"Copy", "Kopyala"}, {"Cut", "Kes"}, {"Select all", "Tümünü seç"},
                {"Undo", "Geri al"}, {"Redo", "Yinele"}, {"Jump to start", "Başa git"},
                {"Jump to end", "Sona git"}, {"Clear text", "Metni temizle"},
                {"Copy / Paste", "Kopyala / Yapıştır"}, {"Pin", "Sabitle"},
                {"Unpin", "Sabitlemeyi kaldır"}, {"Settings", "Ayarlar"},
                {"No voice typing for this keyboard", "Bu klavyede sesle yazma yok"},
                {"Cut all text", "Tüm metin kesildi"}, {"Copied all text", "Tüm metin kopyalandı"},
        };
        for (String[] pair : t) TR.put(pair[0], pair[1]);
    }

    private static boolean turkish(Context context) {
        Locale locale;
        try {
            locale = context.getResources().getConfiguration().getLocales().get(0);
        } catch (Throwable t) {
            locale = Locale.getDefault();
        }
        return "tr".equals(locale.getLanguage());
    }

    /** KashiStr.t: Turkish text, or null for Kashi's own lookup. */
    public static String tr(Context context, String english) {
        if (context == null || english == null || !turkish(context)) return null;
        return TR.get(english);
    }

    /** KashiStr.all: every spelling of a title, so a stale one is removed from the function list. */
    public static String[] all(String english, String[] spellings) {
        String turkish = english == null ? null : TR.get(english);
        if (turkish == null || spellings == null) return spellings;
        for (String s : spellings) if (turkish.equals(s)) return spellings;
        String[] out = java.util.Arrays.copyOf(spellings, spellings.length + 1);
        out[spellings.length] = turkish;
        return out;
    }

    /** True if the standalone com.kashi.imebar package is installed on the device. */
    static boolean externalBarPresent() {
        Boolean cached = externalBar;
        if (cached != null) return cached;
        try {
            Class<?> at = Class.forName("android.app.ActivityThread");
            Object app = at.getMethod("currentApplication").invoke(null);
            if (app instanceof Context ctx) {
                boolean found = false;
                try {
                    ctx.getPackageManager().getPackageInfo("com.kashi.imebar", 0);
                    found = true;
                } catch (Throwable ignored) { }
                externalBar = found;
                return found;
            }
        } catch (Throwable ignored) { }
        return false;
    }

    /**
     * Preferences seen by the clipboard engine: while the built-in or standalone bar is active,
     * the engine's overlapping parts are reported off so they never conflict.
     */
    static SharedPreferences engineView(SharedPreferences real, SharedPreferences xgboard) {
        if (real == null || (!enabled(xgboard) && !externalBarPresent())) return real;
        return new FilteredPrefs(real);
    }

    private static final class FilteredPrefs implements SharedPreferences {
        private static final java.util.Set<String> OFF = java.util.Set.of(
                "ime_fullscreen_unlock", "ime_sink_layout", "clipboard_unlimit_count",
                "clipboard_unlimit_time", "clipboard_pin_entry", "clipboard_panel_color",
                "clipboard_panel_advanced_material");
        private final SharedPreferences real;

        FilteredPrefs(SharedPreferences real) { this.real = real; }

        @Override public boolean getBoolean(String key, boolean def) {
            return !OFF.contains(key) && real.getBoolean(key, def);
        }
        @Override public Map<String, ?> getAll() {
            Map<String, Object> all = new HashMap<>(real.getAll());
            for (String key : OFF) all.put(key, false);
            return all;
        }
        @Override public String getString(String key, String def) { return real.getString(key, def); }
        @Override public java.util.Set<String> getStringSet(String key, java.util.Set<String> def) { return real.getStringSet(key, def); }
        @Override public int getInt(String key, int def) { return real.getInt(key, def); }
        @Override public long getLong(String key, long def) { return real.getLong(key, def); }
        @Override public float getFloat(String key, float def) { return real.getFloat(key, def); }
        @Override public boolean contains(String key) { return OFF.contains(key) || real.contains(key); }
        @Override public Editor edit() { return real.edit(); }
        @Override public void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) { real.registerOnSharedPreferenceChangeListener(l); }
        @Override public void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) { real.unregisterOnSharedPreferenceChangeListener(l); }
    }
}
