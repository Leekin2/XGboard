// Two UI styles: HyperOS style via miuix (Apache-2.0) and Material 3 Expressive.
@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package io.github.leekin2.xgboard

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.res.Configuration
import android.content.res.Resources
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.automirrored.rounded.FormatAlignRight
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.rememberSliderState
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import androidx.core.view.WindowInsetsControllerCompat
import io.github.libxposed.service.XposedService
import io.github.libxposed.service.XposedServiceHelper
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.BasicComponentDefaults
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.DropdownImpl
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.ListPopupColumn
import top.yukonga.miuix.kmp.basic.PopupPositionProvider
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.blur.BlendColorEntry
import top.yukonga.miuix.kmp.blur.BlurColors
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.blur.textureBlur
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.basic.ArrowRight
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.squircle.squircleBackground
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.window.WindowDialog
import top.yukonga.miuix.kmp.window.WindowListPopup
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs
import kotlin.math.roundToInt
import androidx.compose.material3.Icon as MIcon
import androidx.compose.material3.IconButton as MIconButton
import androidx.compose.material3.Scaffold as MScaffold
import androidx.compose.material3.Switch as MSwitch
import androidx.compose.material3.Text as MText
import androidx.compose.material3.TextButton as MTextButton
import top.yukonga.miuix.kmp.basic.Icon as XIcon
import top.yukonga.miuix.kmp.basic.IconButton as XIconButton
import top.yukonga.miuix.kmp.basic.Text as XText
import top.yukonga.miuix.kmp.basic.TextField as XTextField

/** One switch: [group] is the remote preferences group its hook reads; [syncedKeys] writes paired legacy prefs together. */
private data class Toggle(
    val group: String, val key: String,
    val title: Int, val summary: Int, val icon: ImageVector,
    val requires: String? = null,
    val syncedKeys: List<String> = emptyList(),
)

private const val CLIP = ClipFixEngine.GROUP
private const val XG = Prefs.GROUP

private const val SPACEBAR_STYLE_DEFAULT = 0
private const val SPACEBAR_STYLE_G_LOGO = 1
private const val SPACEBAR_STYLE_WAVEFORM = 2

// --- Keyboard bar & clipboard toggles ---
private val T_KASHI_BAR = Toggle(XG, Prefs.KASHI_BAR, R.string.t_kashi_bar, R.string.s_kashi_bar, Icons.Rounded.Keyboard)
private val T_FULLSCREEN = Toggle(CLIP, "ime_fullscreen_unlock", R.string.t_fullscreen, R.string.s_fullscreen, Icons.Rounded.Keyboard)
private val T_SINK = Toggle(CLIP, "ime_sink_layout", R.string.t_sink, R.string.s_sink, Icons.Rounded.KeyboardDoubleArrowDown,
    requires = "ime_fullscreen_unlock")
private val T_COMPACT_BAR = Toggle(XG, Prefs.COMPACT_BAR, R.string.t_compact, R.string.s_compact, Icons.Rounded.VerticalAlignBottom)

private val T_CLIP_UNLIMIT_COUNT = Toggle(CLIP, "clipboard_unlimit_count", R.string.t_unlimit_count, R.string.s_unlimit_count, Icons.Rounded.ContentPaste)
private val T_CLIP_UNLIMIT_TIME = Toggle(CLIP, "clipboard_unlimit_time", R.string.t_unlimit_time, R.string.s_unlimit_time, Icons.Rounded.Timer)
private val T_CLIP_PANEL_COLOR = Toggle(CLIP, "clipboard_panel_color", R.string.t_panel_color, R.string.s_panel_color, Icons.Rounded.Palette)
private val T_CLIP_SOFT_GLASS = Toggle(CLIP, "clipboard_panel_advanced_material", R.string.t_soft_glass, R.string.s_soft_glass, Icons.Rounded.Layers,
    requires = "clipboard_panel_color")
private val T_CLIP_PIN = Toggle(CLIP, "clipboard_pin_entry", R.string.t_pin, R.string.s_pin, Icons.Rounded.PushPin)
private val T_CLIP_GROUPS = Toggle(CLIP, "clipboard_group_filter", R.string.t_groups, R.string.s_groups, Icons.Rounded.Folder)
private val T_CLIP_GROUP_REMEMBER = Toggle(CLIP, "clipboard_group_remember", R.string.t_group_remember, R.string.s_group_remember, Icons.Rounded.History,
    requires = "clipboard_group_filter")

// --- Glass & visual toggles ---
private val T_GLASS = Toggle(XG, Prefs.GLASS, R.string.t_glass, R.string.s_glass, Icons.Rounded.BlurOn)
private val T_BAR_GLASS = Toggle(XG, Prefs.BAR_GLASS, R.string.t_bar_glass, R.string.s_bar_glass, Icons.Rounded.VerticalAlignBottom,
    requires = Prefs.GLASS)
private val T_GLASS_THEME = Toggle(XG, Prefs.GLASS_THEME, R.string.t_glass_theme, R.string.s_glass_theme, Icons.Rounded.Style)
private val T_LIQUID_KEYS = Toggle(XG, Prefs.LIQUID_KEYS, R.string.t_liquid_keys, R.string.s_liquid_keys, Icons.Rounded.GridView)
private val T_KEY_CONTOUR = Toggle(XG, Prefs.KEY_CONTOUR, R.string.t_key_contour, R.string.s_key_contour, Icons.Rounded.Flare,
    requires = Prefs.LIQUID_KEYS)
private val T_GLASS_POPUPS = Toggle(XG, Prefs.GLASS_POPUPS, R.string.t_glass_popups, R.string.s_glass_popups, Icons.Rounded.ChatBubbleOutline)

private val T_SPRING_PRESS = Toggle(XG, Prefs.SPRING_PRESS, R.string.t_spring_press, R.string.s_spring_press, Icons.Rounded.TouchApp)
private val T_TOUCH_GLOW = Toggle(XG, Prefs.TOUCH_SPOTLIGHT, R.string.t_touch_glow, R.string.s_touch_glow, Icons.Rounded.LightMode,
    requires = Prefs.LIQUID_KEYS, syncedKeys = listOf(Prefs.NEIGHBOR_GLOW))

private val T_VECTOR_ICONS = Toggle(XG, Prefs.VECTOR_ICONS, R.string.t_vector_icons, R.string.s_vector_icons, Icons.Rounded.AutoFixHigh)
private val T_WT_GRADIENT = Toggle(XG, Prefs.WRITING_TOOLS_GRADIENT, R.string.t_wt_gradient, R.string.s_wt_gradient, Icons.Rounded.AutoAwesome,
    requires = Prefs.VECTOR_ICONS)
private val T_HIDE_SUB_LABELS = Toggle(XG, Prefs.HIDE_SUB_LABELS, R.string.t_hide_sub_labels, R.string.s_hide_sub_labels, Icons.Rounded.VisibilityOff)
private val T_RIGHT_TOOLBAR = Toggle(XG, Prefs.RIGHT_ALIGN_TOOLBAR, R.string.t_right_toolbar, R.string.s_right_toolbar, Icons.AutoMirrored.Rounded.FormatAlignRight)

// --- Gboard feature toggles ---
private val T_AI_WRITING = Toggle(XG, Prefs.AI_WRITING, R.string.t_ai_writing, R.string.s_ai_writing, Icons.Rounded.AutoAwesome)
private val T_GRAMMAR = Toggle(XG, Prefs.GRAMMAR, R.string.t_grammar, R.string.s_grammar, Icons.Rounded.Spellcheck)
private val T_INLINE = Toggle(XG, Prefs.INLINE, R.string.t_inline, R.string.s_inline, Icons.Rounded.AutoAwesome)
private val T_TRANSLATE_AI = Toggle(XG, Prefs.TRANSLATE_AI, R.string.t_translate_ai, R.string.s_translate_ai, Icons.Rounded.Psychology)
private val T_QUICK_ACTIONS = Toggle(XG, Prefs.QUICK_ACTIONS, R.string.t_quick_actions, R.string.s_quick_actions, Icons.Rounded.AutoFixHigh)
private val T_TRANSLATE_UNLIMIT = Toggle(XG, Prefs.TRANSLATE_UNLIMIT, R.string.t_translate_unlimit, R.string.s_translate_unlimit, Icons.Rounded.Translate)

private val T_ADV_VOICE = Toggle(XG, Prefs.ADV_VOICE, R.string.t_adv_voice, R.string.s_adv_voice, Icons.Rounded.Mic)
private val T_RAMBLER = Toggle(XG, Prefs.RAMBLER, R.string.t_rambler, R.string.s_rambler, Icons.Rounded.GraphicEq)
private val T_RAMBLER_MINIMIZE = Toggle(XG, Prefs.RAMBLER_MINIMIZE, R.string.t_rambler_minimize, R.string.s_rambler_minimize, Icons.Rounded.UnfoldLess,
    requires = Prefs.RAMBLER)
private val T_RAMBLER_PAUSE = Toggle(XG, Prefs.RAMBLER_PAUSE, R.string.t_rambler_pause, R.string.s_rambler_pause, Icons.Rounded.PauseCircle,
    requires = Prefs.RAMBLER)
private val T_RAMBLER_VERBATIM = Toggle(XG, Prefs.RAMBLER_VERBATIM, R.string.t_rambler_verbatim, R.string.s_rambler_verbatim, Icons.Rounded.RecordVoiceOver,
    requires = Prefs.RAMBLER)
private val T_BT_MIC = Toggle(XG, Prefs.BT_MIC, R.string.t_bt_mic, R.string.s_bt_mic, Icons.Rounded.BluetoothAudio)

private val T_EMOJI_KITCHEN = Toggle(XG, Prefs.EMOJI_KITCHEN, R.string.t_emoji_kitchen, R.string.s_emoji_kitchen, Icons.Rounded.EmojiEmotions)
private val T_EMOJI_EXTRAS = Toggle(XG, Prefs.EMOJI_EXTRAS, R.string.t_emoji_extras, R.string.s_emoji_extras, Icons.Rounded.AddReaction)

private val T_SWIPE_DISMISS = Toggle(XG, Prefs.SWIPE_DISMISS, R.string.t_swipe_dismiss, R.string.s_swipe_dismiss, Icons.Rounded.SwipeDown)
private val T_SHIFT_DELETE = Toggle(XG, Prefs.SHIFT_DELETE, R.string.t_shift_delete, R.string.s_shift_delete, Icons.AutoMirrored.Rounded.Backspace)
private val T_TRACKPAD = Toggle(XG, Prefs.TRACKPAD, R.string.t_trackpad, R.string.s_trackpad, Icons.Rounded.PanTool)

private val T_HAPTICS = Toggle(XG, Prefs.HAPTICS, R.string.t_haptics, R.string.s_haptics, Icons.Rounded.Vibration)
private val T_KEY_SHAPE = Toggle(XG, Prefs.KEY_SHAPE, R.string.t_key_shape, R.string.s_key_shape, Icons.Rounded.RoundedCorner)
private val T_CLOSE_SUGGESTIONS = Toggle(XG, Prefs.CLOSE_SUGGESTIONS, R.string.t_close_suggestions, R.string.s_close_suggestions, Icons.Rounded.Close)
private val T_PIXEL_EXTRAS = Toggle(XG, Prefs.PIXEL_EXTRAS, R.string.t_pixel_extras, R.string.s_pixel_extras, Icons.Rounded.Tune)
private val T_FOLDABLE_SPLIT = Toggle(XG, Prefs.FOLDABLE_SPLIT, R.string.t_foldable_split, R.string.s_foldable_split, Icons.Rounded.DevicesFold)
private val T_REMOVE_BOTTOM_CUTOUT = Toggle(XG, Prefs.REMOVE_BOTTOM_CUTOUT, R.string.t_remove_bottom_cutout, R.string.s_remove_bottom_cutout, Icons.Rounded.Fullscreen)
private val T_PINYIN_DIGIT = Toggle(XG, Prefs.PINYIN_DIGIT_RAW, R.string.t_pinyin_digit, R.string.s_pinyin_digit, Icons.Rounded.Dialpad)
private val T_PINYIN_GLOBE = Toggle(XG, Prefs.PINYIN_GLOBE_RAW, R.string.t_pinyin_globe, R.string.s_pinyin_globe, Icons.Rounded.Language)

private val SEC_MOTION_ITEMS = listOf(T_SPRING_PRESS, T_TOUCH_GLOW)
private val SEC_ICONS_LAYOUT_ITEMS = listOf(T_VECTOR_ICONS, T_WT_GRADIENT, T_HIDE_SUB_LABELS, T_RIGHT_TOOLBAR)
private val SEC_CLIPBOARD_ITEMS = listOf(
    T_CLIP_UNLIMIT_COUNT, T_CLIP_UNLIMIT_TIME, T_CLIP_PANEL_COLOR, T_CLIP_SOFT_GLASS,
    T_CLIP_PIN, T_CLIP_GROUPS, T_CLIP_GROUP_REMEMBER,
)
private val SEC_WRITING_ITEMS = listOf(T_AI_WRITING, T_GRAMMAR, T_INLINE, T_TRANSLATE_AI, T_QUICK_ACTIONS, T_TRANSLATE_UNLIMIT)
private val SEC_VOICE_ITEMS = listOf(T_ADV_VOICE, T_RAMBLER, T_RAMBLER_MINIMIZE, T_RAMBLER_PAUSE, T_RAMBLER_VERBATIM, T_BT_MIC)
private val SEC_EMOJI_ITEMS = listOf(T_EMOJI_KITCHEN, T_EMOJI_EXTRAS)
private val SEC_GESTURES_ITEMS = listOf(T_SWIPE_DISMISS, T_SHIFT_DELETE, T_TRACKPAD)
private val SEC_MORE_GBOARD_ITEMS = listOf(T_HAPTICS, T_KEY_SHAPE, T_CLOSE_SUGGESTIONS, T_PIXEL_EXTRAS, T_FOLDABLE_SPLIT, T_REMOVE_BOTTOM_CUTOUT, T_PINYIN_DIGIT, T_PINYIN_GLOBE)

private val CLIPBOARD_LIMITS = listOf(20, 30, 50, 100, 200, 0)

private data class ChoiceOption(val value: Int, val labelRes: Int, val swatch: Color? = null)

private val ENTER_ACCENT_OPTIONS = listOf(
    ChoiceOption(Prefs.ENTER_ACCENT_GLASS, R.string.enter_accent_glass),
    ChoiceOption(Prefs.ENTER_ACCENT_CYAN, R.string.enter_accent_cyan, Color(0xFF0098CA)),
    ChoiceOption(Prefs.ENTER_ACCENT_DYNAMIC, R.string.enter_accent_dynamic),
    ChoiceOption(Prefs.ENTER_ACCENT_BLUE, R.string.enter_accent_blue, Color(0xFF0080FF)),
    ChoiceOption(Prefs.ENTER_ACCENT_ROSE, R.string.enter_accent_rose, Color(0xFFFF2E93)),
    ChoiceOption(Prefs.ENTER_ACCENT_VIOLET, R.string.enter_accent_violet, Color(0xFF8B5CF6)),
    ChoiceOption(Prefs.ENTER_ACCENT_EMERALD, R.string.enter_accent_emerald, Color(0xFF00C27A)),
    ChoiceOption(Prefs.ENTER_ACCENT_AMBER, R.string.enter_accent_amber, Color(0xFFFF9800)),
    ChoiceOption(Prefs.ENTER_ACCENT_CORAL, R.string.enter_accent_coral, Color(0xFFFF453A)),
)

private val SPACEBAR_STYLE_OPTIONS = listOf(
    ChoiceOption(SPACEBAR_STYLE_G_LOGO, R.string.spacebar_style_g_logo),
    ChoiceOption(SPACEBAR_STYLE_DEFAULT, R.string.spacebar_style_default),
    ChoiceOption(SPACEBAR_STYLE_WAVEFORM, R.string.spacebar_style_waveform),
)

private val SPRING_STRENGTH_OPTIONS = listOf(
    ChoiceOption(Prefs.SPRING_SUBTLE, R.string.spring_subtle),
    ChoiceOption(Prefs.SPRING_NORMAL, R.string.spring_normal),
    ChoiceOption(Prefs.SPRING_BOUNCY, R.string.spring_bouncy),
)

/** Keeps the address on its two lines: with a large system font the letters shrink instead of wrapping. */
private fun addressSize(max: TextUnit) = TextAutoSize.StepBased(minFontSize = 4.sp, maxFontSize = max, stepSize = 0.5.sp)

/** Supported app languages; the first launch picks the system language, else English. */
private enum class AppLanguage(val code: String, val label: String) {
    TR("tr", "Türkçe"), EN("en", "English"), RU("ru", "Русский"), ES("es", "Español"), ZH("zh", "简体中文");

    companion object {
        fun of(code: String?) = entries.firstOrNull { it.code == code }
        fun forSystem() = of(java.util.Locale.getDefault().language) ?: EN
    }
}

private val ALL = listOf(
    T_KASHI_BAR, T_FULLSCREEN, T_SINK, T_COMPACT_BAR,
    T_GLASS, T_BAR_GLASS, T_GLASS_THEME, T_LIQUID_KEYS, T_KEY_CONTOUR, T_GLASS_POPUPS,
) + SEC_MOTION_ITEMS + SEC_ICONS_LAYOUT_ITEMS + SEC_CLIPBOARD_ITEMS +
    SEC_WRITING_ITEMS + SEC_VOICE_ITEMS + SEC_EMOJI_ITEMS + SEC_GESTURES_ITEMS + SEC_MORE_GBOARD_ITEMS

