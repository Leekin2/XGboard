package io.github.leekin2.xgboard;

import android.content.SharedPreferences;

/** XGboard's own switches (remote preferences group "xgboard"), shared by the hooks and the UI. */
public final class Prefs {
    public static final String GROUP = "xgboard";
    public static final String GLASS = "pref_frosted_glass_enabled";
    public static final String GLASS_OPACITY = "pref_frosted_glass_custom_opacity";
    public static final String GLASS_BLUR = "pref_frosted_glass_blur_radius_px";
    public static final int MAX_GLASS_BLUR = 60;
    public static final String GLASS_THEME = "xgboard_glass_theme";
    public static final String COMPACT_BAR = "xgboard_compact_bar";
    public static final String COMPACT_BAR_DP = "xgboard_compact_bar_dp";
    public static final int MIN_COMPACT_BAR_DP = 30;
    public static final int DEFAULT_COMPACT_BAR_DP = 36;
    public static final int MAX_COMPACT_BAR_DP = 55;
    /** Remove unresizable bottom gap caused by a bottom display cutout (e.g. rotated foldables). */
    public static final String REMOVE_BOTTOM_CUTOUT = "xgboard_remove_bottom_cutout";
    /** Enhanced HyperOS bar functions (see KashiBridge). */
    public static final String KASHI_BAR = "xgboard_kashi_bar";
    public static final String BAR_GLASS = "xgboard_bar_glass";
    public static final String GRAMMAR = "xgboard_flag_grammar";
    public static final String INLINE = "xgboard_flag_inline";
    public static final String KEY_SHAPE = "xgboard_flag_key_shape";
    public static final String TRACKPAD = "xgboard_flag_trackpad";
    public static final String HAPTICS = "xgboard_flag_haptics";
    public static final String CLOSE_SUGGESTIONS = "xgboard_flag_close_suggestions";
    public static final String BT_MIC = "xgboard_flag_bt_mic";
    public static final String AI_WRITING = "xgboard_flag_ai_writing";
    public static final String ADV_VOICE = "xgboard_flag_adv_voice";
    public static final String RAMBLER = "xgboard_flag_rambler";
    public static final String RAMBLER_MINIMIZE = "xgboard_rambler_minimize";
    public static final String RAMBLER_PAUSE = "xgboard_rambler_pause";
    public static final String RAMBLER_VERBATIM = "xgboard_flag_rambler_verbatim";
    public static final String EMOJI_KITCHEN = "xgboard_flag_emoji_kitchen";
    public static final String EMOJI_EXTRAS = "xgboard_flag_emoji_extras";
    public static final String TRANSLATE_UNLIMIT = "xgboard_flag_translate_unlimit";
    /** Gboard's Translate box asks a language model instead of Google Translate. */
    public static final String TRANSLATE_AI = "xgboard_translate_ai";
    public static final String TRANSLATE_AI_KEY = "xgboard_translate_ai_key";
    public static final String TRANSLATE_AI_URL = "xgboard_translate_ai_url";
    public static final String TRANSLATE_AI_MODEL = "xgboard_translate_ai_model";
    /** Optional ✦ quick actions button in Gboard's toolbar. */
    public static final String QUICK_ACTIONS = "xgboard_quick_actions";
    public static final String PIXEL_EXTRAS = "xgboard_flag_pixel_extras";
    public static final String FOLDABLE_SPLIT = "xgboard_flag_foldable_split";
    public static final String SWIPE_DISMISS = "xgboard_swipe_dismiss";
    public static final String SHIFT_DELETE = "xgboard_shift_delete";
    /** Bumped by the "apply glass theme" button. */
    public static final String THEME_REQUEST = "xgboard_theme_request";
    /** Extra space under the keyboard, in dp. */
    public static final String BOTTOM_PADDING = "xgboard_bottom_padding";
    public static final int MAX_BOTTOM_PADDING = 48;
    /** Chinese Pinyin: keep raw letters when pressing a digit or switching to ?123. */
    public static final String PINYIN_DIGIT_RAW = "xgboard_pinyin_digit_raw";
    /** Chinese Pinyin: commit raw letters when tapping the globe key to switch language or IME. */
    public static final String PINYIN_GLOBE_RAW = "xgboard_pinyin_globe_raw";
    /** Maximum clipboard history items (0 = unlimited). */
    public static final String CLIPBOARD_LIMIT = "pref_clipboard_limit";
    public static final int DEFAULT_CLIPBOARD_LIMIT = 30;

