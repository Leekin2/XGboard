package io.github.leekin2.xgboard;

/** XGboard's own switches (remote preferences group "xgboard"), shared by the hooks and the UI. */
public final class Prefs {
    public static final String GROUP = "xgboard";
    public static final String GLASS = "pref_frosted_glass_enabled";
    public static final String GLASS_OPACITY = "pref_frosted_glass_custom_opacity";
    public static final String GLASS_BLUR = "pref_frosted_glass_blur_radius_px";
    public static final String GLASS_THEME = "xgboard_glass_theme";
    public static final String COMPACT_BAR = "xgboard_compact_bar";
    public static final String BAR_GLASS = "xgboard_bar_glass";
    public static final String GRAMMAR = "xgboard_flag_grammar";
    public static final String INLINE = "xgboard_flag_inline";
    public static final String KEY_SHAPE = "xgboard_flag_key_shape";
    public static final String TRACKPAD = "xgboard_flag_trackpad";
    public static final String HAPTICS = "xgboard_flag_haptics";
    public static final String CLOSE_SUGGESTIONS = "xgboard_flag_close_suggestions";
    public static final String BT_MIC = "xgboard_flag_bt_mic";
    public static final String SWIPE_DISMISS = "xgboard_swipe_dismiss";
    public static final String SHIFT_DELETE = "xgboard_shift_delete";
    /** Bumped by the "apply glass theme" button. */
    public static final String THEME_REQUEST = "xgboard_theme_request";
    /** Extra space under the keyboard, in dp. */
    public static final String BOTTOM_PADDING = "xgboard_bottom_padding";

    private Prefs() { }
}