/** Clipboard-engine switches the advanced keyboard bar already covers; hidden while it is on. */
private val COVERED_BY_BAR = setOf("ime_fullscreen_unlock", "clipboard_unlimit_count", "clipboard_unlimit_time",
    "clipboard_panel_color", "clipboard_pin_entry")

/** Appearance settings: HyperOS style, theme (system/light/dark), wallpaper colors, frosted bars. */
private data class Look(val hyper: Boolean = true, val theme: Int = 0, val monet: Boolean = true, val blur: Boolean = true)

private data class WritingToolsDeps(val hasAiCore: Boolean, val hasGboardBeta: Boolean) {
    val ready get() = hasAiCore && hasGboardBeta
}

/**
 * The LSPosed service for the whole process. XposedServiceHelper hands its binder to the first
 * listener only, so registering again from a recreated activity would never hear back.
 */
private object ModuleService {
    @Volatile var current: XposedService? = null
        private set
    val io = Executors.newSingleThreadExecutor()
    val suBusy = AtomicBoolean(false)
    private val listeners = java.util.concurrent.CopyOnWriteArrayList<(XposedService?) -> Unit>()
    private var registered = false

    @Synchronized
    fun observe(listener: (XposedService?) -> Unit): () -> Unit {
        val notified = AtomicBoolean(false)
        val wrapped: (XposedService?) -> Unit = { value ->
            notified.set(true)
            listener(value)
        }
        listeners += wrapped
        if (!registered) {
            registered = true
            XposedServiceHelper.registerListener(object : XposedServiceHelper.OnServiceListener {
                override fun onServiceBind(value: XposedService) {
                    val snapshot = synchronized(this@ModuleService) {
                        current = value
                        listeners.toList()
                    }
                    snapshot.forEach { it(value) }
                }
                override fun onServiceDied(value: XposedService) {
                    val snapshot = synchronized(this@ModuleService) {
                        if (current === value) {
                            current = null
                            listeners.toList()
                        } else {
                            emptyList()
                        }
                    }
                    snapshot.forEach { it(null) }
                }
            })
        }
        val cur = current
        if (cur != null && notified.compareAndSet(false, true)) {
            listener(cur)
        }
        return { listeners -= wrapped }
    }
}