    // Visual & motion effects (liquid glass keys, contour glow, spring motion, popups, vector icons)
    public static final String LIQUID_KEYS = "xgboard_liquid_keys";
    public static final String KEY_CONTOUR = "xgboard_key_contour";
    public static final String SPRING_PRESS = "xgboard_spring_press";
    public static final String TOUCH_SPOTLIGHT = "xgboard_touch_spotlight";
    public static final String NEIGHBOR_GLOW = "xgboard_neighbor_glow";
    public static final String GLASS_POPUPS = "xgboard_glass_popups";
    public static final String VECTOR_ICONS = "xgboard_vector_icons";
    public static final String WRITING_TOOLS_GRADIENT = "xgboard_writing_tools_gradient";
    public static final String SPACEBAR_G_LOGO = "xgboard_spacebar_g_logo";
    public static final String SPACEBAR_WAVEFORM = "xgboard_spacebar_waveform";
    public static final String HIDE_SUB_LABELS = "xgboard_hide_sub_labels";
    public static final String RIGHT_ALIGN_TOOLBAR = "xgboard_right_align_toolbar";

    public static final String CONTOUR_INTENSITY = "xgboard_contour_intensity";
    public static final int DEFAULT_CONTOUR_INTENSITY = 80;
    public static final String KEY_CORNER_DP = "xgboard_key_corner_dp";
    public static final int DEFAULT_KEY_CORNER_DP = 11;
    public static final String ENTER_ACCENT_MODE = "xgboard_enter_accent_mode";
    public static final int ENTER_ACCENT_DYNAMIC = 0;
    public static final int ENTER_ACCENT_GLASS = 1;
    public static final int ENTER_ACCENT_BLUE = 2;
    public static final int ENTER_ACCENT_ROSE = 3;
    public static final int ENTER_ACCENT_VIOLET = 4;
    public static final int ENTER_ACCENT_EMERALD = 5;
    public static final int ENTER_ACCENT_AMBER = 6;
    public static final int ENTER_ACCENT_CORAL = 7;
    public static final int ENTER_ACCENT_CYAN = 8;
    public static final int DEFAULT_ENTER_ACCENT_MODE = ENTER_ACCENT_GLASS;
    public static final String SPRING_STRENGTH = "xgboard_spring_strength";
    public static final int SPRING_SUBTLE = 0;
    public static final int SPRING_NORMAL = 1;
    public static final int SPRING_BOUNCY = 2;
    public static final int DEFAULT_SPRING_STRENGTH = SPRING_NORMAL;
    public static final String KEY_FONT_SCALE = "xgboard_key_font_scale";
    public static final int DEFAULT_KEY_FONT_SCALE = 100;

    private Prefs() { }

    private static DeviceCapabilities resolve(DeviceCapabilities caps) {
        return caps != null ? caps : DeviceCapabilities.of(null);
    }

    /** True when the XGboard preference key is supported on the current device. */
    public static boolean isSupported(String key, DeviceCapabilities caps) {
        if (key == null) return false;
        DeviceCapabilities c = resolve(caps);
        if (KASHI_BAR.equals(key)) return c.supportsXiaomiBottomBar;
        if (COMPACT_BAR.equals(key) || COMPACT_BAR_DP.equals(key)) return c.supportsCompactBar;
        if (REMOVE_BOTTOM_CUTOUT.equals(key)) return c.supportsCompactBar;
        if (BAR_GLASS.equals(key)) return c.supportsBarGlass;
        if (CLIPBOARD_LIMIT.equals(key)) return c.supportsXiaomiClipboardPanel;
        if (HAPTICS.equals(key)) return c.supportsHaptics;
        return true;
    }

    /** True when the secondary clipboard engine preference key is supported on the current device. */
    public static boolean isClipSupported(String clipKey, DeviceCapabilities caps) {
        if (clipKey == null) return false;
        DeviceCapabilities c = resolve(caps);
        if ("ime_fullscreen_unlock".equals(clipKey) || "ime_sink_layout".equals(clipKey)) {
            return c.supportsXiaomiBottomBar;
        }
        if (clipKey.startsWith("clipboard_")) {
            return c.supportsXiaomiClipboardPanel;
        }
        return c.supportsXiaomiClipboardPanel || c.supportsCrossDeviceClipboard;
    }

    /** First-run boolean default for an XGboard preference key; always false when unsupported. */
    public static boolean defaultBoolean(String key, DeviceCapabilities caps) {
        if (!isSupported(key, caps)) return false;
        return GLASS.equals(key)
                || BAR_GLASS.equals(key)
                || GLASS_THEME.equals(key)
                || COMPACT_BAR.equals(key)
                || KASHI_BAR.equals(key)
                || AI_WRITING.equals(key)
                || ADV_VOICE.equals(key)
                || RAMBLER.equals(key)
                || EMOJI_KITCHEN.equals(key)
                || LIQUID_KEYS.equals(key)
                || KEY_CONTOUR.equals(key)
                || SPRING_PRESS.equals(key)
                || TOUCH_SPOTLIGHT.equals(key)
                || NEIGHBOR_GLOW.equals(key)
                || GLASS_POPUPS.equals(key)
                || VECTOR_ICONS.equals(key)
                || SPACEBAR_G_LOGO.equals(key);
    }

    /** First-run int default for an XGboard numeric/enum preference key. */
    public static int defaultInt(String key) {
        if (key == null) return 0;
        if (GLASS_OPACITY.equals(key)) return 40;
        if (GLASS_BLUR.equals(key)) return 20;
        if (COMPACT_BAR_DP.equals(key)) return DEFAULT_COMPACT_BAR_DP;
        if (BOTTOM_PADDING.equals(key)) return 0;
        if (CLIPBOARD_LIMIT.equals(key)) return DEFAULT_CLIPBOARD_LIMIT;
        if (CONTOUR_INTENSITY.equals(key)) return DEFAULT_CONTOUR_INTENSITY;
        if (KEY_CORNER_DP.equals(key)) return DEFAULT_KEY_CORNER_DP;
        if (ENTER_ACCENT_MODE.equals(key)) return DEFAULT_ENTER_ACCENT_MODE;
        if (SPRING_STRENGTH.equals(key)) return DEFAULT_SPRING_STRENGTH;
        if (KEY_FONT_SCALE.equals(key)) return DEFAULT_KEY_FONT_SCALE;
        return 0;
    }

    /** Clamped runtime int value for an XGboard numeric/enum preference key, coercing String values safely. */
    public static int effectiveInt(SharedPreferences prefs, String key) {
        int def = defaultInt(key);
        int raw = def;
        if (prefs != null && key != null) {
            try {
                raw = prefs.getInt(key, def);
            } catch (ClassCastException wrongType) {
                try {
                    String s = prefs.getString(key, null);
                    if (s != null) raw = Integer.parseInt(s.trim());
                } catch (Throwable ignored) {
                    raw = def;
                }
            } catch (Throwable ignored) {
                raw = def;
            }
        }
        return clampInt(key, raw);
    }

    private static int clampInt(String key, int value) {
        if (key == null) return value;
        if (GLASS_OPACITY.equals(key)) return clamp(value, 0, 100);
        if (GLASS_BLUR.equals(key)) return clamp(value, 0, MAX_GLASS_BLUR);
        if (COMPACT_BAR_DP.equals(key)) return clamp(value, MIN_COMPACT_BAR_DP, MAX_COMPACT_BAR_DP);
        if (BOTTOM_PADDING.equals(key)) return clamp(value, 0, MAX_BOTTOM_PADDING);
        if (CLIPBOARD_LIMIT.equals(key)) return Math.max(0, value);
        if (THEME_REQUEST.equals(key)) return Math.max(0, value);
        if (CONTOUR_INTENSITY.equals(key)) return clamp(value, 0, 100);
        if (KEY_CORNER_DP.equals(key)) return clamp(value, 4, 24);
        if (ENTER_ACCENT_MODE.equals(key)) {
            return (value >= ENTER_ACCENT_DYNAMIC && value <= ENTER_ACCENT_CYAN)
                    ? value : DEFAULT_ENTER_ACCENT_MODE;
        }
        if (SPRING_STRENGTH.equals(key)) return clamp(value, SPRING_SUBTLE, SPRING_BOUNCY);
        if (KEY_FONT_SCALE.equals(key)) return clamp(value, 80, 130);
        return value;
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    /** First-run boolean default for a secondary clipboard engine key; always false when unsupported. */
    public static boolean defaultClipBoolean(String clipKey, DeviceCapabilities caps) {
        if (!isClipSupported(clipKey, caps)) return false;
        return "ime_fullscreen_unlock".equals(clipKey);
    }

    /**
     * Effective runtime boolean state for an XGboard preference key. Returns false whenever the
     * feature is unsupported on this device, even if a restored backup stored true.
     */
    public static boolean isEffectiveEnabled(
            SharedPreferences prefs, String key, DeviceCapabilities caps) {
        if (!isSupported(key, caps)) return false;
        boolean def = defaultBoolean(key, caps);
        if (prefs == null) return def;
        try {
            return prefs.getBoolean(key, def);
        } catch (Throwable ignored) {
            return def;
        }
    }

    /** True when the slim bottom bar is enabled and shorter than the stock height. */
    public static boolean isSlimBar(SharedPreferences prefs, DeviceCapabilities caps) {
        return isEffectiveEnabled(prefs, COMPACT_BAR, caps)
                && effectiveInt(prefs, COMPACT_BAR_DP) < MAX_COMPACT_BAR_DP;
    }

    /**
     * Effective runtime boolean state for a secondary clipboard engine key. Returns false whenever
     * the feature is unsupported on this device, even if a restored backup stored true.
     */
    public static boolean isEffectiveClipEnabled(
            SharedPreferences prefs, String clipKey, DeviceCapabilities caps) {
        if (!isClipSupported(clipKey, caps)) return false;
        boolean def = defaultClipBoolean(clipKey, caps);
        if (prefs == null) return def;
        try {
            return prefs.getBoolean(clipKey, def);
        } catch (Throwable ignored) {
            return def;
        }
    }
}