class MainActivity : ComponentActivity() {
    private var stopObserving: (() -> Unit)? = null
    private var service by mutableStateOf<XposedService?>(null)
    private var prefsReady by mutableStateOf(false)
    private var prefsLoaded by mutableStateOf(false)
    private var apiVersion by mutableIntStateOf(0)
    private var confirmReboot by mutableStateOf(false)
    /** Shown only with [prefsLoaded]: after a rotation the fields would otherwise start empty and Save would erase the key. */
    private var showTranslateKeyDialog by mutableStateOf(false)
    private var translateDialogSession by mutableIntStateOf(0)
    private var look by mutableStateOf(Look())
    private var caps by mutableStateOf(DeviceCapabilities.of(null))
    private var wtDeps by mutableStateOf(WritingToolsDeps(true, true))
    private var wtDismissed by mutableStateOf(false)
    private val values = mutableStateMapOf<String, Any>()
    private val committedValues = HashMap<String, Any>()
    private val writeSeq = ConcurrentHashMap<String, Long>()
    private val seqGen = AtomicLong(0L)
    private var language by mutableStateOf(AppLanguage.EN)
    private var res by mutableStateOf<Resources?>(null)
    private val ui by lazy { getSharedPreferences("xgboard_ui", Context.MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState != null) {
            showTranslateKeyDialog = savedInstanceState.getBoolean("translate_key_dialog", false)
            translateDialogSession = savedInstanceState.getInt("translate_key_session", 0)
        } else if (intent?.getBooleanExtra("open_translate_key", false) == true) {
            openTranslateKeyDialog()
        }
        caps = DeviceCapabilities.refresh(this)
        look = Look(ui.getBoolean("hyper_style", true), ui.getInt("look_theme", 0),
            ui.getBoolean("look_monet", true), ui.getBoolean("look_blur", true))
        wtDismissed = ui.getBoolean("wt_warning_dismissed", false)
        useLanguage(AppLanguage.of(ui.getString("language", null)) ?: AppLanguage.forSystem())
        wtDeps = checkWritingToolsDeps(this)
        stopObserving = ModuleService.observe { value -> onServiceChanged(value) }
        setContent {
            var tab by rememberSaveable { mutableIntStateOf(0) }
            var donateOpen by rememberSaveable { mutableStateOf(false) }
            Theme(look) {
                Box(Modifier.fillMaxSize()) {
                    Box(if (donateOpen) Modifier.fillMaxSize().clearAndSetSemantics {} else Modifier.fillMaxSize()) {
                        if (look.hyper) MiuixScreen(tab, { tab = it }) { donateOpen = true }
                        else MaterialScreen(tab, { tab = it }) { donateOpen = true }
                    }
                    SubPage(donateOpen, { donateOpen = false }) {
                        if (look.hyper) XSubPage(s(R.string.g_donate), { donateOpen = false }) { XDonate() }
                        else MSubPage(s(R.string.g_donate), { donateOpen = false }) { MDonate() }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra("open_translate_key", false)) {
            openTranslateKeyDialog()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean("translate_key_dialog", showTranslateKeyDialog)
        outState.putInt("translate_key_session", translateDialogSession)
    }

    override fun onResume() {
        super.onResume()
        caps = DeviceCapabilities.refresh(this)
        wtDeps = checkWritingToolsDeps(this)
    }

    override fun onDestroy() {
        stopObserving?.invoke()
        super.onDestroy()
    }

    private fun applyLook(value: Look) {
        look = value
        ui.edit().putBoolean("hyper_style", value.hyper).putInt("look_theme", value.theme)
            .putBoolean("look_monet", value.monet).putBoolean("look_blur", value.blur).apply()
    }

    /** Resolves resources for the chosen app language independently of the system locale. */
    private fun useLanguage(value: AppLanguage) {
        language = value
        res = createConfigurationContext(Configuration(resources.configuration).apply {
            setLocale(Locale.forLanguageTag(value.code)) }).resources
    }

    private fun chooseLanguage(value: AppLanguage) {
        ui.edit().putString("language", value.code).apply()
        useLanguage(value)
    }

    private fun s(id: Int, vararg args: Any): String = (res ?: resources).getString(id, *args)

    private fun onServiceChanged(value: XposedService?) {
        runOnUiThread {
            if (isDestroyed) return@runOnUiThread
            service = value
            if (value == null) {
                prefsReady = false
                prefsLoaded = false
                apiVersion = 0
            }
        }
        if (value != null) load(value)
    }

    private fun load(value: XposedService) {
        val loadSeq = seqGen.get()
        ModuleService.io.execute {
            val xg = runCatching { value.getRemotePreferences(XG) }.getOrNull()
            if (xg == null) {
                runOnUiThread {
                    if (!isDestroyed && service === value) {
                        prefsReady = false
                        prefsLoaded = true
                        apiVersion = 0
                    }
                }
                return@execute
            }
            val currentCaps = caps
            val api = runCatching { value.apiVersion }.getOrDefault(0)
            val loaded = HashMap<String, Any>(ALL.size + 12)
            val groups = HashMap<String, SharedPreferences?>()
            val repairs = HashMap<String, MutableMap<String, Boolean>>()
            groups[XG] = xg
            for (t in ALL) {
                val p = groups.getOrPut(t.group) { runCatching { value.getRemotePreferences(t.group) }.getOrNull() }
                if (!isSupported(t, currentCaps)) {
                    loaded[id(t.group, t.key)] = false
                    if (p != null) {
                        for (k in listOf(t.key) + t.syncedKeys) {
                            val stored = runCatching {
                                if (p.contains(k)) p.getBoolean(k, false) else null
                            }.getOrNull()
                            if (stored != false) {
                                repairs.getOrPut(t.group) { HashMap() }[k] = false
                            }
                        }
                    }
                } else {
                    val def = defaultFor(t, currentCaps)
                    val primaryVal = if (p == null) def
                        else runCatching { p.getBoolean(t.key, def) }.getOrDefault(def)
                    var effective = primaryVal
                    var needsSync = false
                    for (sk in t.syncedKeys) {
                        val sDef = if (t.group == XG) Prefs.defaultBoolean(sk, currentCaps)
                            else Prefs.defaultClipBoolean(sk, currentCaps)
                        val sVal = if (p == null) sDef
                            else runCatching { p.getBoolean(sk, sDef) }.getOrDefault(sDef)
                        if (sVal) effective = true
                        if (sVal != primaryVal) needsSync = true
                    }
                    if (p != null && t.syncedKeys.isNotEmpty() && needsSync) {
                        val groupMap = repairs.getOrPut(t.group) { HashMap() }
                        groupMap[t.key] = effective
                        for (sk in t.syncedKeys) groupMap[sk] = effective
                    }
                    loaded[id(t.group, t.key)] = effective
                }
            }
            val gLogoDef = Prefs.defaultBoolean(Prefs.SPACEBAR_G_LOGO, currentCaps)
            val waveDef = Prefs.defaultBoolean(Prefs.SPACEBAR_WAVEFORM, currentCaps)
            val waveVal = runCatching { xg.getBoolean(Prefs.SPACEBAR_WAVEFORM, waveDef) }.getOrDefault(waveDef)
            var gLogoVal = runCatching { xg.getBoolean(Prefs.SPACEBAR_G_LOGO, gLogoDef) }.getOrDefault(gLogoDef)
            if (waveVal && gLogoVal) {
                gLogoVal = false
                repairs.getOrPut(XG) { HashMap() }[Prefs.SPACEBAR_G_LOGO] = false
            }
            loaded[id(XG, Prefs.SPACEBAR_WAVEFORM)] = waveVal
            loaded[id(XG, Prefs.SPACEBAR_G_LOGO)] = gLogoVal
            for ((group, keyValues) in repairs) {
                val p = groups[group] ?: continue
                runCatching {
                    val editor = p.edit()
                    for ((k, v) in keyValues) editor.putBoolean(k, v)
                    editor.commit()
                }
            }
            loaded[id(XG, Prefs.GLASS_OPACITY)] = Prefs.effectiveInt(xg, Prefs.GLASS_OPACITY)
            loaded[id(XG, Prefs.GLASS_BLUR)] = Prefs.effectiveInt(xg, Prefs.GLASS_BLUR)
            loaded[id(XG, Prefs.COMPACT_BAR_DP)] = Prefs.effectiveInt(xg, Prefs.COMPACT_BAR_DP)
            loaded[id(XG, Prefs.BOTTOM_PADDING)] = Prefs.effectiveInt(xg, Prefs.BOTTOM_PADDING)
            loaded[id(XG, Prefs.CLIPBOARD_LIMIT)] = Prefs.effectiveInt(xg, Prefs.CLIPBOARD_LIMIT)
            loaded[id(XG, Prefs.THEME_REQUEST)] = Prefs.effectiveInt(xg, Prefs.THEME_REQUEST)
            loaded[id(XG, Prefs.CONTOUR_INTENSITY)] = Prefs.effectiveInt(xg, Prefs.CONTOUR_INTENSITY)
            loaded[id(XG, Prefs.KEY_CORNER_DP)] = Prefs.effectiveInt(xg, Prefs.KEY_CORNER_DP)
            loaded[id(XG, Prefs.ENTER_ACCENT_MODE)] = Prefs.effectiveInt(xg, Prefs.ENTER_ACCENT_MODE)
            loaded[id(XG, Prefs.SPRING_STRENGTH)] = Prefs.effectiveInt(xg, Prefs.SPRING_STRENGTH)
            loaded[id(XG, Prefs.KEY_FONT_SCALE)] = Prefs.effectiveInt(xg, Prefs.KEY_FONT_SCALE)
            loaded[id(XG, Prefs.TRANSLATE_AI_KEY)] = runCatching { xg.getString(Prefs.TRANSLATE_AI_KEY, "") }.getOrNull().orEmpty()
            loaded[id(XG, Prefs.TRANSLATE_AI_URL)] = runCatching { xg.getString(Prefs.TRANSLATE_AI_URL, "") }.getOrNull().orEmpty()
            loaded[id(XG, Prefs.TRANSLATE_AI_MODEL)] = runCatching { xg.getString(Prefs.TRANSLATE_AI_MODEL, "") }.getOrNull().orEmpty()
            runOnUiThread {
                if (isDestroyed || service !== value) return@runOnUiThread
                for ((k, v) in loaded) {
                    if ((writeSeq[k] ?: 0L) <= loadSeq) {
                        values[k] = v
                        committedValues[k] = v
                    }
                }
                apiVersion = api
                prefsReady = true
                prefsLoaded = true
            }
        }
    }

    private fun id(group: String, key: String) = "$group/$key"
    private fun isSupported(t: Toggle, c: DeviceCapabilities = caps): Boolean =
        if (t.group == XG) Prefs.isSupported(t.key, c) else Prefs.isClipSupported(t.key, c)
    private fun defaultFor(t: Toggle, c: DeviceCapabilities = caps): Boolean =
        if (t.group == XG) Prefs.defaultBoolean(t.key, c) else Prefs.defaultClipBoolean(t.key, c)
    private fun bool(t: Toggle): Boolean =
        if (!isSupported(t)) false else (values[id(t.group, t.key)] as? Boolean ?: defaultFor(t))
    private fun barOn() = bool(T_KASHI_BAR)
    private fun aiWritingOn() = bool(T_AI_WRITING)
    private fun sectionSummary(items: List<Toggle>): String {
        val visible = items.filter { !hidden(it) && isSupported(it) }
        if (visible.isEmpty()) return if (caps.isTablet) s(R.string.unsupported_on_tablet) else s(R.string.unsupported_on_device)
        if (!connected) return s(R.string.options)
        val active = visible.count { bool(it) && parentOn(it) }
        return s(R.string.section_active_count, active, visible.size)
    }
    private fun clipboardSectionSummary(): String {
        if (!connected) return s(R.string.options)
        if (barOn()) {
            val lim = "${s(R.string.clipboard_limit_title)}: ${clipboardLimitLabel(clipboardLimit())}"
            return if (bool(T_CLIP_GROUPS)) "$lim · ${s(R.string.t_groups)}" else lim
        }
        return sectionSummary(SEC_CLIPBOARD_ITEMS)
    }
    private fun spacebarStyle(): Int {
        val wave = values[id(XG, Prefs.SPACEBAR_WAVEFORM)] as? Boolean
            ?: Prefs.defaultBoolean(Prefs.SPACEBAR_WAVEFORM, caps)
        val gLogo = values[id(XG, Prefs.SPACEBAR_G_LOGO)] as? Boolean
            ?: Prefs.defaultBoolean(Prefs.SPACEBAR_G_LOGO, caps)
        return when {
            wave -> SPACEBAR_STYLE_WAVEFORM
            gLogo -> SPACEBAR_STYLE_G_LOGO
            else -> SPACEBAR_STYLE_DEFAULT
        }
    }
    private fun setSpacebarStyle(mode: Int) {
        val svc = service
        if (svc == null || !prefsReady) return toast(s(R.string.no_lsposed))
        val gKey = id(XG, Prefs.SPACEBAR_G_LOGO)
        val wKey = id(XG, Prefs.SPACEBAR_WAVEFORM)
        val seqG = nextSeq(gKey)
        val seqW = nextSeq(wKey)
        val nextG = mode == SPACEBAR_STYLE_G_LOGO
        val nextW = mode == SPACEBAR_STYLE_WAVEFORM
        values[gKey] = nextG
        values[wKey] = nextW
        ModuleService.io.execute {
            val ok = runCatching {
                svc.getRemotePreferences(XG).edit()
                    .putBoolean(Prefs.SPACEBAR_G_LOGO, nextG)
                    .putBoolean(Prefs.SPACEBAR_WAVEFORM, nextW)
                    .commit()
            }.getOrDefault(false)
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                if (ok) {
                    committedValues[gKey] = nextG
                    committedValues[wKey] = nextW
                } else {
                    if (writeSeq[gKey] == seqG) {
                        val cG = committedValues[gKey]
                        if (cG != null) values[gKey] = cG else values.remove(gKey)
                    }
                    if (writeSeq[wKey] == seqW) {
                        val cW = committedValues[wKey]
                        if (cW != null) values[wKey] = cW else values.remove(wKey)
                    }
                    toast(s(R.string.no_lsposed))
                }
            }
        }
    }
    private fun showWtWarning() = connected && prefsLoaded && aiWritingOn() && !wtDeps.ready && !wtDismissed
    private fun dismissWtWarning() {
        wtDismissed = true
        ui.edit().putBoolean("wt_warning_dismissed", true).apply()
    }
    private fun hidden(t: Toggle): Boolean {
        if (t.key in COVERED_BY_BAR || t.requires in COVERED_BY_BAR) {
            if (barOn() || !isSupported(t)) return true
        }
        if (t.group == CLIP && !isSupported(t)) return true
        if (t.key == Prefs.REMOVE_BOTTOM_CUTOUT && !isSupported(t)) return true
        return false
    }
    private fun summaryFor(t: Toggle): String {
        if (isSupported(t)) return s(t.summary)
        return when {
            t.key == Prefs.HAPTICS && !caps.hasVibrator -> s(R.string.unsupported_no_vibrator)
            caps.isTablet -> s(R.string.unsupported_on_tablet)
            else -> s(R.string.unsupported_on_device)
        }
    }

    private fun checkWritingToolsDeps(context: Context): WritingToolsDeps {
        val pm = context.packageManager
        val hasAiCore = runCatching {
            pm.getPackageInfo("com.google.android.aicore", 0).applicationInfo?.enabled == true
        }.getOrDefault(false)
        val hasGboardBeta = runCatching {
            val info = pm.getPackageInfo("com.google.android.inputmethod.latin", 0)
            info.applicationInfo?.enabled == true &&
                info.versionName?.lowercase(Locale.ROOT)?.contains("beta") == true
        }.getOrDefault(false)
        return WritingToolsDeps(hasAiCore, hasGboardBeta)
    }

    private fun openUrl(url: String) {
        val ok = runCatching {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.isSuccess
        if (!ok) toast(s(R.string.open_link_failed))
    }

    private fun copyDonateAddress() {
        val copied = runCatching {
            val cm = getSystemService(ClipboardManager::class.java) ?: return@runCatching false
            cm.setPrimaryClip(ClipData.newPlainText("USDT (ERC20)", CommunityLinks.DONATE_USDT_ERC20))
            true
        }.getOrDefault(false)
        if (copied) toast(s(R.string.link_coffee_copied))
    }

    private fun openPlayStore(pkg: String) {
        val play = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$pkg"))
            .setPackage("com.android.vending")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (runCatching { startActivity(play) }.isFailure) {
            openUrl("https://play.google.com/store/apps/details?id=$pkg")
        }
    }

    private fun wtWarningBody(): String = when {
        !wtDeps.hasGboardBeta && !wtDeps.hasAiCore -> s(R.string.wt_req_both)
        !wtDeps.hasGboardBeta -> s(R.string.wt_req_gboard_beta)
        else -> s(R.string.wt_req_aicore)
    }
    private fun opacity() = values[id(XG, Prefs.GLASS_OPACITY)] as? Int ?: 40
    private fun blurRadius() = values[id(XG, Prefs.GLASS_BLUR)] as? Int ?: 20
    private fun compactBarHeight() = values[id(XG, Prefs.COMPACT_BAR_DP)] as? Int ?: Prefs.DEFAULT_COMPACT_BAR_DP
    private fun bottomPadding() = values[id(XG, Prefs.BOTTOM_PADDING)] as? Int ?: 0
    private fun clipboardLimit() = values[id(XG, Prefs.CLIPBOARD_LIMIT)] as? Int ?: Prefs.DEFAULT_CLIPBOARD_LIMIT
    private fun contourIntensity() = values[id(XG, Prefs.CONTOUR_INTENSITY)] as? Int ?: Prefs.DEFAULT_CONTOUR_INTENSITY
    private fun keyCornerDp() = values[id(XG, Prefs.KEY_CORNER_DP)] as? Int ?: Prefs.DEFAULT_KEY_CORNER_DP
    private fun enterAccentMode() = values[id(XG, Prefs.ENTER_ACCENT_MODE)] as? Int ?: Prefs.DEFAULT_ENTER_ACCENT_MODE
    private fun springStrength() = values[id(XG, Prefs.SPRING_STRENGTH)] as? Int ?: Prefs.DEFAULT_SPRING_STRENGTH
    private fun keyFontScale() = values[id(XG, Prefs.KEY_FONT_SCALE)] as? Int ?: Prefs.DEFAULT_KEY_FONT_SCALE
    private fun translateKey() = (values[id(XG, Prefs.TRANSLATE_AI_KEY)] as? String).orEmpty()
    private fun translateUrl() = (values[id(XG, Prefs.TRANSLATE_AI_URL)] as? String).orEmpty()
    private fun translateModel() = (values[id(XG, Prefs.TRANSLATE_AI_MODEL)] as? String).orEmpty()
    private fun clipboardLimitLabel(v: Int) = if (v <= 0) s(R.string.clipboard_limit_unlimited) else v.toString()

    private fun openTranslateKeyDialog() {
        translateDialogSession++
        showTranslateKeyDialog = true
    }

    private fun translateKeySummary(): String {
        val url = translateUrl().trim()
        if (url.isNotEmpty() && !url.equals(TranslateClient.DEFAULT_URL, ignoreCase = true)) {
            val host = runCatching { Uri.parse(url).host }.getOrNull().orEmpty()
            return host.ifEmpty { url }
        }
        val key = translateKey().trim()
        if (key.isEmpty()) return s(R.string.translate_key_missing)
        val tail = if (key.length > 4) key.takeLast(4) else key
        return s(R.string.translate_key_saved, tail)
    }

    private fun openTranslateKeyPage() {
        val ok = runCatching {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://aistudio.google.com/apikey"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.isSuccess
        if (!ok) toast(s(R.string.translate_link_failed))
    }

    private fun pasteKey(): String? {
        val cm = getSystemService(android.content.ClipboardManager::class.java) ?: return null
        val clip = runCatching { cm.primaryClip }.getOrNull() ?: return null
        if (clip.itemCount <= 0) return null
        val text = runCatching { clip.getItemAt(0).coerceToText(this)?.toString() }.getOrNull() ?: return null
        val clean = text.filterNot { it.isWhitespace() }
        return clean.ifEmpty { null }
    }

    private fun saveTranslateSettings(rawKey: String, rawUrl: String, rawModel: String) {
        val cleanKey = rawKey.filterNot { it.isWhitespace() }
        val cleanUrl = rawUrl.trim()
        val cleanModel = rawModel.trim()
        if (cleanUrl.isNotEmpty() && (!cleanUrl.startsWith("https://", ignoreCase = true) || cleanUrl.length <= 8)) {
            toast(s(R.string.translate_url_bad))
            return
        }
        if (cleanUrl.isNotEmpty() && cleanModel.isEmpty()
                && TranslateClient.Config.of(true, "k", cleanUrl, "") == null) {
            toast(s(R.string.translate_model_missing))
            return
        }
        setStrings(mapOf(
            Prefs.TRANSLATE_AI_KEY to cleanKey,
            Prefs.TRANSLATE_AI_URL to cleanUrl,
            Prefs.TRANSLATE_AI_MODEL to cleanModel,
        )) {
            showTranslateKeyDialog = false
        }
    }

    private fun nextSeq(fullKey: String): Long = seqGen.incrementAndGet().also { writeSeq[fullKey] = it }

    /** The next "select the glass theme" request; Gboard acts on every number higher than its last. */
    private fun nextThemeRequest(): Int {
        val prev = values[id(XG, Prefs.THEME_REQUEST)] as? Int ?: 0
        return if (prev >= Int.MAX_VALUE) 1 else prev + 1
    }

    /** Asks Gboard to select the glass theme again (light or dark, as the system), then restarts it. */
    private fun applyTheme() {
        val svc = service
        if (svc == null || !prefsReady) return toast(s(R.string.no_lsposed))
        val fullKey = id(XG, Prefs.THEME_REQUEST)
        val themeKey = id(XG, Prefs.GLASS_THEME)
        val next = nextThemeRequest()
        val seq = nextSeq(fullKey)
        val themeSeq = nextSeq(themeKey)
        values[fullKey] = next
        values[themeKey] = true
        val reloadedMsg = s(R.string.reloaded)
        val notRunningMsg = s(R.string.not_running)
        val rootMsg = s(R.string.root_needed)
        ModuleService.io.execute {
            val ok = runCatching {
                svc.getRemotePreferences(XG).edit()
                    .putBoolean(Prefs.GLASS_THEME, true)
                    .putInt(Prefs.THEME_REQUEST, next)
                    .commit()
            }.getOrDefault(false)
            if (ok) {
                runOnUiThread {
                    if (!isDestroyed) {
                        committedValues[fullKey] = next
                        committedValues[themeKey] = true
                    }
                }
                su("killall com.miui.phrase com.milink.service; killall com.google.android.inputmethod.latin",
                    reloadedMsg, notRunningMsg, rootMsg)
            } else {
                runOnUiThread {
                    if (!isDestroyed) {
                        if (writeSeq[fullKey] == seq) {
                            val committed = committedValues[fullKey]
                            if (committed != null) values[fullKey] = committed else values.remove(fullKey)
                        }
                        if (writeSeq[themeKey] == themeSeq) {
                            val committedTheme = committedValues[themeKey]
                            if (committedTheme != null) values[themeKey] = committedTheme else values.remove(themeKey)
                        }
                    }
                    toast(s(R.string.no_lsposed))
                }
            }
        }
    }

    private fun parentOn(t: Toggle): Boolean =
        t.requires == null || ALL.firstOrNull { it.key == t.requires }?.let(::bool) == true

    private fun set(t: Toggle, on: Boolean) {
        if (!isSupported(t)) return
        val svc = service
        if (svc == null || !prefsReady) return toast(s(R.string.no_lsposed))
        val fullKey = id(t.group, t.key)
        val seq = nextSeq(fullKey)
        values[fullKey] = on
        if (t.key == Prefs.AI_WRITING && on && wtDismissed) {
            wtDismissed = false
            ui.edit().putBoolean("wt_warning_dismissed", false).apply()
        }
        if ((t.key == Prefs.TRANSLATE_AI || t.key == Prefs.QUICK_ACTIONS)
                && on && translateKey().isEmpty() && translateUrl().isEmpty()) {
            openTranslateKeyDialog()
        }
        // Switching the glass theme off gives the user's own theme back, and Gboard never replaces
        // that one by itself, so switching it on has to ask for the glass theme again.
        val requestKey = id(XG, Prefs.THEME_REQUEST)
        val request = if (t.key == Prefs.GLASS_THEME && on) nextThemeRequest() else null
        if (request != null) {
            nextSeq(requestKey)
            values[requestKey] = request
        }
        ModuleService.io.execute {
            val ok = runCatching {
                val editor = svc.getRemotePreferences(t.group).edit().putBoolean(t.key, on)
                for (sk in t.syncedKeys) editor.putBoolean(sk, on)
                if (request != null) editor.putInt(Prefs.THEME_REQUEST, request)
                editor.commit()
            }.getOrDefault(false)
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                if (ok) {
                    committedValues[fullKey] = on
                    if (request != null) committedValues[requestKey] = request
                } else {
                    if (writeSeq[fullKey] == seq) {
                        val committed = committedValues[fullKey]
                        if (committed != null) values[fullKey] = committed else values.remove(fullKey)
                    }
                    toast(s(R.string.no_lsposed))
                }
            }
        }
    }

    private fun setInt(key: String, v: Int, asString: Boolean, onFailed: ((Int) -> Unit)? = null) {
        val svc = service
        val fullKey = id(XG, key)
        if (svc == null || !prefsReady) {
            val restored = (committedValues[fullKey] as? Int) ?: Prefs.defaultInt(key)
            onFailed?.invoke(restored)
            toast(s(R.string.no_lsposed))
            return
        }
        val seq = nextSeq(fullKey)
        values[fullKey] = v
        ModuleService.io.execute {
            val ok = runCatching {
                val editor = svc.getRemotePreferences(XG).edit()
                if (asString) editor.putString(key, v.toString()) else editor.putInt(key, v)
                editor.commit()
            }.getOrDefault(false)
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                if (ok) {
                    committedValues[fullKey] = v
                } else {
                    if (writeSeq[fullKey] == seq) {
                        val committed = committedValues[fullKey]
                        if (committed != null) values[fullKey] = committed else values.remove(fullKey)
                        onFailed?.invoke((committed as? Int) ?: Prefs.defaultInt(key))
                    }
                    toast(s(R.string.no_lsposed))
                }
            }
        }
    }

    private fun setStrings(pairs: Map<String, String>, onSaved: (() -> Unit)? = null) {
        val svc = service
        if (svc == null || !prefsReady) return toast(s(R.string.no_lsposed))
        val seqs = HashMap<String, Long>(pairs.size)
        for ((k, v) in pairs) {
            val fullKey = id(XG, k)
            seqs[fullKey] = nextSeq(fullKey)
            values[fullKey] = v
        }
        ModuleService.io.execute {
            val ok = runCatching {
                val editor = svc.getRemotePreferences(XG).edit()
                for ((k, v) in pairs) {
                    if (v.isEmpty()) editor.remove(k) else editor.putString(k, v)
                }
                editor.commit()
            }.getOrDefault(false)
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                if (ok) {
                    for ((k, v) in pairs) committedValues[id(XG, k)] = v
                    onSaved?.invoke()
                } else {
                    for ((k, _) in pairs) {
                        val fullKey = id(XG, k)
                        if (writeSeq[fullKey] == seqs[fullKey]) {
                            val committed = committedValues[fullKey]
                            if (committed != null) values[fullKey] = committed else values.remove(fullKey)
                        }
                    }
                    toast(s(R.string.no_lsposed))
                }
            }
        }
    }

    private fun toast(text: String) {
        val appCtx = applicationContext
        android.os.Handler(android.os.Looper.getMainLooper()).post {
            Toast.makeText(appCtx, text, Toast.LENGTH_SHORT).show()
        }
    }

    /** Runs [cmd] as root; [failed] is shown when root works but the command itself fails. */
    private fun su(cmd: String, done: String, failed: String = done, rootMsg: String = s(R.string.root_needed),
                   onNoRoot: (() -> Boolean)? = null) {
        // One root command at a time: a double tap must not start two restarts.
        if (!ModuleService.suBusy.compareAndSet(false, true)) return
        val appCtx = applicationContext
        Thread {
            val result = try {
                runCatching {
                    val process = ProcessBuilder("su", "-c", "echo xg-root; $cmd")
                        .redirectErrorStream(true)
                        .start()
                    runCatching { process.outputStream.close() }
                    val rooted = AtomicBoolean(false)
                    val reader = Thread {
                        runCatching {
                            process.inputStream.bufferedReader().useLines { lines ->
                                for (line in lines) {
                                    if (line.trim() == "xg-root") rooted.set(true)
                                }
                            }
                        }
                    }.apply { isDaemon = true; start() }
                    val finished = process.waitFor(20, java.util.concurrent.TimeUnit.SECONDS)
                    if (!finished) process.destroyForcibly()
                    reader.join(1000)
                    rooted.get() to (finished && process.exitValue() == 0)
                }.getOrDefault(false to false)
            } finally {
                ModuleService.suBusy.set(false)
            }
            val msg = when {
                !result.first -> if (onNoRoot?.invoke() == true) null else rootMsg
                result.second -> done
                else -> failed
            }
            if (msg != null) {
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    Toast.makeText(appCtx, msg, Toast.LENGTH_SHORT).show()
                }
            }
        }.start()
    }

    /** Restarts Gboard, the clipboard app and Mi Connect after pending preference commits finish. */
    private fun reload() {
        val reloadedMsg = s(R.string.reloaded)
        val notRunningMsg = s(R.string.not_running)
        val rootMsg = s(R.string.root_needed)
        ModuleService.io.execute {
            su("killall com.miui.phrase com.milink.service; killall com.google.android.inputmethod.latin",
                reloadedMsg, notRunningMsg, rootMsg)
        }
    }

    /** Soft reboot: restarts system_server without killing zygote so LSPosed/Zygisk modules stay active. */
    private fun softReboot() {
        val msg = s(R.string.soft_rebooting)
        val rootMsg = s(R.string.root_needed)
        ModuleService.io.execute {
            su("am restart || killall system_server", msg, msg, rootMsg)
        }
    }

    /** Opens the LSPosed manager through its parasitic launcher, with standalone fallback if unrooted. */
    private fun openLsposed() {
        val appCtx = applicationContext
        val opening = s(R.string.lsposed_opening)
        val failed = s(R.string.lsposed_open_failed)
        val rootMsg = s(R.string.root_needed)
        su("am start -c org.lsposed.manager.LAUNCH_MANAGER -a android.intent.action.MAIN " +
            "-n com.android.shell/.BugreportWarningActivity", opening, failed, rootMsg) {
            val launch = appCtx.packageManager.getLaunchIntentForPackage("org.lsposed.manager")
                ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) ?: return@su false
            runCatching { appCtx.startActivity(launch); true }.getOrDefault(false)
        }
    }

    private val connected get() = service != null && prefsReady
    private fun statusTitle() = if (connected) s(R.string.status_working) else s(R.string.status_inactive)
    private fun statusLine() = if (connected && apiVersion > 0)
        s(R.string.status_version, BuildConfig.VERSION_NAME, apiVersion)
    else s(R.string.status_version_plain, BuildConfig.VERSION_NAME)
    private fun statusHint(): String {
        if (!connected) return s(R.string.status_enable)
        val visible = ALL.filter { !hidden(it) && isSupported(it) }
        return s(R.string.status_count, visible.count { bool(it) && parentOn(it) }, visible.size)
    }
    private val title get() = "XGboard"
    private val subtitle get() = s(R.string.app_subtitle)

    @Composable
    private fun XChoiceRow(
        icon: ImageVector,
        title: String,
        options: List<ChoiceOption>,
        selected: Int,
        enabled: Boolean,
        onSelect: (Int) -> Unit
    ) {
        var open by remember { mutableStateOf(false) }
        val current = options.firstOrNull { it.value == selected } ?: options.first()
        val hasSwatches = options.any { it.swatch != null }
        Box {
            ArrowPreference(
                title = title,
                summary = s(current.labelRes),
                startAction = { XRowIcon(icon, enabled) },
                endActions = {
                    current.swatch?.let { swatch ->
                        Box(
                            Modifier.padding(end = 8.dp).size(16.dp)
                                .clip(CircleShape)
                                .background(if (enabled) swatch else swatch.copy(alpha = 0.4f))
                                .border(1.dp, MiuixTheme.colorScheme.onSurface.copy(alpha = 0.16f), CircleShape)
                        )
                    }
                },
                enabled = enabled,
                onClick = { open = true }
            )
            WindowListPopup(show = open, onDismissRequest = { open = false }, alignment = PopupPositionProvider.Align.End) {
                ListPopupColumn {
                    options.forEachIndexed { index, item ->
                        DropdownImpl(
                            item = DropdownItem(
                                text = s(item.labelRes),
                                icon = if (hasSwatches) {
                                    { mod ->
                                        Box(mod, contentAlignment = Alignment.Center) {
                                            item.swatch?.let { swatch ->
                                                Box(
                                                    Modifier.size(16.dp).clip(CircleShape).background(swatch)
                                                        .border(1.dp, MiuixTheme.colorScheme.onSurface.copy(alpha = 0.16f), CircleShape)
                                                )
                                            }
                                        }
                                    }
                                } else null
                            ),
                            optionSize = options.size,
                            isSelected = item.value == current.value,
                            index = index,
                            onSelectedIndexChange = { open = false; onSelect(options[it].value) }
                        )
                    }
                }
            }
        }
    }

    @Composable
    private fun MChoiceRow(
        index: Int,
        count: Int,
        icon: ImageVector,
        title: String,
        options: List<ChoiceOption>,
        selected: Int,
        enabled: Boolean,
        onSelect: (Int) -> Unit
    ) {
        var open by remember { mutableStateOf(false) }
        val current = options.firstOrNull { it.value == selected } ?: options.first()
        val hasSwatches = options.any { it.swatch != null }
        Box {
            MItem(
                index, count, icon, title, enabled, { open = true },
                trailing = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        current.swatch?.let { swatch ->
                            Box(
                                Modifier.padding(end = 8.dp).size(16.dp)
                                    .clip(CircleShape)
                                    .background(if (enabled) swatch else swatch.copy(alpha = 0.4f))
                                    .border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.16f), CircleShape)
                            )
                        }
                        MIcon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
                    }
                },
                supporting = { MText(s(current.labelRes)) }
            )
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                options.forEach { item ->
                    DropdownMenuItem(
                        text = { MText(s(item.labelRes)) },
                        leadingIcon = if (hasSwatches) {
                            {
                                val swatch = item.swatch
                                if (swatch != null) {
                                    Box(
                                        Modifier.size(16.dp).clip(CircleShape).background(swatch)
                                            .border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.16f), CircleShape)
                                    )
                                } else {
                                    Spacer(Modifier.size(16.dp))
                                }
                            }
                        } else null,
                        onClick = { open = false; onSelect(item.value) },
                        trailingIcon = if (item.value == current.value) { { MIcon(Icons.Rounded.Check, null) } } else null
                    )
                }
            }
        }
    }

    @Composable
    private fun XClipboardLimitRow() {
        var open by remember { mutableStateOf(false) }
        val current = clipboardLimit()
        Box {
            ArrowPreference(title = s(R.string.clipboard_limit_title), summary = clipboardLimitLabel(current),
                startAction = { XRowIcon(Icons.Rounded.ContentPaste, connected) }, enabled = connected, onClick = { open = true })
            WindowListPopup(show = open, onDismissRequest = { open = false }, alignment = PopupPositionProvider.Align.End) {
                ListPopupColumn {
                    CLIPBOARD_LIMITS.forEachIndexed { index, item ->
                        DropdownImpl(text = clipboardLimitLabel(item), optionSize = CLIPBOARD_LIMITS.size,
                            isSelected = item == current, index = index,
                            onSelectedIndexChange = { open = false; setInt(Prefs.CLIPBOARD_LIMIT, CLIPBOARD_LIMITS[it], false) })
                    }
                }
            }
        }
    }

    @Composable
    private fun MClipboardLimitRow(index: Int, count: Int) {
        var open by remember { mutableStateOf(false) }
        val current = clipboardLimit()
        Box {
            MItem(index, count, Icons.Rounded.ContentPaste, s(R.string.clipboard_limit_title), connected, { open = true },
                trailing = { MIcon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null) },
                supporting = { MText(clipboardLimitLabel(current)) })
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                CLIPBOARD_LIMITS.forEach { item ->
                    DropdownMenuItem(text = { MText(clipboardLimitLabel(item)) },
                        onClick = { open = false; setInt(Prefs.CLIPBOARD_LIMIT, item, false) },
                        trailingIcon = if (item == current) { { MIcon(Icons.Rounded.Check, null) } } else null)
                }
            }
        }
    }

    @Composable
    private fun XLanguageRow() {
        var open by remember { mutableStateOf(false) }
        Box {
            ArrowPreference(title = s(R.string.language), summary = language.label,
                startAction = { XRowIcon(Icons.Rounded.Language) }, onClick = { open = true })
            WindowListPopup(show = open, onDismissRequest = { open = false }, alignment = PopupPositionProvider.Align.End) {
                ListPopupColumn {
                    val all = AppLanguage.entries
                    all.forEachIndexed { index, item ->
                        DropdownImpl(text = item.label, optionSize = all.size, isSelected = item == language, index = index,
                            onSelectedIndexChange = { open = false; chooseLanguage(all[it]) })
                    }
                }
            }
        }
    }

    @Composable
    private fun MLanguageRow(index: Int, count: Int) {
        var open by remember { mutableStateOf(false) }
        Box {
            MRow(index, count, Icons.Rounded.Language, s(R.string.language), language.label) { open = true }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                AppLanguage.entries.forEach { item ->
                    DropdownMenuItem(text = { MText(item.label) }, onClick = { open = false; chooseLanguage(item) },
                        trailingIcon = if (item == language) { { MIcon(Icons.Rounded.Check, null) } } else null)
                }
            }
        }
    }

    private fun themeLabel(): Pair<ImageVector, String> = when (look.theme) {
        1 -> Icons.Rounded.LightMode to s(R.string.theme_light)
        2 -> Icons.Rounded.DarkMode to s(R.string.theme_dark)
        else -> Icons.Rounded.BrightnessAuto to s(R.string.theme_system)
    }

    /** Overlay sub-page that slides over the tabs without unmounting them. */
    @Composable
    private fun SubPage(open: Boolean, onBack: () -> Unit, content: @Composable () -> Unit) {
        BackHandler(enabled = open, onBack = onBack)
        val sign = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1 else 1
        AnimatedVisibility(
            visible = open,
            enter = slideInHorizontally { sign * it },
            exit = slideOutHorizontally { sign * it },
        ) {
            Box(Modifier.fillMaxSize().pointerInput(Unit) {}) {
                content()
            }
        }
    }

    // ------------------------------------------------------------------ HyperOS style (miuix)

    @Composable
    private fun MiuixScreen(tab: Int, onTab: (Int) -> Unit, onDonate: () -> Unit) {
        val bar = MiuixScrollBehavior()
        LaunchedEffect(tab) {
            bar.state.heightOffset = 0f
            bar.state.contentOffset = 0f
        }
        val blur = look.blur
        val backdrop = rememberLayerBackdrop()
        val surface = MiuixTheme.colorScheme.surface
        val dir = LocalLayoutDirection.current
        Scaffold(
            topBar = {
                TopAppBar(
                    title = if (tab == 0) title else s(R.string.tab_settings),
                    subtitle = if (tab == 0) subtitle else title,
                    modifier = if (blur) Modifier.textureBlur(backdrop, RectangleShape, 25f,
                        colors = BlurColors(blendColors = listOf(BlendColorEntry(surface.copy(alpha = 0.8f))))) else Modifier,
                    color = if (blur) Color.Transparent else surface,
                    scrollBehavior = bar)
            },
            bottomBar = { XTabs(tab, onTab, if (blur) backdrop else null) }
        ) { padding ->
            key(tab) {
                LazyColumn(
                    Modifier.fillMaxSize()
                        .then(if (blur) Modifier.layerBackdrop(backdrop).background(surface) else Modifier)
                        .overScrollVertical().nestedScroll(bar.nestedScrollConnection),
                    contentPadding = PaddingValues(
                        start = padding.calculateStartPadding(dir),
                        top = padding.calculateTopPadding(),
                        end = padding.calculateEndPadding(dir),
                        bottom = padding.calculateBottomPadding() + 16.dp
                    ),
                    overscrollEffect = null
                ) {
                    item {
                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                            Column(Modifier.widthIn(max = 680.dp).fillMaxWidth()) {
                                if (tab == 0) {
                                    if (showWtWarning()) XWtWarning()
                                    XStatus()
                                    XGroup(s(R.string.g_glass_visual)) {
                                        XExpandableToggle(T_GLASS) {
                                            val glassOn = connected && bool(T_GLASS)
                                            XToggle(T_BAR_GLASS.icon, s(T_BAR_GLASS.title), summaryFor(T_BAR_GLASS),
                                                bool(T_BAR_GLASS), glassOn && isSupported(T_BAR_GLASS)) { set(T_BAR_GLASS, it) }
                                            XToggle(T_GLASS_THEME.icon, s(T_GLASS_THEME.title), summaryFor(T_GLASS_THEME),
                                                bool(T_GLASS_THEME), connected) { set(T_GLASS_THEME, it) }
                                            XSlider(Icons.Rounded.Opacity, s(R.string.opacity), "%", opacity(), 0..100, glassOn) { v, onFail ->
                                                setInt(Prefs.GLASS_OPACITY, v, false, onFail)
                                            }
                                            XSlider(Icons.Rounded.Grain, s(R.string.blur_strength), "", blurRadius(), 0..Prefs.MAX_GLASS_BLUR, glassOn) { v, onFail ->
                                                setInt(Prefs.GLASS_BLUR, v, true, onFail)
                                            }
                                        }
                                        XExpandableToggle(T_LIQUID_KEYS) {
                                            val liquidOn = connected && bool(T_LIQUID_KEYS)
                                            val contourOn = liquidOn && bool(T_KEY_CONTOUR)
                                            XToggle(T_KEY_CONTOUR.icon, s(T_KEY_CONTOUR.title), summaryFor(T_KEY_CONTOUR),
                                                bool(T_KEY_CONTOUR), liquidOn) { set(T_KEY_CONTOUR, it) }
                                            XSlider(Icons.Rounded.Tune, s(R.string.contour_intensity_title), "%",
                                                contourIntensity(), 0..100, contourOn) { v, onFail ->
                                                setInt(Prefs.CONTOUR_INTENSITY, v, false, onFail)
                                            }
                                            XSlider(Icons.Rounded.RoundedCorner, s(R.string.key_corner_title), " dp",
                                                keyCornerDp(), 4..24, liquidOn) { v, onFail ->
                                                setInt(Prefs.KEY_CORNER_DP, v, false, onFail)
                                            }
                                            XToggle(T_GLASS_POPUPS.icon, s(T_GLASS_POPUPS.title), summaryFor(T_GLASS_POPUPS),
                                                bool(T_GLASS_POPUPS), connected) { set(T_GLASS_POPUPS, it) }
                                            XChoiceRow(Icons.Rounded.ColorLens, s(R.string.enter_accent_title),
                                                ENTER_ACCENT_OPTIONS, enterAccentMode(), connected && (bool(T_LIQUID_KEYS) || bool(T_GLASS))) {
                                                setInt(Prefs.ENTER_ACCENT_MODE, it, false)
                                            }
                                            XChoiceRow(Icons.Rounded.SpaceBar, s(R.string.spacebar_style_title),
                                                SPACEBAR_STYLE_OPTIONS, spacebarStyle(), connected) {
                                                setSpacebarStyle(it)
                                            }
                                        }
                                        XExpandableSection("sec_motion", Icons.Rounded.TouchApp, s(R.string.sec_motion),
                                            sectionSummary(SEC_MOTION_ITEMS)) {
                                            XToggle(T_SPRING_PRESS.icon, s(T_SPRING_PRESS.title), summaryFor(T_SPRING_PRESS),
                                                bool(T_SPRING_PRESS), connected) { set(T_SPRING_PRESS, it) }
                                            XChoiceRow(Icons.Rounded.Speed, s(R.string.spring_strength_title),
                                                SPRING_STRENGTH_OPTIONS, springStrength(), connected && bool(T_SPRING_PRESS)) {
                                                setInt(Prefs.SPRING_STRENGTH, it, false)
                                            }
                                            XToggle(T_TOUCH_GLOW.icon, s(T_TOUCH_GLOW.title), summaryFor(T_TOUCH_GLOW),
                                                bool(T_TOUCH_GLOW), connected && bool(T_LIQUID_KEYS)) { set(T_TOUCH_GLOW, it) }
                                        }
                                        XExpandableSection("sec_icons_layout", Icons.Rounded.AutoFixHigh, s(R.string.sec_icons_layout),
                                            sectionSummary(SEC_ICONS_LAYOUT_ITEMS)) {
                                            XToggle(T_VECTOR_ICONS.icon, s(T_VECTOR_ICONS.title), summaryFor(T_VECTOR_ICONS),
                                                bool(T_VECTOR_ICONS), connected) { set(T_VECTOR_ICONS, it) }
                                            XToggle(T_WT_GRADIENT.icon, s(T_WT_GRADIENT.title), summaryFor(T_WT_GRADIENT),
                                                bool(T_WT_GRADIENT), connected && bool(T_VECTOR_ICONS)) { set(T_WT_GRADIENT, it) }
                                            XToggle(T_HIDE_SUB_LABELS.icon, s(T_HIDE_SUB_LABELS.title), summaryFor(T_HIDE_SUB_LABELS),
                                                bool(T_HIDE_SUB_LABELS), connected) { set(T_HIDE_SUB_LABELS, it) }
                                            XToggle(T_RIGHT_TOOLBAR.icon, s(T_RIGHT_TOOLBAR.title), summaryFor(T_RIGHT_TOOLBAR),
                                                bool(T_RIGHT_TOOLBAR), connected) { set(T_RIGHT_TOOLBAR, it) }
                                            XSlider(Icons.Rounded.FormatSize, s(R.string.key_font_scale_title), "%",
                                                keyFontScale(), 80..130, connected) { v, onFail ->
                                                setInt(Prefs.KEY_FONT_SCALE, v, false, onFail)
                                            }
                                        }
                                    }
                                    XGroup(s(R.string.g_bar_clipboard)) {
                                        if (isSupported(T_KASHI_BAR)) {
                                            XExpandableToggle(T_KASHI_BAR) {
                                                XToggle(T_COMPACT_BAR.icon, s(T_COMPACT_BAR.title), summaryFor(T_COMPACT_BAR),
                                                    bool(T_COMPACT_BAR), connected && isSupported(T_COMPACT_BAR)) { set(T_COMPACT_BAR, it) }
                                                XSlider(Icons.Rounded.Height, s(R.string.compact_height_title), " dp",
                                                    compactBarHeight(), Prefs.MIN_COMPACT_BAR_DP..Prefs.MAX_COMPACT_BAR_DP,
                                                    connected && isSupported(T_COMPACT_BAR) && bool(T_COMPACT_BAR)) { v, onFail ->
                                                    setInt(Prefs.COMPACT_BAR_DP, v, false, onFail)
                                                }
                                                XSlider(Icons.Rounded.VerticalAlignTop, s(R.string.padding_title), " dp",
                                                    bottomPadding(), 0..Prefs.MAX_BOTTOM_PADDING, connected) { v, onFail ->
                                                    setInt(Prefs.BOTTOM_PADDING, v, false, onFail)
                                                }
                                            }
                                        } else {
                                            XToggle(T_KASHI_BAR.icon, s(T_KASHI_BAR.title), summaryFor(T_KASHI_BAR),
                                                false, false) { }
                                            XSlider(Icons.Rounded.VerticalAlignTop, s(R.string.padding_title), " dp",
                                                bottomPadding(), 0..Prefs.MAX_BOTTOM_PADDING, connected) { v, onFail ->
                                                setInt(Prefs.BOTTOM_PADDING, v, false, onFail)
                                            }
                                        }
                                        if (!hidden(T_FULLSCREEN)) {
                                            XExpandableToggle(T_FULLSCREEN) {
                                                XToggle(T_SINK.icon, s(T_SINK.title), summaryFor(T_SINK),
                                                    bool(T_SINK), connected && bool(T_FULLSCREEN) && isSupported(T_SINK)) { set(T_SINK, it) }
                                            }
                                        }
                                        if (caps.supportsXiaomiClipboardPanel) {
                                            XExpandableSection("sec_clipboard", Icons.Rounded.ContentPaste, s(R.string.sec_clipboard),
                                                clipboardSectionSummary()) {
                                                if (barOn()) {
                                                    XClipboardLimitRow()
                                                    XToggle(T_CLIP_GROUPS.icon, s(T_CLIP_GROUPS.title), summaryFor(T_CLIP_GROUPS),
                                                        bool(T_CLIP_GROUPS), connected) { set(T_CLIP_GROUPS, it) }
                                                    XToggle(T_CLIP_GROUP_REMEMBER.icon, s(T_CLIP_GROUP_REMEMBER.title), summaryFor(T_CLIP_GROUP_REMEMBER),
                                                        bool(T_CLIP_GROUP_REMEMBER), connected && bool(T_CLIP_GROUPS)) { set(T_CLIP_GROUP_REMEMBER, it) }
                                                } else {
                                                    SEC_CLIPBOARD_ITEMS.filterNot(::hidden).forEach { k ->
                                                        XToggle(k.icon, s(k.title), summaryFor(k), bool(k),
                                                            connected && isSupported(k) && parentOn(k)) { set(k, it) }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    XGroup(s(R.string.g_gboard)) {
                                        XExpandableSection("sec_writing", Icons.Rounded.AutoAwesome, s(R.string.sec_writing),
                                            sectionSummary(SEC_WRITING_ITEMS)) {
                                            SEC_WRITING_ITEMS.forEach { k ->
                                                XToggle(k.icon, s(k.title), summaryFor(k), bool(k),
                                                    connected && isSupported(k) && parentOn(k)) { set(k, it) }
                                                if (k == T_QUICK_ACTIONS && (bool(T_TRANSLATE_AI) || bool(T_QUICK_ACTIONS))) {
                                                    ArrowPreference(
                                                        title = s(R.string.translate_key_title),
                                                        summary = translateKeySummary(),
                                                        startAction = { XRowIcon(Icons.Rounded.Key, connected) },
                                                        enabled = connected,
                                                        onClick = ::openTranslateKeyDialog
                                                    )
                                                }
                                            }
                                        }
                                        XExpandableSection("sec_voice", Icons.Rounded.Mic, s(R.string.sec_voice),
                                            sectionSummary(SEC_VOICE_ITEMS)) {
                                            SEC_VOICE_ITEMS.forEach { k ->
                                                XToggle(k.icon, s(k.title), summaryFor(k), bool(k),
                                                    connected && isSupported(k) && parentOn(k)) { set(k, it) }
                                            }
                                        }
                                        XExpandableSection("sec_emoji", Icons.Rounded.EmojiEmotions, s(R.string.sec_emoji),
                                            sectionSummary(SEC_EMOJI_ITEMS)) {
                                            SEC_EMOJI_ITEMS.forEach { k ->
                                                XToggle(k.icon, s(k.title), summaryFor(k), bool(k),
                                                    connected && isSupported(k)) { set(k, it) }
                                            }
                                        }
                                        XExpandableSection("sec_gestures", Icons.Rounded.SwipeDown, s(R.string.sec_gestures),
                                            sectionSummary(SEC_GESTURES_ITEMS)) {
                                            SEC_GESTURES_ITEMS.forEach { k ->
                                                XToggle(k.icon, s(k.title), summaryFor(k), bool(k),
                                                    connected && isSupported(k)) { set(k, it) }
                                            }
                                        }
                                        XExpandableSection("sec_more_gboard", Icons.Rounded.Tune, s(R.string.sec_more_gboard),
                                            sectionSummary(SEC_MORE_GBOARD_ITEMS)) {
                                            SEC_MORE_GBOARD_ITEMS.filterNot(::hidden).forEach { k ->
                                                XToggle(k.icon, s(k.title), summaryFor(k), bool(k),
                                                    connected && isSupported(k)) { set(k, it) }
                                            }
                                        }
                                    }
                                    XGroup(s(R.string.g_actions)) {
                                        ArrowPreference(title = s(R.string.theme_apply_title), summary = s(R.string.theme_apply_summary),
                                            startAction = { XRowIcon(Icons.Rounded.Style) }, onClick = ::applyTheme)
                                        ArrowPreference(title = s(R.string.reload_title), summary = s(R.string.reload_summary),
                                            startAction = { XRowIcon(Icons.Rounded.RestartAlt) }, onClick = ::reload)
                                        ArrowPreference(title = s(R.string.soft_title),
                                            summary = s(R.string.soft_summary),
                                            startAction = { XRowIcon(Icons.Rounded.PowerSettingsNew) }, onClick = { confirmReboot = true })
                                    }
                                    XDonateCard(onDonate)
                                    XCommunity()
                                } else {
                                    Spacer(Modifier.height(6.dp))
                                    XGroup(s(R.string.g_look)) {
                                        XLanguageRow()
                                        val (icon, label) = themeLabel()
                                        ArrowPreference(title = s(R.string.theme), summary = label, startAction = { XRowIcon(icon) },
                                            onClick = { applyLook(look.copy(theme = (look.theme + 1) % 3)) })
                                        XToggle(Icons.Rounded.Palette, s(R.string.hyper_title), s(R.string.hyper_summary), true, true) {
                                            applyLook(look.copy(hyper = it)) }
                                        XToggle(Icons.Rounded.Wallpaper, s(R.string.monet_title), s(R.string.monet_summary), look.monet, true) {
                                            applyLook(look.copy(monet = it)) }
                                        XToggle(Icons.Rounded.BlurOn, s(R.string.blur_title), s(R.string.blur_summary), look.blur, true) {
                                            applyLook(look.copy(blur = it)) }
                                    }
                                    XGroup(s(R.string.g_app)) {
                                        ArrowPreference(title = s(R.string.open_lsposed), summary = s(R.string.open_lsposed_summary),
                                            startAction = { XRowIcon(Icons.Rounded.Extension) }, onClick = ::openLsposed)
                                        BasicComponent(title = "XGboard ${BuildConfig.VERSION_NAME}",
                                            summary = s(R.string.about_summary),
                                            startAction = { XRowIcon(Icons.Rounded.Info) })
                                    }
                                }
                                Spacer(Modifier.height(24.dp))
                            }
                        }
                    }
                }
            }
        }
        WindowDialog(show = confirmReboot, title = s(R.string.soft_title), onDismissRequest = { confirmReboot = false }) {
            Column {
                XText(s(R.string.soft_message), Modifier.fillMaxWidth(),
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                Spacer(Modifier.height(24.dp))
                Row {
                    TextButton(s(R.string.cancel), { confirmReboot = false }, Modifier.weight(1f))
                    Spacer(Modifier.size(16.dp))
                    TextButton(s(R.string.soft_confirm), { confirmReboot = false; softReboot() }, Modifier.weight(1f),
                        colors = ButtonDefaults.textButtonColorsPrimary())
                }
            }
        }
        XTranslateKeyDialog()
    }

    @Composable
    private fun XSubPage(pageTitle: String, onBack: () -> Unit, content: @Composable () -> Unit) {
        val bar = MiuixScrollBehavior()
        val blur = look.blur
        val backdrop = rememberLayerBackdrop()
        val surface = MiuixTheme.colorScheme.surface
        val dir = LocalLayoutDirection.current
        Scaffold(
            topBar = {
                TopAppBar(
                    title = pageTitle,
                    subtitle = title,
                    navigationIcon = {
                        XIconButton(onClick = onBack) {
                            XIcon(Icons.AutoMirrored.Rounded.ArrowBack, s(R.string.back),
                                tint = MiuixTheme.colorScheme.onSurface)
                        }
                    },
                    modifier = if (blur) Modifier.textureBlur(backdrop, RectangleShape, 25f,
                        colors = BlurColors(blendColors = listOf(BlendColorEntry(surface.copy(alpha = 0.8f))))) else Modifier,
                    color = if (blur) Color.Transparent else surface,
                    scrollBehavior = bar)
            }
        ) { padding ->
            LazyColumn(
                Modifier.fillMaxSize()
                    .then(if (blur) Modifier.layerBackdrop(backdrop).background(surface) else Modifier)
                    .overScrollVertical().nestedScroll(bar.nestedScrollConnection),
                contentPadding = PaddingValues(
                    start = padding.calculateStartPadding(dir),
                    top = padding.calculateTopPadding(),
                    end = padding.calculateEndPadding(dir),
                    bottom = padding.calculateBottomPadding() + 16.dp
                ),
                overscrollEffect = null
            ) {
                item {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                        Column(Modifier.widthIn(max = 680.dp).fillMaxWidth()) {
                            Spacer(Modifier.height(6.dp))
                            content()
                            Spacer(Modifier.height(24.dp))
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun XTranslateKeyDialog() {
        WindowDialog(show = showTranslateKeyDialog && prefsLoaded, title = s(R.string.translate_key_title),
            onDismissRequest = { showTranslateKeyDialog = false }) {
            key(translateDialogSession) {
                var keyInput by remember { mutableStateOf(translateKey()) }
                var urlInput by rememberSaveable { mutableStateOf(translateUrl()) }
                var modelInput by rememberSaveable { mutableStateOf(translateModel()) }
                var showOther by rememberSaveable {
                    mutableStateOf(translateUrl().isNotBlank() || translateModel().isNotBlank())
                }
                Column {
                    Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                        XText(s(R.string.translate_key_message), Modifier.fillMaxWidth(),
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                        Spacer(Modifier.height(14.dp))
                        XTextField(
                            value = keyInput,
                            onValueChange = { keyInput = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = s(R.string.translate_key_hint),
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Password,
                                autoCorrectEnabled = false
                            ),
                            trailingIcon = {
                                Box(
                                    Modifier.padding(end = 6.dp).size(40.dp).clip(CircleShape)
                                        .clickable(role = Role.Button) { pasteKey()?.let { keyInput = it } },
                                    contentAlignment = Alignment.Center
                                ) {
                                    XIcon(Icons.Rounded.ContentPaste, s(R.string.paste), Modifier.size(20.dp),
                                        tint = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                                }
                            }
                        )
                        Spacer(Modifier.height(10.dp))
                        TextButton(s(R.string.translate_key_get), ::openTranslateKeyPage, Modifier.fillMaxWidth())
                        if (!showOther) {
                            Spacer(Modifier.height(8.dp))
                            TextButton(s(R.string.translate_other), { showOther = true }, Modifier.fillMaxWidth())
                        } else {
                            Spacer(Modifier.height(10.dp))
                            XTextField(
                                value = urlInput,
                                onValueChange = { urlInput = it },
                                modifier = Modifier.fillMaxWidth(),
                                label = s(R.string.translate_url_hint),
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Uri,
                                    autoCorrectEnabled = false
                                )
                            )
                            Spacer(Modifier.height(10.dp))
                            XTextField(
                                value = modelInput,
                                onValueChange = { modelInput = it },
                                modifier = Modifier.fillMaxWidth(),
                                label = s(R.string.translate_model_hint),
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false)
                            )
                        }
                    }
                    Spacer(Modifier.height(20.dp))
                    Row {
                        TextButton(s(R.string.cancel), { showTranslateKeyDialog = false }, Modifier.weight(1f))
                        Spacer(Modifier.size(16.dp))
                        TextButton(s(R.string.save), { saveTranslateSettings(keyInput, urlInput, modelInput) },
                            Modifier.weight(1f), colors = ButtonDefaults.textButtonColorsPrimary())
                    }
                }
            }
        }
    }

    /** Floating Home/Settings pill bar. */
    @Composable
    private fun XTabs(selected: Int, onSelect: (Int) -> Unit, backdrop: LayerBackdrop?) {
        val colors = MiuixTheme.colorScheme
        val surface = if (backdrop == null) Modifier.background(colors.surfaceContainerHigh)
            else Modifier.textureBlur(backdrop, CircleShape, 25f,
                colors = BlurColors(blendColors = listOf(BlendColorEntry(colors.surfaceContainerHigh.copy(alpha = 0.6f)))))
                .border(1.dp, colors.onSurface.copy(alpha = 0.1f), CircleShape)
        Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 16.dp), contentAlignment = Alignment.Center) {
            Row(Modifier.shadow(8.dp, CircleShape).clip(CircleShape).then(surface).padding(6.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf(Icons.Rounded.Home to s(R.string.tab_home), Icons.Rounded.Settings to s(R.string.tab_settings)).forEachIndexed { index, (icon, label) ->
                    val active = index == selected
                    val tint = if (active) colors.onPrimary else colors.onSurfaceVariantSummary
                    Row(Modifier.clip(CircleShape).background(if (active) colors.primary else Color.Transparent)
                        .clickable { onSelect(index) }.semantics { this.selected = active }
                        .padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        XIcon(icon, null, Modifier.size(22.dp), tint = tint)
                        Spacer(Modifier.width(8.dp))
                        XText(label, color = tint, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
    }

    /** Module status & dependency warning cards. */
    @Composable
    private fun XWtWarning() {
        val colors = MiuixTheme.colorScheme
        val dark = colors.surface.luminance() < 0.5f
        val (container, content) = if (dark) Color(0xFF4A3500) to Color(0xFFFFE08C) else Color(0xFFFFEFC7) to Color(0xFF5D3F00)
        Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(top = 12.dp), colors = CardDefaults.defaultColors(container, content)) {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    XIcon(Icons.Rounded.WarningAmber, null, Modifier.size(28.dp), tint = content)
                    Spacer(Modifier.width(12.dp))
                    XText(s(R.string.wt_req_title), Modifier.weight(1f), color = content, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    Box(Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClick = ::dismissWtWarning),
                        contentAlignment = Alignment.Center) {
                        XIcon(Icons.Rounded.Close, s(R.string.wt_dismiss), Modifier.size(20.dp), tint = content.copy(alpha = 0.8f))
                    }
                }
                XText(wtWarningBody(), color = content.copy(alpha = 0.85f), fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
                Spacer(Modifier.height(14.dp))
                if (!wtDeps.hasGboardBeta) {
                    TextButton(s(R.string.wt_download_gboard), { openPlayStore("com.google.android.inputmethod.latin") },
                        Modifier.fillMaxWidth(), colors = ButtonDefaults.textButtonColorsPrimary())
                }
                if (!wtDeps.hasGboardBeta && !wtDeps.hasAiCore) Spacer(Modifier.height(8.dp))
                if (!wtDeps.hasAiCore) {
                    TextButton(s(R.string.wt_download_aicore), { openUrl("https://www.apkmirror.com/apk/google-inc/google-ai-services/") },
                        Modifier.fillMaxWidth(), colors = ButtonDefaults.textButtonColorsPrimary())
                }
            }
        }
    }

    @Composable
    private fun XStatus() {
        val colors = MiuixTheme.colorScheme
        val dark = colors.surface.luminance() < 0.5f
        val (container, content) = if (!connected)
            (if (dark) Color(0xFF5C1A1A) else Color(0xFFFFDAD6)) to (if (dark) Color(0xFFFFDAD6) else Color(0xFF6B0F0F))
            else if (dark) Color(0xFF1F4D26) to Color(0xFFB9F0C0) else Color(0xFFC9EFCB) to Color(0xFF14501E)
        Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(top = 12.dp), colors = CardDefaults.defaultColors(container, content),
            onClick = ::openLsposed, showIndication = true) {
            Row(Modifier.padding(horizontal = 20.dp, vertical = 22.dp), verticalAlignment = Alignment.CenterVertically) {
                XIcon(if (connected) Icons.Rounded.CheckCircle else Icons.Rounded.HighlightOff, null, Modifier.size(36.dp), tint = content)
                Spacer(Modifier.width(18.dp))
                Column(Modifier.weight(1f)) {
                    XText(statusTitle(), color = content, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                    XText(statusLine(), color = content, fontSize = 14.sp, modifier = Modifier.padding(top = 2.dp))
                    XText(statusHint(), color = content.copy(alpha = 0.75f), fontSize = 12.sp, modifier = Modifier.padding(top = 10.dp))
                }
            }
        }
    }

    @Composable
    private fun XGroup(title: String?, content: @Composable () -> Unit) {
        if (title != null) SmallTitle(title, Modifier.padding(top = 6.dp))
        Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(top = if (title == null) 6.dp else 0.dp, bottom = 6.dp)) { content() }
    }

    @Composable
    private fun XCommunity() {
        val colors = MiuixTheme.colorScheme
        val textStyles = MiuixTheme.textStyles
        val dark = colors.surface.luminance() < 0.5f
        val githubTileColor = if (dark) Color(0xFF5E6A78) else Color(0xFF2B3137)
        val urlColor = colors.onSurfaceVariantSummary.copy(alpha = colors.onSurfaceVariantSummary.alpha * 0.85f)

        XGroup(s(R.string.g_community)) {
            XLinkRow(
                icon = Icons.Rounded.Forum,
                tileColor = Color(0xFF229ED9),
                title = s(R.string.link_telegram),
                summary = s(R.string.link_telegram_summary),
                onClick = { openUrl(CommunityLinks.TELEGRAM_URL) },
            ) {
                XText(
                    text = CommunityLinks.displayUrl(CommunityLinks.TELEGRAM_URL),
                    fontSize = textStyles.footnote1.fontSize,
                    color = urlColor,
                )
            }
            HorizontalDivider(Modifier.padding(start = 68.dp, end = 16.dp))
            XLinkRow(
                icon = Icons.Rounded.Code,
                tileColor = githubTileColor,
                title = "GitHub",
                summary = s(R.string.link_github_summary),
                onClick = { openUrl(CommunityLinks.GITHUB_URL) },
            ) {
                XText(
                    text = CommunityLinks.displayUrl(CommunityLinks.GITHUB_URL),
                    fontSize = textStyles.footnote1.fontSize,
                    color = urlColor,
                )
            }
        }
    }

    @Composable
    private fun XDonateCard(onDonate: () -> Unit) {
        XGroup(null) {
            XLinkRow(
                icon = Icons.Rounded.Favorite,
                tileColor = Color(0xFFBF3989),
                title = s(R.string.g_donate),
                summary = s(R.string.g_donate_summary),
                onClick = onDonate,
            )
        }
    }

    @Composable
    private fun XDonate() {
        val colors = MiuixTheme.colorScheme
        val textStyles = MiuixTheme.textStyles
        val dark = colors.surface.luminance() < 0.5f
        val warningColor = if (dark) Color(0xFFFFB85C) else Color(0xFF8C4400)
        val urlColor = colors.onSurfaceVariantSummary.copy(alpha = colors.onSurfaceVariantSummary.alpha * 0.85f)

        XGroup(null) {
            XLinkRow(
                icon = Icons.Rounded.CreditCard,
                tileColor = Color(0xFFB26A00),
                title = s(R.string.link_coffee_card),
                summary = s(R.string.link_coffee_card_summary),
                onClick = { openUrl(CommunityLinks.COFFEE_URL) },
            ) {
                XText(
                    text = CommunityLinks.displayUrl(CommunityLinks.COFFEE_URL),
                    fontSize = textStyles.footnote1.fontSize,
                    color = urlColor,
                )
            }
            HorizontalDivider(Modifier.padding(start = 68.dp, end = 16.dp))
            XLinkRow(
                icon = Icons.Rounded.Favorite,
                tileColor = Color(0xFFBF3989),
                title = s(R.string.link_sponsors),
                summary = s(R.string.link_sponsors_summary),
                onClick = { openUrl(CommunityLinks.SPONSORS_URL) },
            ) {
                XText(
                    text = CommunityLinks.displayUrl(CommunityLinks.SPONSORS_URL),
                    fontSize = textStyles.footnote1.fontSize,
                    color = urlColor,
                )
            }
            HorizontalDivider(Modifier.padding(start = 68.dp, end = 16.dp))
            XLinkRow(
                icon = Icons.Rounded.LocalCafe,
                tileColor = Color(0xFF8A5A3B),
                title = s(R.string.link_coffee),
                summary = s(R.string.link_coffee_summary),
                onClick = ::copyDonateAddress,
                isCopyAction = true,
            ) {
                XText(
                    text = CommunityLinks.displayAddress(CommunityLinks.DONATE_USDT_ERC20),
                    fontFamily = FontFamily.Monospace,
                    autoSize = addressSize(textStyles.footnote1.fontSize),
                    maxLines = 2,
                    color = colors.onSurface,
                    modifier = Modifier.padding(top = 4.dp),
                )
                XText(
                    text = s(R.string.link_coffee_warning),
                    fontSize = textStyles.footnote1.fontSize,
                    color = warningColor,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }

    @Composable
    private fun XLinkRow(
        icon: ImageVector,
        tileColor: Color,
        title: String,
        summary: String,
        onClick: () -> Unit,
        isCopyAction: Boolean = false,
        extra: @Composable ColumnScope.() -> Unit = {},
    ) {
        val colors = MiuixTheme.colorScheme
        val textStyles = MiuixTheme.textStyles
        val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl

        BasicComponent(
            startAction = {
                // BasicComponent adds 8 dp after this slot; with 6 dp the text starts at 68 dp, where the dividers start.
                Box(
                    Modifier.padding(end = 6.dp).size(38.dp).squircleBackground(tileColor, 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    XIcon(icon, null, Modifier.size(22.dp), tint = Color.White)
                }
            },
            endActions = {
                if (isCopyAction) {
                    XIcon(
                        imageVector = Icons.Rounded.ContentCopy,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp).align(Alignment.CenterVertically),
                        tint = colors.onSurfaceVariantActions,
                    )
                } else {
                    val arrowModifier = Modifier
                        .size(width = 10.dp, height = 16.dp)
                        .align(Alignment.CenterVertically)
                        .let { if (isRtl) it.graphicsLayer { scaleX = -1f } else it }
                    XIcon(
                        imageVector = MiuixIcons.Basic.ArrowRight,
                        contentDescription = null,
                        modifier = arrowModifier,
                        tint = colors.onSurfaceVariantActions,
                    )
                }
            },
            onClick = onClick,
            role = Role.Button,
        ) {
            XText(
                text = title,
                fontSize = textStyles.headline1.fontSize,
                fontWeight = FontWeight.Medium,
                color = colors.onSurface,
            )
            XText(
                text = summary,
                fontSize = textStyles.body2.fontSize,
                color = colors.onSurfaceVariantSummary,
            )
            extra()
        }
    }

    @Composable
    private fun XRowIcon(icon: ImageVector, enabled: Boolean = true) {
        val colors = MiuixTheme.colorScheme
        XIcon(icon, null, Modifier.padding(end = 16.dp).size(24.dp),
            tint = if (enabled) colors.onSurfaceVariantSummary else colors.disabledOnSecondaryVariant)
    }

    @Composable
    private fun XToggle(icon: ImageVector, title: String, summary: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
        SwitchPreference(checked = checked, onCheckedChange = onChange, title = title, summary = summary,
            startAction = { XRowIcon(icon, enabled) }, enabled = enabled, modifier = Modifier.semantics { role = Role.Switch })
    }

    /** Subtle recessed drawer for expanded sub-options underneath a parent row. */
    @Composable
    private fun XSubContainer(content: @Composable () -> Unit) {
        val divider = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.06f)
        val tint = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.03f)
        Column(Modifier.fillMaxWidth().background(tint)) {
            Box(Modifier.fillMaxWidth().height(1.dp).background(divider))
            Column(Modifier.fillMaxWidth().padding(start = 10.dp)) { content() }
            Box(Modifier.fillMaxWidth().height(1.dp).background(divider))
        }
    }

    /** Master switch row that expands its related options smoothly underneath. */
    @Composable
    private fun XExpandableToggle(t: Toggle, content: @Composable () -> Unit) {
        val sup = isSupported(t)
        val rowEnabled = connected && sup
        val colors = MiuixTheme.colorScheme
        var open by rememberSaveable("xt_${t.key}") { mutableStateOf(false) }
        val turn by animateFloatAsState(if (open) 180f else 0f, label = t.key)
        val on = bool(t)
        BasicComponent(
            modifier = Modifier.semantics {
                stateDescription = if (open) s(R.string.state_expanded) else s(R.string.state_collapsed)
            },
            title = s(t.title),
            titleColor = if (rowEnabled) BasicComponentDefaults.titleColor()
                else BasicComponentDefaults.titleColor(color = colors.disabledOnSurface),
            summary = summaryFor(t),
            summaryColor = if (rowEnabled) BasicComponentDefaults.summaryColor()
                else BasicComponentDefaults.summaryColor(color = colors.disabledOnSecondaryVariant),
            startAction = { XRowIcon(t.icon, rowEnabled) },
            endActions = {
                XIcon(Icons.Rounded.ExpandMore, null, Modifier.padding(end = 8.dp).rotate(turn),
                    tint = if (sup) colors.onSurfaceVariantActions else colors.disabledOnSecondaryVariant)
                Switch(on, { set(t, it) }, Modifier.semantics { contentDescription = s(t.title) }, enabled = rowEnabled)
            },
            enabled = sup,
            onClick = { open = !open })
        AnimatedVisibility(open, enter = expandVertically(expandFrom = Alignment.Top) + fadeIn(),
            exit = shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut()) {
            XSubContainer(content)
        }
    }

    /** Category row that expands a group of related options smoothly underneath. */
    @Composable
    private fun XExpandableSection(
        key: String,
        icon: ImageVector,
        title: String,
        summary: String,
        content: @Composable () -> Unit
    ) {
        var open by rememberSaveable(key) { mutableStateOf(false) }
        val turn by animateFloatAsState(if (open) 180f else 0f, label = key)
        BasicComponent(
            modifier = Modifier.semantics {
                stateDescription = if (open) s(R.string.state_expanded) else s(R.string.state_collapsed)
            },
            title = title, summary = summary,
            startAction = { XRowIcon(icon, true) },
            endActions = {
                XIcon(Icons.Rounded.ExpandMore, null, Modifier.rotate(turn),
                    tint = MiuixTheme.colorScheme.onSurfaceVariantActions)
            },
            onClick = { open = !open })
        AnimatedVisibility(open, enter = expandVertically(expandFrom = Alignment.Top) + fadeIn(),
            exit = shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut()) {
            XSubContainer(content)
        }
    }

    @Composable
    private fun XSlider(icon: ImageVector, title: String, unit: String, value: Int, range: IntRange, enabled: Boolean,
                        onDone: (Int, (Int) -> Unit) -> Unit) {
        val minF = range.first.toFloat()
        val maxF = range.last.toFloat()
        val span = (maxF - minF).coerceAtLeast(0f)
        val clamped = value.coerceIn(range.first, range.last).toFloat()
        var current by remember { mutableFloatStateOf(clamped) }
        var isDragging by remember { mutableStateOf(false) }
        LaunchedEffect(clamped) {
            if (!isDragging) current = clamped
        }
        val currentOnDone by rememberUpdatedState(onDone)
        val colors = MiuixTheme.colorScheme
        val titleColor = if (enabled) colors.onSurface else colors.disabledOnSurface
        val valueColor = if (enabled) colors.onSurfaceVariantSummary else colors.disabledOnSecondaryVariant
        val trackBg = if (enabled) colors.sliderBackground else colors.disabledSecondary
        val activeColor = if (enabled) colors.primary else colors.disabledPrimarySlider
        val thumbColor = if (enabled) colors.onPrimary else colors.disabledOnPrimary
        val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
        val haptic = LocalHapticFeedback.current
        val trackHeight = 28.dp
        val trackRadiusPx = with(LocalDensity.current) { (trackHeight / 2).toPx() }
        val thumbScale by animateFloatAsState(if (isDragging) 1.08f else 1f, label = "thumbScale")
        val fraction = if (span > 0f) ((current - minF) / span).coerceIn(0f, 1f) else 0f

        fun xToValue(x: Float, widthPx: Int): Float {
            if (span <= 0f || widthPx <= 0) return minF
            val r = trackRadiusPx.coerceAtMost(widthPx / 2f)
            val usable = (widthPx - 2f * r).coerceAtLeast(1f)
            val visual = ((x - r) / usable).coerceIn(0f, 1f)
            val frac = if (isRtl) 1f - visual else visual
            return (minF + frac * span).coerceIn(minF, maxF)
        }

        Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                XRowIcon(icon, enabled)
                XText(title, Modifier.weight(1f), color = titleColor, fontSize = 17.sp)
                XText("${current.roundToInt()}$unit", color = valueColor, fontSize = 14.sp)
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 40.dp)
                    .height(48.dp)
                    .semantics(mergeDescendants = true) {
                        contentDescription = title
                        if (!enabled) disabled()
                        progressBarRangeInfo = ProgressBarRangeInfo(current, minF..maxF)
                        stateDescription = "${current.roundToInt()}$unit"
                        setProgress { target ->
                            if (!enabled) return@setProgress false
                            val nextInt = target.coerceIn(minF, maxF).roundToInt()
                            current = nextInt.toFloat()
                            currentOnDone(nextInt) { restored ->
                                current = restored.coerceIn(range.first, range.last).toFloat()
                            }
                            true
                        }
                    }
                    .pointerInput(enabled, range, isRtl, trackRadiusPx) {
                        if (!enabled) return@pointerInput
                        val touchSlop = viewConfiguration.touchSlop
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = true)
                            val startInt = current.roundToInt()
                            val pointerId = down.id
                            var dragging = false
                            var committed = false
                            var latest = current
                            var lastHapticInt = startInt
                            try {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                                    if (!change.pressed) {
                                        if (dragging) {
                                            change.consume()
                                            committed = true
                                        } else if (!change.isConsumed) {
                                            latest = xToValue(down.position.x, size.width)
                                            current = latest
                                            val tapInt = latest.roundToInt()
                                            if (tapInt != startInt && (tapInt == range.first || tapInt == range.last)) {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            }
                                            change.consume()
                                            committed = true
                                        }
                                        break
                                    }
                                    if (!dragging) {
                                        if (change.isConsumed) break
                                        val dx = change.position.x - down.position.x
                                        val dy = change.position.y - down.position.y
                                        if (abs(dy) > touchSlop && abs(dy) > abs(dx)) {
                                            break
                                        }
                                        if (abs(dx) > touchSlop && abs(dx) >= abs(dy)) {
                                            dragging = true
                                            isDragging = true
                                            latest = xToValue(change.position.x, size.width)
                                            current = latest
                                            val curInt = latest.roundToInt()
                                            if (curInt != lastHapticInt) {
                                                if (curInt == range.first || curInt == range.last) {
                                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                }
                                                lastHapticInt = curInt
                                            }
                                            change.consume()
                                        }
                                    } else {
                                        latest = xToValue(change.position.x, size.width)
                                        current = latest
                                        val curInt = latest.roundToInt()
                                        if (curInt != lastHapticInt) {
                                            if (curInt == range.first || curInt == range.last) {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            }
                                            lastHapticInt = curInt
                                        }
                                        change.consume()
                                    }
                                }
                            } finally {
                                isDragging = false
                                if (committed) {
                                    val finalInt = latest.roundToInt()
                                    current = finalInt.toFloat()
                                    if (finalInt != startInt) {
                                        currentOnDone(finalInt) { restored ->
                                            current = restored.coerceIn(range.first, range.last).toFloat()
                                        }
                                    }
                                } else if (dragging) {
                                    current = startInt.toFloat()
                                }
                            }
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Canvas(
                    Modifier
                        .fillMaxWidth()
                        .height(trackHeight)
                        .clip(CircleShape)
                        .background(trackBg)
                ) {
                    val r = size.height / 2f
                    val usable = (size.width - 2f * r).coerceAtLeast(0f)
                    val visual = if (isRtl) 1f - fraction else fraction
                    val thumbX = r + visual * usable
                    drawLine(
                        color = activeColor,
                        start = Offset(if (isRtl) size.width else 0f, r),
                        end = Offset(thumbX, r),
                        strokeWidth = size.height,
                        cap = StrokeCap.Round
                    )
                    drawCircle(
                        color = thumbColor,
                        radius = r * 0.72f * thumbScale,
                        center = Offset(thumbX, r)
                    )
                }
            }
        }
    }

    // ------------------------------------------------------------------ Material 3 Expressive style

    @Composable
    private fun MaterialScreen(tab: Int, onTab: (Int) -> Unit, onDonate: () -> Unit) {
        val bar = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(rememberTopAppBarState())
        LaunchedEffect(tab) {
            bar.state.heightOffset = 0f
            bar.state.contentOffset = 0f
        }
        val backdrop = rememberLayerBackdrop()
        val background = MaterialTheme.colorScheme.surfaceContainer
        val dir = LocalLayoutDirection.current
        MScaffold(
            modifier = Modifier.nestedScroll(bar.nestedScrollConnection),
            containerColor = background,
            contentWindowInsets = WindowInsets.safeDrawing,
            topBar = {
                LargeFlexibleTopAppBar(
                    title = { MText(if (tab == 0) title else s(R.string.tab_settings)) },
                    subtitle = { MText(if (tab == 0) subtitle else title) },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = background, scrolledContainerColor = background),
                    windowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
                    scrollBehavior = bar)
            }
        ) { padding ->
            Box(Modifier.fillMaxSize()) {
                key(tab) {
                    Box(
                        Modifier.fillMaxSize()
                            // Before the padding: the folding top bar moves the padded box, the glass below would keep the old place
                            .then(if (look.blur) Modifier.layerBackdrop(backdrop).background(background) else Modifier)
                            .padding(
                                start = padding.calculateStartPadding(dir),
                                top = padding.calculateTopPadding(),
                                end = padding.calculateEndPadding(dir)
                            )
                            .verticalScroll(rememberScrollState()),
                        contentAlignment = Alignment.TopCenter
                    ) {
                        Column(Modifier.widthIn(max = 680.dp).fillMaxWidth().padding(horizontal = 16.dp)) {
                            Spacer(Modifier.height(12.dp))
                            if (tab == 0) {
                                if (showWtWarning()) {
                                    MWtWarning()
                                    Spacer(Modifier.height(12.dp))
                                }
                                MStatus()
                                MGroup(s(R.string.g_glass_visual)) {
                                    MExpandableToggle(0, 4, T_GLASS) {
                                        val glassOn = connected && bool(T_GLASS)
                                        MToggle(0, 4, T_BAR_GLASS.icon, s(T_BAR_GLASS.title), summaryFor(T_BAR_GLASS),
                                            bool(T_BAR_GLASS), glassOn && isSupported(T_BAR_GLASS)) { set(T_BAR_GLASS, it) }
                                        MToggle(1, 4, T_GLASS_THEME.icon, s(T_GLASS_THEME.title), summaryFor(T_GLASS_THEME),
                                            bool(T_GLASS_THEME), connected) { set(T_GLASS_THEME, it) }
                                        MSlider(2, 4, Icons.Rounded.Opacity, s(R.string.opacity), "%", opacity(), 0..100, glassOn) { v, onFail ->
                                            setInt(Prefs.GLASS_OPACITY, v, false, onFail)
                                        }
                                        MSlider(3, 4, Icons.Rounded.Grain, s(R.string.blur_strength), "", blurRadius(), 0..Prefs.MAX_GLASS_BLUR, glassOn) { v, onFail ->
                                            setInt(Prefs.GLASS_BLUR, v, true, onFail)
                                        }
                                    }
                                    MExpandableToggle(1, 4, T_LIQUID_KEYS) {
                                        val liquidOn = connected && bool(T_LIQUID_KEYS)
                                        val contourOn = liquidOn && bool(T_KEY_CONTOUR)
                                        MToggle(0, 6, T_KEY_CONTOUR.icon, s(T_KEY_CONTOUR.title), summaryFor(T_KEY_CONTOUR),
                                            bool(T_KEY_CONTOUR), liquidOn) { set(T_KEY_CONTOUR, it) }
                                        MSlider(1, 6, Icons.Rounded.Tune, s(R.string.contour_intensity_title), "%",
                                            contourIntensity(), 0..100, contourOn) { v, onFail ->
                                            setInt(Prefs.CONTOUR_INTENSITY, v, false, onFail)
                                        }
                                        MSlider(2, 6, Icons.Rounded.RoundedCorner, s(R.string.key_corner_title), " dp",
                                            keyCornerDp(), 4..24, liquidOn) { v, onFail ->
                                            setInt(Prefs.KEY_CORNER_DP, v, false, onFail)
                                        }
                                        MToggle(3, 6, T_GLASS_POPUPS.icon, s(T_GLASS_POPUPS.title), summaryFor(T_GLASS_POPUPS),
                                            bool(T_GLASS_POPUPS), connected) { set(T_GLASS_POPUPS, it) }
                                        MChoiceRow(4, 6, Icons.Rounded.ColorLens, s(R.string.enter_accent_title),
                                            ENTER_ACCENT_OPTIONS, enterAccentMode(), connected && (bool(T_LIQUID_KEYS) || bool(T_GLASS))) {
                                            setInt(Prefs.ENTER_ACCENT_MODE, it, false)
                                        }
                                        MChoiceRow(5, 6, Icons.Rounded.SpaceBar, s(R.string.spacebar_style_title),
                                            SPACEBAR_STYLE_OPTIONS, spacebarStyle(), connected) {
                                            setSpacebarStyle(it)
                                        }
                                    }
                                    MExpandableSection(2, 4, "m_sec_motion", Icons.Rounded.TouchApp, s(R.string.sec_motion),
                                        sectionSummary(SEC_MOTION_ITEMS)) {
                                        MToggle(0, 3, T_SPRING_PRESS.icon, s(T_SPRING_PRESS.title), summaryFor(T_SPRING_PRESS),
                                            bool(T_SPRING_PRESS), connected) { set(T_SPRING_PRESS, it) }
                                        MChoiceRow(1, 3, Icons.Rounded.Speed, s(R.string.spring_strength_title),
                                            SPRING_STRENGTH_OPTIONS, springStrength(), connected && bool(T_SPRING_PRESS)) {
                                            setInt(Prefs.SPRING_STRENGTH, it, false)
                                        }
                                        MToggle(2, 3, T_TOUCH_GLOW.icon, s(T_TOUCH_GLOW.title), summaryFor(T_TOUCH_GLOW),
                                            bool(T_TOUCH_GLOW), connected && bool(T_LIQUID_KEYS)) { set(T_TOUCH_GLOW, it) }
                                    }
                                    MExpandableSection(3, 4, "m_sec_icons_layout", Icons.Rounded.AutoFixHigh, s(R.string.sec_icons_layout),
                                        sectionSummary(SEC_ICONS_LAYOUT_ITEMS)) {
                                        MToggle(0, 5, T_VECTOR_ICONS.icon, s(T_VECTOR_ICONS.title), summaryFor(T_VECTOR_ICONS),
                                            bool(T_VECTOR_ICONS), connected) { set(T_VECTOR_ICONS, it) }
                                        MToggle(1, 5, T_WT_GRADIENT.icon, s(T_WT_GRADIENT.title), summaryFor(T_WT_GRADIENT),
                                            bool(T_WT_GRADIENT), connected && bool(T_VECTOR_ICONS)) { set(T_WT_GRADIENT, it) }
                                        MToggle(2, 5, T_HIDE_SUB_LABELS.icon, s(T_HIDE_SUB_LABELS.title), summaryFor(T_HIDE_SUB_LABELS),
                                            bool(T_HIDE_SUB_LABELS), connected) { set(T_HIDE_SUB_LABELS, it) }
                                        MToggle(3, 5, T_RIGHT_TOOLBAR.icon, s(T_RIGHT_TOOLBAR.title), summaryFor(T_RIGHT_TOOLBAR),
                                            bool(T_RIGHT_TOOLBAR), connected) { set(T_RIGHT_TOOLBAR, it) }
                                        MSlider(4, 5, Icons.Rounded.FormatSize, s(R.string.key_font_scale_title), "%",
                                            keyFontScale(), 80..130, connected) { v, onFail ->
                                            setInt(Prefs.KEY_FONT_SCALE, v, false, onFail)
                                        }
                                    }
                                }
                                MGroup(s(R.string.g_bar_clipboard)) {
                                    val barSupported = isSupported(T_KASHI_BAR)
                                    val showFull = !hidden(T_FULLSCREEN)
                                    val showClip = caps.supportsXiaomiClipboardPanel
                                    val barCount = (if (barSupported) 1 else 2) + (if (showFull) 1 else 0) + (if (showClip) 1 else 0)
                                    var bIdx = 0
                                    if (barSupported) {
                                        MExpandableToggle(bIdx++, barCount, T_KASHI_BAR) {
                                            MToggle(0, 3, T_COMPACT_BAR.icon, s(T_COMPACT_BAR.title), summaryFor(T_COMPACT_BAR),
                                                bool(T_COMPACT_BAR), connected && isSupported(T_COMPACT_BAR)) { set(T_COMPACT_BAR, it) }
                                            MSlider(1, 3, Icons.Rounded.Height, s(R.string.compact_height_title), " dp",
                                                compactBarHeight(), Prefs.MIN_COMPACT_BAR_DP..Prefs.MAX_COMPACT_BAR_DP,
                                                connected && isSupported(T_COMPACT_BAR) && bool(T_COMPACT_BAR)) { v, onFail ->
                                                setInt(Prefs.COMPACT_BAR_DP, v, false, onFail)
                                            }
                                            MSlider(2, 3, Icons.Rounded.VerticalAlignTop, s(R.string.padding_title), " dp",
                                                bottomPadding(), 0..Prefs.MAX_BOTTOM_PADDING, connected) { v, onFail ->
                                                setInt(Prefs.BOTTOM_PADDING, v, false, onFail)
                                            }
                                        }
                                    } else {
                                        MToggle(bIdx++, barCount, T_KASHI_BAR.icon, s(T_KASHI_BAR.title), summaryFor(T_KASHI_BAR),
                                            false, false) { }
                                        MSlider(bIdx++, barCount, Icons.Rounded.VerticalAlignTop, s(R.string.padding_title), " dp",
                                            bottomPadding(), 0..Prefs.MAX_BOTTOM_PADDING, connected) { v, onFail ->
                                            setInt(Prefs.BOTTOM_PADDING, v, false, onFail)
                                        }
                                    }
                                    if (showFull) {
                                        MExpandableToggle(bIdx++, barCount, T_FULLSCREEN) {
                                            MToggle(0, 1, T_SINK.icon, s(T_SINK.title), summaryFor(T_SINK),
                                                bool(T_SINK), connected && bool(T_FULLSCREEN) && isSupported(T_SINK)) { set(T_SINK, it) }
                                        }
                                    }
                                    if (showClip) {
                                        MExpandableSection(bIdx, barCount, "m_sec_clipboard", Icons.Rounded.ContentPaste,
                                            s(R.string.sec_clipboard), clipboardSectionSummary()) {
                                            if (barOn()) {
                                                MClipboardLimitRow(0, 3)
                                                MToggle(1, 3, T_CLIP_GROUPS.icon, s(T_CLIP_GROUPS.title), summaryFor(T_CLIP_GROUPS),
                                                    bool(T_CLIP_GROUPS), connected) { set(T_CLIP_GROUPS, it) }
                                                MToggle(2, 3, T_CLIP_GROUP_REMEMBER.icon, s(T_CLIP_GROUP_REMEMBER.title), summaryFor(T_CLIP_GROUP_REMEMBER),
                                                    bool(T_CLIP_GROUP_REMEMBER), connected && bool(T_CLIP_GROUPS)) { set(T_CLIP_GROUP_REMEMBER, it) }
                                            } else {
                                                val clipVisible = SEC_CLIPBOARD_ITEMS.filterNot(::hidden)
                                                clipVisible.forEachIndexed { ci, k ->
                                                    MToggle(ci, clipVisible.size, k.icon, s(k.title), summaryFor(k), bool(k),
                                                        connected && isSupported(k) && parentOn(k)) { set(k, it) }
                                                }
                                            }
                                        }
                                    }
                                }
                                MGroup(s(R.string.g_gboard)) {
                                    MExpandableSection(0, 5, "m_sec_writing", Icons.Rounded.AutoAwesome, s(R.string.sec_writing),
                                        sectionSummary(SEC_WRITING_ITEMS)) {
                                        val showKeyRow = bool(T_TRANSLATE_AI) || bool(T_QUICK_ACTIONS)
                                        val writingCount = SEC_WRITING_ITEMS.size + if (showKeyRow) 1 else 0
                                        var wi = 0
                                        SEC_WRITING_ITEMS.forEach { k ->
                                            MToggle(wi++, writingCount, k.icon, s(k.title), summaryFor(k), bool(k),
                                                connected && isSupported(k) && parentOn(k)) { set(k, it) }
                                            if (k == T_QUICK_ACTIONS && showKeyRow) {
                                                MItem(
                                                    wi++, writingCount, Icons.Rounded.Key, s(R.string.translate_key_title),
                                                    connected, ::openTranslateKeyDialog,
                                                    trailing = { MIcon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null) },
                                                    supporting = { MText(translateKeySummary()) }
                                                )
                                            }
                                        }
                                    }
                                    MExpandableSection(1, 5, "m_sec_voice", Icons.Rounded.Mic, s(R.string.sec_voice),
                                        sectionSummary(SEC_VOICE_ITEMS)) {
                                        SEC_VOICE_ITEMS.forEachIndexed { vi, k ->
                                            MToggle(vi, SEC_VOICE_ITEMS.size, k.icon, s(k.title), summaryFor(k), bool(k),
                                                connected && isSupported(k) && parentOn(k)) { set(k, it) }
                                        }
                                    }
                                    MExpandableSection(2, 5, "m_sec_emoji", Icons.Rounded.EmojiEmotions, s(R.string.sec_emoji),
                                        sectionSummary(SEC_EMOJI_ITEMS)) {
                                        SEC_EMOJI_ITEMS.forEachIndexed { ei, k ->
                                            MToggle(ei, SEC_EMOJI_ITEMS.size, k.icon, s(k.title), summaryFor(k), bool(k),
                                                connected && isSupported(k)) { set(k, it) }
                                        }
                                    }
                                    MExpandableSection(3, 5, "m_sec_gestures", Icons.Rounded.SwipeDown, s(R.string.sec_gestures),
                                        sectionSummary(SEC_GESTURES_ITEMS)) {
                                        SEC_GESTURES_ITEMS.forEachIndexed { gi, k ->
                                            MToggle(gi, SEC_GESTURES_ITEMS.size, k.icon, s(k.title), summaryFor(k), bool(k),
                                                connected && isSupported(k)) { set(k, it) }
                                        }
                                    }
                                    MExpandableSection(4, 5, "m_sec_more_gboard", Icons.Rounded.Tune, s(R.string.sec_more_gboard),
                                        sectionSummary(SEC_MORE_GBOARD_ITEMS)) {
                                        val moreVisible = SEC_MORE_GBOARD_ITEMS.filterNot(::hidden)
                                        moreVisible.forEachIndexed { mi, k ->
                                            MToggle(mi, moreVisible.size, k.icon, s(k.title), summaryFor(k), bool(k),
                                                connected && isSupported(k)) { set(k, it) }
                                        }
                                    }
                                }
                                MGroup(s(R.string.g_actions)) {
                                    MRow(0, 3, Icons.Rounded.Style, s(R.string.theme_apply_title), s(R.string.theme_apply_summary), ::applyTheme)
                                    MRow(1, 3, Icons.Rounded.RestartAlt, s(R.string.reload_title), s(R.string.reload_summary), ::reload)
                                    MRow(2, 3, Icons.Rounded.PowerSettingsNew, s(R.string.soft_title),
                                        s(R.string.soft_summary)) { confirmReboot = true }
                                }
                                MDonateCard(onDonate)
                                MCommunity()
                            } else {
                                MGroup(s(R.string.g_look)) {
                                    val (icon, label) = themeLabel()
                                    MLanguageRow(0, 5)
                                    MRow(1, 5, icon, s(R.string.theme), label) { applyLook(look.copy(theme = (look.theme + 1) % 3)) }
                                    MToggle(2, 5, Icons.Rounded.Palette, s(R.string.hyper_title), s(R.string.hyper_summary), false, true) { applyLook(look.copy(hyper = it)) }
                                    MToggle(3, 5, Icons.Rounded.Wallpaper, s(R.string.monet_title), s(R.string.monet_summary), look.monet, true) { applyLook(look.copy(monet = it)) }
                                    MToggle(4, 5, Icons.Rounded.BlurOn, s(R.string.blur_title), s(R.string.blur_summary), look.blur, true) { applyLook(look.copy(blur = it)) }
                                }
                                MGroup(s(R.string.g_app)) {
                                    MRow(0, 2, Icons.Rounded.Extension, s(R.string.open_lsposed), s(R.string.open_lsposed_summary), ::openLsposed)
                                    MStaticRow(1, 2, Icons.Rounded.Info, "XGboard ${BuildConfig.VERSION_NAME}", s(R.string.about_summary))
                                }
                            }
                            Spacer(Modifier.height(112.dp + padding.calculateBottomPadding()))
                        }
                    }
                }
                MTabs(tab, onTab, if (look.blur) backdrop else null, Modifier.align(Alignment.BottomCenter))
            }
        }
        if (confirmReboot) AlertDialog(
            onDismissRequest = { confirmReboot = false },
            shape = MaterialTheme.shapes.extraLarge,
            icon = { MIcon(Icons.Rounded.RestartAlt, null) },
            title = { MText(s(R.string.soft_title)) },
            text = { MText(s(R.string.soft_message)) },
            confirmButton = { MTextButton(onClick = { confirmReboot = false; softReboot() }) { MText(s(R.string.soft_confirm)) } },
            dismissButton = { MTextButton(onClick = { confirmReboot = false }) { MText(s(R.string.cancel)) } })
        MTranslateKeyDialog()
    }

    @Composable
    private fun MSubPage(pageTitle: String, onBack: () -> Unit, content: @Composable () -> Unit) {
        val bar = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(rememberTopAppBarState())
        val background = MaterialTheme.colorScheme.surfaceContainer
        val dir = LocalLayoutDirection.current
        MScaffold(
            modifier = Modifier.nestedScroll(bar.nestedScrollConnection),
            containerColor = background,
            contentWindowInsets = WindowInsets.safeDrawing,
            topBar = {
                LargeFlexibleTopAppBar(
                    title = { MText(pageTitle) },
                    subtitle = { MText(title) },
                    navigationIcon = {
                        MIconButton(onClick = onBack) {
                            MIcon(Icons.AutoMirrored.Rounded.ArrowBack, s(R.string.back))
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = background, scrolledContainerColor = background),
                    windowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
                    scrollBehavior = bar)
            }
        ) { padding ->
            Box(
                Modifier.fillMaxSize()
                    .padding(
                        start = padding.calculateStartPadding(dir),
                        top = padding.calculateTopPadding(),
                        end = padding.calculateEndPadding(dir)
                    )
                    .verticalScroll(rememberScrollState()),
                contentAlignment = Alignment.TopCenter
            ) {
                Column(Modifier.widthIn(max = 680.dp).fillMaxWidth().padding(horizontal = 16.dp)) {
                    Spacer(Modifier.height(12.dp))
                    content()
                    Spacer(Modifier.height(24.dp + padding.calculateBottomPadding()))
                }
            }
        }
    }

    @Composable
    private fun MTranslateKeyDialog() {
        if (!showTranslateKeyDialog || !prefsLoaded) return
        key(translateDialogSession) {
            var keyInput by remember { mutableStateOf(translateKey()) }
            var urlInput by rememberSaveable { mutableStateOf(translateUrl()) }
            var modelInput by rememberSaveable { mutableStateOf(translateModel()) }
            var showOther by rememberSaveable {
                mutableStateOf(translateUrl().isNotBlank() || translateModel().isNotBlank())
            }
            AlertDialog(
                onDismissRequest = { showTranslateKeyDialog = false },
                // The buttons stay above the keyboard and the text above them scrolls.
                modifier = Modifier.safeDrawingPadding(),
                properties = DialogProperties(decorFitsSystemWindows = false),
                shape = MaterialTheme.shapes.extraLarge,
                icon = { MIcon(Icons.Rounded.Key, null) },
                title = { MText(s(R.string.translate_key_title)) },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        MText(s(R.string.translate_key_message))
                        Spacer(Modifier.height(12.dp))
                        OutlinedTextField(
                            value = keyInput,
                            onValueChange = { keyInput = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { MText(s(R.string.translate_key_hint)) },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Password,
                                autoCorrectEnabled = false
                            ),
                            trailingIcon = {
                                MIconButton(onClick = { pasteKey()?.let { keyInput = it } }) {
                                    MIcon(Icons.Rounded.ContentPaste, s(R.string.paste))
                                }
                            }
                        )
                        Spacer(Modifier.height(6.dp))
                        MTextButton(onClick = ::openTranslateKeyPage) {
                            MText(s(R.string.translate_key_get))
                        }
                        if (!showOther) {
                            MTextButton(onClick = { showOther = true }) {
                                MText(s(R.string.translate_other))
                            }
                        } else {
                            Spacer(Modifier.height(6.dp))
                            OutlinedTextField(
                                value = urlInput,
                                onValueChange = { urlInput = it },
                                modifier = Modifier.fillMaxWidth(),
                                label = { MText(s(R.string.translate_url_hint)) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Uri,
                                    autoCorrectEnabled = false
                                )
                            )
                            Spacer(Modifier.height(10.dp))
                            OutlinedTextField(
                                value = modelInput,
                                onValueChange = { modelInput = it },
                                modifier = Modifier.fillMaxWidth(),
                                label = { MText(s(R.string.translate_model_hint)) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false)
                            )
                        }
                    }
                },
                confirmButton = {
                    MTextButton(onClick = { saveTranslateSettings(keyInput, urlInput, modelInput) }) {
                        MText(s(R.string.save))
                    }
                },
                dismissButton = {
                    MTextButton(onClick = { showTranslateKeyDialog = false }) {
                        MText(s(R.string.cancel))
                    }
                }
            )
        }
    }

    @Composable
    private fun MTabs(selected: Int, onSelect: (Int) -> Unit, backdrop: LayerBackdrop?, modifier: Modifier) {
        val pill = MaterialTheme.colorScheme.surfaceContainerHighest
        val glass = if (backdrop == null) Modifier else Modifier.clip(CircleShape).textureBlur(backdrop, CircleShape, 25f,
            colors = BlurColors(blendColors = listOf(BlendColorEntry(pill.copy(alpha = 0.6f)))))
            .border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f), CircleShape)
        Surface(modifier.navigationBarsPadding().padding(bottom = 16.dp).then(glass), shape = CircleShape,
            color = if (backdrop == null) pill else Color.Transparent, shadowElevation = if (backdrop == null) 6.dp else 0.dp) {
            Row(Modifier.padding(6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf(Icons.Rounded.Home to s(R.string.tab_home), Icons.Rounded.Settings to s(R.string.tab_settings)).forEachIndexed { index, (icon, label) ->
                    val active = index == selected
                    Surface(onClick = { onSelect(index) }, shape = CircleShape,
                        color = if (active) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
                        contentColor = if (active) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.semantics { this.selected = active }) {
                        Row(Modifier.padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            MIcon(icon, null, Modifier.size(22.dp))
                            Spacer(Modifier.width(8.dp))
                            MText(label, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun MWtWarning() {
        val scheme = MaterialTheme.colorScheme
        val dark = scheme.surface.luminance() < 0.5f
        val (container, content) = if (dark) Color(0xFF4A3500) to Color(0xFFFFE08C) else Color(0xFFFFEFC7) to Color(0xFF5D3F00)
        Surface(Modifier.fillMaxWidth(), color = container, contentColor = content, shape = MaterialTheme.shapes.extraLarge) {
            Column(Modifier.padding(horizontal = 24.dp, vertical = 20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    MIcon(Icons.Rounded.WarningAmber, null, Modifier.size(28.dp))
                    Spacer(Modifier.width(12.dp))
                    MText(s(R.string.wt_req_title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    Box(Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClick = ::dismissWtWarning),
                        contentAlignment = Alignment.Center) {
                        MIcon(Icons.Rounded.Close, s(R.string.wt_dismiss), Modifier.size(20.dp), tint = content.copy(alpha = 0.8f))
                    }
                }
                MText(wtWarningBody(), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp).alpha(0.85f))
                Spacer(Modifier.height(14.dp))
                if (!wtDeps.hasGboardBeta) {
                    Button(onClick = { openPlayStore("com.google.android.inputmethod.latin") }, modifier = Modifier.fillMaxWidth()) {
                        MText(s(R.string.wt_download_gboard))
                    }
                }
                if (!wtDeps.hasGboardBeta && !wtDeps.hasAiCore) Spacer(Modifier.height(8.dp))
                if (!wtDeps.hasAiCore) {
                    Button(onClick = { openUrl("https://www.apkmirror.com/apk/google-inc/google-ai-services/") }, modifier = Modifier.fillMaxWidth()) {
                        MText(s(R.string.wt_download_aicore))
                    }
                }
            }
        }
    }

    @Composable
    private fun MStatus() {
        val scheme = MaterialTheme.colorScheme
        val dark = scheme.surface.luminance() < 0.5f
        val (container, content) = if (!connected) scheme.errorContainer to scheme.onErrorContainer
            else if (dark) Color(0xFF1F4D26) to Color(0xFFB9F0C0) else Color(0xFFC9EFCB) to Color(0xFF14501E)
        Surface(onClick = ::openLsposed, modifier = Modifier.fillMaxWidth(), color = container, contentColor = content,
            shape = MaterialTheme.shapes.extraLarge) {
            Row(Modifier.padding(horizontal = 24.dp, vertical = 22.dp), verticalAlignment = Alignment.CenterVertically) {
                MIcon(if (connected) Icons.Rounded.CheckCircle else Icons.Rounded.HighlightOff, null, Modifier.size(36.dp))
                Spacer(Modifier.width(20.dp))
                Column(Modifier.weight(1f)) {
                    MText(statusTitle(), style = MaterialTheme.typography.titleLarge)
                    MText(statusLine(), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 2.dp))
                    MText(statusHint(), style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 10.dp).alpha(0.75f))
                }
            }
        }
    }

    @Composable
    private fun MGroup(title: String?, content: @Composable () -> Unit) {
        Column(Modifier.padding(top = 24.dp)) {
            if (title != null) {
                MText(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 16.dp, bottom = 8.dp))
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) { content() }
        }
    }

    @Composable
    private fun MCommunity() {
        val scheme = MaterialTheme.colorScheme
        val dark = scheme.surface.luminance() < 0.5f
        val githubTileColor = if (dark) Color(0xFF5E6A78) else Color(0xFF2B3137)
        val urlColor = scheme.onSurfaceVariant.copy(alpha = scheme.onSurfaceVariant.alpha * 0.85f)
        val bodySmall = MaterialTheme.typography.bodySmall

        MGroup(s(R.string.g_community)) {
            MItem(
                0, 2, Icons.Rounded.Forum, s(R.string.link_telegram), true,
                { openUrl(CommunityLinks.TELEGRAM_URL) },
                tile = Color(0xFF229ED9),
                trailing = { MIcon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null) },
                supporting = {
                    Column {
                        MText(s(R.string.link_telegram_summary))
                        MText(
                            CommunityLinks.displayUrl(CommunityLinks.TELEGRAM_URL),
                            style = bodySmall,
                            color = urlColor,
                        )
                    }
                },
            )
            MItem(
                1, 2, Icons.Rounded.Code, "GitHub", true,
                { openUrl(CommunityLinks.GITHUB_URL) },
                tile = githubTileColor,
                trailing = { MIcon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null) },
                supporting = {
                    Column {
                        MText(s(R.string.link_github_summary))
                        MText(
                            CommunityLinks.displayUrl(CommunityLinks.GITHUB_URL),
                            style = bodySmall,
                            color = urlColor,
                        )
                    }
                },
            )
        }
    }

    @Composable
    private fun MDonateCard(onDonate: () -> Unit) {
        MGroup(null) {
            MItem(
                0, 1, Icons.Rounded.Favorite, s(R.string.g_donate), true,
                onDonate,
                tile = Color(0xFFBF3989),
                trailing = { MIcon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null) },
                supporting = { MText(s(R.string.g_donate_summary)) },
            )
        }
    }

    @Composable
    private fun MDonate() {
        val scheme = MaterialTheme.colorScheme
        val dark = scheme.surface.luminance() < 0.5f
        val warningColor = if (dark) Color(0xFFFFB85C) else Color(0xFF8C4400)
        val urlColor = scheme.onSurfaceVariant.copy(alpha = scheme.onSurfaceVariant.alpha * 0.85f)
        val bodySmall = MaterialTheme.typography.bodySmall

        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            MItem(
                0, 3, Icons.Rounded.CreditCard, s(R.string.link_coffee_card), true,
                { openUrl(CommunityLinks.COFFEE_URL) },
                tile = Color(0xFFB26A00),
                trailing = { MIcon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null) },
                supporting = {
                    Column {
                        MText(s(R.string.link_coffee_card_summary))
                        MText(
                            CommunityLinks.displayUrl(CommunityLinks.COFFEE_URL),
                            style = bodySmall,
                            color = urlColor,
                        )
                    }
                },
            )
            MItem(
                1, 3, Icons.Rounded.Favorite, s(R.string.link_sponsors), true,
                { openUrl(CommunityLinks.SPONSORS_URL) },
                tile = Color(0xFFBF3989),
                trailing = { MIcon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null) },
                supporting = {
                    Column {
                        MText(s(R.string.link_sponsors_summary))
                        MText(
                            CommunityLinks.displayUrl(CommunityLinks.SPONSORS_URL),
                            style = bodySmall,
                            color = urlColor,
                        )
                    }
                },
            )
            MItem(
                2, 3, Icons.Rounded.LocalCafe, s(R.string.link_coffee), true,
                ::copyDonateAddress,
                tile = Color(0xFF8A5A3B),
                trailing = { MIcon(Icons.Rounded.ContentCopy, null, Modifier.size(20.dp)) },
                supporting = {
                    Column {
                        MText(s(R.string.link_coffee_summary))
                        MText(
                            CommunityLinks.displayAddress(CommunityLinks.DONATE_USDT_ERC20),
                            style = bodySmall,
                            fontFamily = FontFamily.Monospace,
                            autoSize = addressSize(bodySmall.fontSize),
                            maxLines = 2,
                            color = scheme.onSurface,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                        MText(
                            s(R.string.link_coffee_warning),
                            style = bodySmall,
                            color = warningColor,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                },
            )
        }
    }

    @Composable
    private fun MItem(index: Int, count: Int, icon: ImageVector, title: String, enabled: Boolean, onClick: () -> Unit,
                      modifier: Modifier = Modifier, dimmed: Boolean = !enabled, tile: Color? = null,
                      trailing: @Composable () -> Unit, supporting: @Composable () -> Unit) {
        val iconTint = if (tile != null) Color.White
            else if (!dimmed) MaterialTheme.colorScheme.onSurfaceVariant
            else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
        val iconBg = tile ?: MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f)
        val supportingColor = if (enabled && dimmed) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
            else MaterialTheme.colorScheme.onSurfaceVariant
        SegmentedListItem(
            modifier = modifier.fillMaxWidth(),
            shapes = ListItemDefaults.segmentedShapes(index, count),
            colors = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceBright,
                disabledContainerColor = MaterialTheme.colorScheme.surfaceBright,
                supportingContentColor = supportingColor),
            enabled = enabled, onClick = onClick, verticalAlignment = Alignment.CenterVertically,
            leadingContent = {
                Box(Modifier.size(40.dp).background(iconBg, CircleShape),
                    contentAlignment = Alignment.Center) {
                    MIcon(icon, null, Modifier.size(22.dp), tint = iconTint)
                }
            },
            trailingContent = trailing, supportingContent = supporting,
            content = {
                MText(title, color = if (enabled && dimmed) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f) else Color.Unspecified)
            })
    }

    @Composable
    private fun MStaticItem(index: Int, count: Int, icon: ImageVector, title: String, enabled: Boolean,
                            trailing: (@Composable () -> Unit)? = null, supporting: @Composable () -> Unit) {
        val iconTint = if (enabled) MaterialTheme.colorScheme.onSurfaceVariant
            else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
        SegmentedListItem(
            modifier = Modifier.fillMaxWidth(),
            shapes = ListItemDefaults.segmentedShapes(index, count),
            colors = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceBright,
                disabledContainerColor = MaterialTheme.colorScheme.surfaceBright,
                supportingContentColor = MaterialTheme.colorScheme.onSurfaceVariant),
            enabled = enabled, verticalAlignment = Alignment.CenterVertically,
            leadingContent = {
                Box(Modifier.size(40.dp).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f), CircleShape),
                    contentAlignment = Alignment.Center) {
                    MIcon(icon, null, Modifier.size(22.dp), tint = iconTint)
                }
            },
            trailingContent = trailing, supportingContent = supporting, content = { MText(title) })
    }

    @Composable
    private fun MStaticRow(index: Int, count: Int, icon: ImageVector, title: String, summary: String) {
        MStaticItem(index, count, icon, title, true, supporting = { MText(summary) })
    }

    @Composable
    private fun MRow(index: Int, count: Int, icon: ImageVector, title: String, summary: String, onClick: () -> Unit) {
        MItem(index, count, icon, title, true, onClick,
            trailing = { MIcon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null) }, supporting = { MText(summary) })
    }

    @Composable
    private fun MToggle(index: Int, count: Int, icon: ImageVector, title: String, summary: String, checked: Boolean,
                        enabled: Boolean, onChange: (Boolean) -> Unit) {
        MItem(index, count, icon, title, enabled, { onChange(!checked) },
            Modifier.semantics { role = Role.Switch; stateDescription = if (checked) s(R.string.on) else s(R.string.off) },
            trailing = {
                MSwitch(checked = checked, onCheckedChange = null, enabled = enabled,
                    thumbContent = { MIcon(if (checked) Icons.Rounded.Check else Icons.Rounded.Close, null, Modifier.size(SwitchDefaults.IconSize)) },
                    colors = SwitchDefaults.colors(checkedIconColor = MaterialTheme.colorScheme.primary,
                        uncheckedIconColor = MaterialTheme.colorScheme.surfaceContainerHighest))
            }, supporting = { MText(summary) })
    }

    @Composable
    private fun MExpandableToggle(index: Int, count: Int, t: Toggle, content: @Composable () -> Unit) {
        val sup = isSupported(t)
        val rowEnabled = connected && sup
        var open by rememberSaveable("mt_${t.key}") { mutableStateOf(false) }
        val turn by animateFloatAsState(if (open) 180f else 0f, label = "mt_${t.key}")
        val on = bool(t)
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            MItem(index, count, t.icon, s(t.title), sup, { open = !open },
                Modifier.semantics {
                    stateDescription = if (open) s(R.string.state_expanded) else s(R.string.state_collapsed)
                },
                dimmed = !rowEnabled,
                trailing = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        MIcon(Icons.Rounded.ExpandMore, null, Modifier.padding(end = 6.dp).rotate(turn),
                            tint = if (sup) MaterialTheme.colorScheme.onSurfaceVariant
                                else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f))
                        MSwitch(checked = on, onCheckedChange = { set(t, it) },
                            modifier = Modifier.semantics { contentDescription = s(t.title) },
                            enabled = rowEnabled,
                            thumbContent = { MIcon(if (on) Icons.Rounded.Check else Icons.Rounded.Close, null, Modifier.size(SwitchDefaults.IconSize)) },
                            colors = SwitchDefaults.colors(checkedIconColor = MaterialTheme.colorScheme.primary,
                                uncheckedIconColor = MaterialTheme.colorScheme.surfaceContainerHighest))
                    }
                }, supporting = { MText(summaryFor(t)) })
            AnimatedVisibility(open, enter = expandVertically(expandFrom = Alignment.Top) + fadeIn(),
                exit = shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut()) {
                Column(Modifier.padding(start = 14.dp, top = 2.dp, bottom = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)) { content() }
            }
        }
    }

    @Composable
    private fun MExpandableSection(
        index: Int,
        count: Int,
        key: String,
        icon: ImageVector,
        title: String,
        summary: String,
        content: @Composable () -> Unit
    ) {
        var open by rememberSaveable(key) { mutableStateOf(false) }
        val turn by animateFloatAsState(if (open) 180f else 0f, label = key)
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            MItem(index, count, icon, title, true, { open = !open },
                Modifier.semantics {
                    stateDescription = if (open) s(R.string.state_expanded) else s(R.string.state_collapsed)
                },
                trailing = { MIcon(Icons.Rounded.ExpandMore, null, Modifier.rotate(turn)) },
                supporting = { MText(summary) })
            AnimatedVisibility(open, enter = expandVertically(expandFrom = Alignment.Top) + fadeIn(),
                exit = shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut()) {
                Column(Modifier.padding(start = 14.dp, top = 2.dp, bottom = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)) { content() }
            }
        }
    }

    @Composable
    private fun MSlider(index: Int, count: Int, icon: ImageVector, title: String, unit: String, value: Int,
                        range: IntRange, enabled: Boolean, onDone: (Int, (Int) -> Unit) -> Unit) {
        val clampedInt = value.coerceIn(range.first, range.last)
        val clamped = clampedInt.toFloat()
        val state = rememberSliderState(
            value = clamped,
            trackRange = range.first.toFloat()..range.last.toFloat()
        )
        LaunchedEffect(clamped) {
            if (!state.isDragging) state.value = clamped
        }
        val currentClampedInt by rememberUpdatedState(clampedInt)
        val currentOnDone by rememberUpdatedState(onDone)
        MStaticItem(index, count, icon, title, enabled,
            trailing = { MText("${state.value.roundToInt()}$unit", style = MaterialTheme.typography.labelLarge) },
            supporting = {
                Slider(
                    state = state,
                    modifier = Modifier.semantics { contentDescription = title },
                    enabled = enabled,
                    onValueChange = { state.value = it },
                    onValueChangeFinished = {
                        val finalInt = state.value.roundToInt()
                        state.value = finalInt.toFloat()
                        if (finalInt != currentClampedInt) {
                            currentOnDone(finalInt) { restored ->
                                state.value = restored.coerceIn(range.first, range.last).toFloat()
                            }
                        }
                    }
                )
            })
    }

    // ------------------------------------------------------------------ theme

    @Composable
    private fun Theme(look: Look, content: @Composable () -> Unit) {
        val context = LocalContext.current
        val dark = when (look.theme) { 1 -> false; 2 -> true; else -> isSystemInDarkTheme() }
        LaunchedEffect(dark) {
            val activity = context as? Activity ?: return@LaunchedEffect
            WindowInsetsControllerCompat(activity.window, activity.window.decorView).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
        if (look.hyper) {
            val mode = if (look.monet) { if (dark) ColorSchemeMode.MonetDark else ColorSchemeMode.MonetLight }
                else { if (dark) ColorSchemeMode.Dark else ColorSchemeMode.Light }
            val controller = remember(mode) { ThemeController(mode) }
            MiuixTheme(controller = controller, content = content)
        } else {
            val scheme = if (look.monet) {
                if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            } else {
                if (dark) darkColorScheme() else lightColorScheme()
            }
            MaterialExpressiveTheme(
                colorScheme = scheme,
                motionScheme = MotionScheme.expressive(), content = content)
        }
    }
}
