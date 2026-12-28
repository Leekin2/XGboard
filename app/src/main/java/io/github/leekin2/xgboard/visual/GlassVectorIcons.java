package io.github.leekin2.xgboard.visual;

import android.content.res.Resources;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.CornerPathEffect;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.ImageView;
import android.widget.TextView;
import io.github.leekin2.xgboard.xiaomi.XiaomiHyperMaterial;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.IdentityHashMap;
import java.util.Locale;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Procedural fine-stroke vector icon drawables and locale-/version-resilient Gboard icon
 * classification for toolbar controls, 3-state Shift/CapsLock, Backspace, Emoji, Enter/Action
 * keys, and gradient Writing Tools.
 *
 * <p>Zero-GC draw path: caches scale-dependent {@link CornerPathEffect} and {@link LinearGradient}
 * instances on each drawable so 120/144Hz redraws allocate zero objects.
 */
public final class GlassVectorIcons {
    public static final int ICON_NONE = 0;
    public static final int ICON_MIC = 1;
    public static final int ICON_EMOJI = 2;
    public static final int ICON_SHIFT = 3;
    public static final int ICON_SHIFTED = 4;
    public static final int ICON_CAPS_LOCK = 5;
    public static final int ICON_BACKSPACE = 6;
    public static final int ICON_BACK = 7;
    public static final int ICON_TOOLBOX = 8;
    public static final int ICON_SEARCH = 9;
    public static final int ICON_ENTER = 10;
    public static final int ICON_DONE = 11;
    public static final int ICON_NEXT = 12;
    public static final int ICON_WRITING_TOOLS_GRADIENT = 13;
    public static final int ICON_CLOSE = 14;
    /** Mic with the AI sparkle; Gboard shows it instead of the plain mic in Rambler mode. */
    public static final int ICON_MIC_SPARK = 15;

    private static final int[] WRITING_GRADIENT_COLORS_DARK = {
            0xFFC596FF, 0xFFF794CF, 0xFFFFB97A, 0xFFB0EB84, 0xFF82E8BE, 0xFF84CEFF
    };
    private static final int[] WRITING_GRADIENT_COLORS_LIGHT = {
            0xFF7C3AED, 0xFFDB2777, 0xFFEA580C, 0xFF16A34A, 0xFF0D9488, 0xFF2563EB
    };
    private static final float[] WRITING_GRADIENT_STOPS = {
            0.0f, 0.24f, 0.48f, 0.68f, 0.84f, 1.0f
    };

    private static final WeakHashMap<Resources, ConcurrentHashMap<Integer, String>> RES_ID_CACHE =
            new WeakHashMap<>();
    private static final int DEEP_ANCESTOR_MAX_DEPTH = 10;

    private static final String SOFT_KEY_DEF_CLASS =
            "com.google.android.libraries.inputmethod.metadata.SoftKeyDef";
    private static final int META_WRITING_TOOLS = 1;
    private static final int META_ENTRY_CLOSE_OR_DONE = 2;
    private static final int META_EXCLUDED_NON_WT = 4;
    private static final Field[] NO_FIELDS = new Field[0];
    private static final ConcurrentHashMap<Class<?>, Field[]> OWNER_META_FIELDS_CACHE =
            new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Class<?>, Field[]> INSPECT_FIELDS_CACHE =
            new ConcurrentHashMap<>();
    private static final WeakHashMap<Object, Integer> METADATA_KIND_CACHE =
            new WeakHashMap<>();

    private GlassVectorIcons() { }

    public static Drawable create(int iconType, int color, float density) {
        return create(iconType, color, density, defaultSizeDp(iconType));
    }

    public static Drawable create(int iconType, int color, float density, float sizeDp) {
        if (iconType == ICON_NONE) return null;
        return new VectorIconDrawable(iconType, color, density, sizeDp);
    }

    public static boolean isCustomIcon(Drawable d) {
        return d instanceof VectorIconDrawable;
    }

    public static int getIconType(Drawable d) {
        return d instanceof VectorIconDrawable v ? v.iconType : ICON_NONE;
    }

    public static void setIconColor(Drawable d, int color) {
        if (d instanceof VectorIconDrawable v) {
            v.setIconColor(color);
        }
    }

    /** Colour of an icon drawn here; 0 for any other drawable. */
    public static int getIconColor(Drawable d) {
        return d instanceof VectorIconDrawable v ? v.baseColor : 0;
    }

    /**
     * Resolves the action-key icon type using {@link EditorInfo#imeOptions} first (100% locale-
     * and Gboard-version-independent), falling back to multilingual content descriptions when
     * {@code editorInfo} is unavailable. Returns {@link #ICON_NONE} for Send actions so Gboard's
     * native send glyph stays intact.
     */
    public static int resolveActionIconType(EditorInfo editorInfo, CharSequence desc) {
        if (editorInfo != null) {
            if ((editorInfo.imeOptions & EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0) {
                return ICON_ENTER;
            }
            int action = editorInfo.imeOptions & EditorInfo.IME_MASK_ACTION;
            switch (action) {
                case EditorInfo.IME_ACTION_SEARCH:
                    return ICON_SEARCH;
                case EditorInfo.IME_ACTION_DONE:
                    return ICON_DONE;
                case EditorInfo.IME_ACTION_NEXT:
                case EditorInfo.IME_ACTION_GO:
                    return ICON_NEXT;
                case EditorInfo.IME_ACTION_PREVIOUS:
                    return ICON_BACK;
                case EditorInfo.IME_ACTION_SEND:
                    return ICON_NONE;
                case EditorInfo.IME_ACTION_NONE:
                case EditorInfo.IME_ACTION_UNSPECIFIED: {
                    int fromDesc = resolveActionIconFromDesc(desc);
                    if (fromDesc == -1) return ICON_NONE;
                    return fromDesc != ICON_NONE ? fromDesc : ICON_ENTER;
                }
                default:
                    break;
            }
        }
        int fromDesc = resolveActionIconFromDesc(desc);
        return fromDesc > 0 ? fromDesc : ICON_NONE;
    }

    /** Returns {@code -1} for explicit Send (keep native icon), {@code ICON_*} on match, or {@code ICON_NONE}. */
    private static int resolveActionIconFromDesc(CharSequence desc) {
        if (desc == null || desc.length() == 0) {
            return ICON_NONE;
        }
        String lower = normalizeLower(desc);
        if (containsAny(lower, "send", "gönder", "gonder", "отправить", "enviar", "发送")) {
            return -1;
        }
        if (containsAny(lower, "search", "arama", "поиск", "buscar", "搜索")
                || containsWord(lower, "ara")) {
            return ICON_SEARCH;
        }
        if (containsAny(lower, "done", "bitti", "tamam", "готово", "listo", "hecho", "完成")) {
            return ICON_DONE;
        }
        if (containsAny(lower, "previous", "önceki", "onceki", "назад", "anterior", "上一")) {
            return ICON_BACK;
        }
        if (containsAny(lower, "next", "ileri", "далее", "перейти", "siguiente", "下一步", "前往")
                || containsWord(lower, "git") || "go".equals(lower) || "ir".equals(lower)) {
            return ICON_NEXT;
        }
        if (containsAny(lower, "enter", "return", "newline", "new line", "satır", "satir",
                "ввод", "intro", "回车", "换行")) {
            return ICON_ENTER;
        }
        return ICON_NONE;
    }

    /**
     * Classifies a Gboard {@link ImageView} icon using a 3-layer strategy:
     * <ol>
     *   <li>Gboard structural tags and cached resource entry IDs (locale-independent)</li>
     *   <li>{@link EditorInfo} action code + live keyboard state ({@code lettersUppercase},
     *       {@code isSelected}/{@code isActivated}, root-relative position)</li>
     *   <li>Multilingual {@code contentDescription} fallback ({@code en/tr/ru/es/zh})</li>
     * </ol>
     * Never overrides active voice-dictation mic indicators.
     */
    public static int resolveIconType(
            ImageView iv,
            View keyboardRoot,
            EditorInfo editorInfo,
            boolean lettersUppercase,
            boolean writingToolsGradient) {
        return resolveIconType(iv, keyboardRoot, editorInfo, lettersUppercase,
                writingToolsGradient, false);
    }

    /**
     * Classifies a Gboard {@link ImageView} icon, taking live access-points menu visibility into
     * account so the top-left toolbox entry yields to Gboard's native close (X) / done (✓) glyphs
     * while the menu or edit mode is active.
     */
    public static int resolveIconType(
            ImageView iv,
            View keyboardRoot,
            EditorInfo editorInfo,
            boolean lettersUppercase,
            boolean writingToolsGradient,
            boolean accessPointsMenuOpen) {
        if (iv == null || XiaomiHyperMaterial.isMinimizedBar(keyboardRoot)) return ICON_NONE;

        String tag = readTag(iv);
        if (tag.contains(".background-icon") || tag.contains(".for-voice-animation")
                || tag.contains(".for-voice-ring")) {
            return ICON_NONE;
        }

        String desc = resolveKeyContentDescription(iv);

        // 1) Writing Tools pastel gradient pencil + sparkles (matches GboardExtras AI_WRITING entry).
        if (writingToolsGradient && isWritingToolsIcon(iv, tag, desc)) {
            return ICON_WRITING_TOOLS_GRADIENT;
        }

        // 2) Top-left toolbox entry button (never match .for-header-icon dictation icons).
        //    When the access-points menu is open (or edit mode is active), return ICON_NONE so
        //    Gboard renders its native close (X) / done (✓) icon inside XGboard's glass circle.
        // Edit mode of the access-points menu: Gboard swaps the entry icon for a confirm (✓)
        // view whose stock filled circle is replaced by glass, so draw our own done glyph.
        if (tag.startsWith(".icon.access-point-confirm-customize-entry")) {
            return ICON_DONE;
        }
        if (isToolboxEntryIcon(iv, tag)) {
            if (accessPointsMenuOpen || isEntryButtonInNonIdleState(iv, tag)) {
                return ICON_NONE;
            }
            return ICON_TOOLBOX;
        }

        // 3) Header mic / dictation icons (locale- and RTL-independent structural rules).
        if (tag.contains(".icon.for-header-icon.for-mic")) {
            if (isActiveVoiceMicButton(iv, tag, desc)) {
                return ICON_NONE;
            }
            if (hasDeepAncestorResIdHint(iv, "access_points_menu")) {
                return ICON_NONE;
            }
            if (hasDeepAncestorResIdHint(iv, "key_pos_header_start_extra_key",
                    "start_extra_key", "end_extra_key")) {
                return ICON_NONE;
            }
            if (hasDeepAncestorResIdHint(iv, "key_pos_header_power_key", "power_key")) {
                return isVoiceDictationActiveInHeader(iv, keyboardRoot) ? ICON_NONE : ICON_MIC;
            }
            if (hasAncestorResIdHint(iv, "close")
                    || containsAny(desc, "close", "cancel", "dismiss", "kapat", "iptal",
                    "закрыть", "cerrar", "关闭")) {
                return ICON_CLOSE;
            }
            return ICON_MIC;
        }

        // 4) 3-state Shift / Shifted / CapsLock (tag + live uppercase state). Not by key position:
        //    on the symbol pages that key switches the page and shows Gboard's own =\< or ?123.
        if (tag.contains(".for-capslock-key") || tag.contains(".for-shift-key")) {
            boolean parentCapsTag = false;
            boolean parentSelected = false;
            boolean parentActivated = false;
            if (iv.getParent() instanceof View parent) {
                String pTag = readTag(parent);
                parentCapsTag = pTag.contains(".for-capslock-active");
                parentSelected = parent.isSelected();
                parentActivated = parent.isActivated();
            }
            boolean isCapsLocked = tag.contains(".for-capslock-active")
                    || parentCapsTag
                    || iv.isSelected()
                    || parentSelected
                    || containsAny(desc, "caps", "lock", "kilit", "фиксац", "bloq", "大写锁定");
            if (isCapsLocked) {
                return ICON_CAPS_LOCK;
            }
            boolean isShifted = lettersUppercase
                    || iv.isActivated()
                    || parentActivated
                    || containsAny(desc, "shift on", "upper", "büyük harf açık", "buyuk harf acik");
            return isShifted ? ICON_SHIFTED : ICON_SHIFT;
        }

        // 5) Navigation / sub-panel back arrow.
        if (isNavBackIcon(iv, desc)) {
            return ICON_BACK;
        }

        // 6) Enter / Search / Done / Next action key foreground icon.
        if (isActionKeyIcon(iv, tag)) {
            return resolveActionIconType(editorInfo, desc);
        }

        // 7) Function keys (Backspace & Emoji) via resource ID, structural tag, and 5-locale fallback.
        if (tag.contains(".icon.for-function-key") || hasAncestorResIdHint(iv, "key_pos_del", "key_pos_switch_to_smiley")) {
            if (hasAncestorResIdHint(iv, "key_pos_del")
                    || hasAncestorTag(iv, ".expression-navigation-del-button")
                    || containsAny(desc, "delete", "backspace", "удалить",
                    "borrar", "eliminar", "删除", "退格")
                    || containsWord(desc, "sil")) {
                return ICON_BACKSPACE;
            }
            if (hasAncestorResIdHint(iv, "key_pos_switch_to_smiley", "key_pos_emoji")
                    || containsAny(desc, "emoji", "emoticon", "smiley", "ifade", "эмодзи", "смайл", "表情")) {
                return ICON_EMOJI;
            }
            if (desc.isEmpty() && iv.getParent() instanceof View parent
                    && !hasAncestorResIdHint(iv, "language", "globe", "switch_to_next", "ime",
                    "symbol", "alpha", "digit", "num", "voice", "mic", "handwriting",
                    "comma", "period", "settings")) {
                String pTag = readTag(parent);
                if (".keytop.for-bottom-key".equals(pTag) && iv.getWidth() > 0 && iv.getHeight() > 0) {
                    return ICON_EMOJI;
                }
            }
        }

        return ICON_NONE;
    }

    private static final java.util.Map<Drawable, Boolean> SPARK_MIC_CACHE =
            new java.util.WeakHashMap<>();

    /**
     * True when Gboard's stock mic drawable carries the AI sparkle. Resource names are obfuscated
     * and ids change per release, so this checks for ink in the top-right corner, which the plain
     * mic leaves empty.
     */
    static boolean hasSparkle(Drawable stock) {
        if (stock == null || isCustomIcon(stock)) return false;
        Boolean cached = SPARK_MIC_CACHE.get(stock);
        if (cached != null) return cached;
        boolean result = false;
        try {
            Drawable.ConstantState cs = stock.getConstantState();
            if (cs != null) {
                Drawable copy = cs.newDrawable().mutate();
                android.graphics.Bitmap bmp = android.graphics.Bitmap.createBitmap(
                        24, 24, android.graphics.Bitmap.Config.ARGB_8888);
                copy.setAlpha(255);
                copy.setBounds(0, 0, 24, 24);
                copy.draw(new Canvas(bmp));
                int ink = 0;
                for (int y = 1; y < 8; y++) {
                    for (int x = 17; x < 23; x++) {
                        if ((bmp.getPixel(x, y) >>> 24) > 96) ink++;
                    }
                }
                bmp.recycle();
                result = ink >= 5;
            }
        } catch (Throwable ignored) { }
        SPARK_MIC_CACHE.put(stock, result);
        return result;
    }

    private static float defaultSizeDp(int iconType) {
        switch (iconType) {
            case ICON_SHIFT:
            case ICON_SHIFTED:
            case ICON_CAPS_LOCK:
            case ICON_BACKSPACE:
                return 26.0f;
            case ICON_EMOJI:
            case ICON_ENTER:
            case ICON_DONE:
                return 23.5f;
            case ICON_SEARCH:
            case ICON_NEXT:
            case ICON_WRITING_TOOLS_GRADIENT:
                return 23.0f;
            case ICON_MIC:
            case ICON_MIC_SPARK:
            case ICON_TOOLBOX:
            case ICON_BACK:
                return 22.5f;
            case ICON_CLOSE:
                return 21.0f;
            default:
                return 22.0f;
        }
    }

    /** Package-private check for the top-left toolbox/access-points entry button icon. */
    static boolean isToolboxEntryIcon(ImageView iv, String tag) {
        if (iv == null) return false;
        String t = tag != null ? tag : readTag(iv);
        return t.contains(".icon.for-access-point-icon.entry")
                || (!t.contains(".for-header-icon")
                        && !hasAncestorTag(iv, ".nav_back_key")
                        && hasAncestorResIdHint(iv, "access_points_entry", "key_pos_header_access_points_menu"));
    }

    /**
     * Locale-independent structural check for whether the toolbox entry button currently represents
     * a close (X) or finish-editing (✓) state rather than its idle toolbox state.
     */
    private static boolean isEntryButtonInNonIdleState(ImageView iv, String tag) {
        if (iv == null) return false;
        View cur = iv;
        for (int depth = 0; depth < 6 && cur != null; depth++) {
            String t = depth == 0 && tag != null ? tag : readTag(cur);
            if (!t.isEmpty()) {
                String lt = t.toLowerCase(Locale.ROOT);
                if (hasCloseOrDoneToken(lt)) {
                    return true;
                }
            }
            String entry = resolveResEntryName(cur);
            if (entry != null && hasCloseOrDoneToken(entry.toLowerCase(Locale.ROOT))) {
                return true;
            }
            if (isSoftKeyOwner(cur) || isStructuralBoundary(cur, t)) {
                break;
            }
            cur = cur.getParent() instanceof View p ? p : null;
        }
        return (inspectKeyMetadata(iv) & META_ENTRY_CLOSE_OR_DONE) != 0;
    }

    private static boolean isWritingToolsIcon(ImageView iv, String tag, String desc) {
        String lowerTag = tag.toLowerCase(Locale.ROOT);
        if (lowerTag.contains("background-icon")
                || lowerTag.contains("chevron")
                || lowerTag.contains("arrow")
                || lowerTag.contains(".for-mic")
                || lowerTag.contains(".for-sticky-mic")
                || lowerTag.contains(".for-voice")
                || lowerTag.contains(".for-shift-key")
                || lowerTag.contains(".for-capslock-key")
                || lowerTag.contains(".for-action-key")
                || lowerTag.contains(".entry")
                || lowerTag.contains("back-button")
                || lowerTag.contains("nav_back_key")
                || lowerTag.contains("close-button")) {
            return false;
        }
        if (isToolboxEntryIcon(iv, tag) || isNavBackIcon(iv, desc)) {
            return false;
        }
        if (hasAncestorResIdHint(iv, "key_pos_del", "key_pos_switch_to_smiley",
                "key_pos_shift", "key_pos_space", "key_pos_header_power_key")) {
            return false;
        }

        // 1) Locale-independent tags on iv and ancestors up to its owning key/chip container.
        View ownerKey = null;
        View cur = iv;
        for (int depth = 0; depth < 6 && cur != null; depth++) {
            String rawT = depth == 0 ? tag : readTag(cur);
            if (!rawT.isEmpty()) {
                String lt = rawT.toLowerCase(Locale.ROOT);
                if (lt.contains("back-button") || lt.contains("back_button")
                        || lt.contains("nav_back_key") || lt.contains("close-button")
                        || lt.contains("chevron") || lt.contains("arrow")
                        || lt.contains(".for-mic") || lt.contains(".for-voice")) {
                    return false;
                }
                if (isWritingToolsPanelTag(lt)) {
                    return false;
                }
                if (hasWritingToolsResToken(lt)) {
                    return true;
                }
            }
            if (isSoftKeyOwner(cur)) {
                ownerKey = cur;
                break;
            }
            if (depth > 0 && isStructuralBoundary(cur, rawT)) {
                break;
            }
            cur = cur.getParent() instanceof View p ? p : null;
        }

        // 2) Locale-independent view ID entry names (up to DEEP_ANCESTOR_MAX_DEPTH levels).
        if (hasDeepWritingToolsResIdHint(iv)) {
            return true;
        }

        // 3) Locale-independent SoftKeyDef / AccessPointDef metadata inspection (cached per def).
        int meta = inspectKeyMetadata(iv);
        if ((meta & META_EXCLUDED_NON_WT) != 0) {
            return false;
        }
        if ((meta & META_WRITING_TOOLS) != 0) {
            return true;
        }

        // 4) Multilingual contentDescription fallback (guarded against autocorrect/voice/handwriting).
        if (matchesWritingToolsLabel(desc)) {
            return true;
        }

        // 5) Sibling or owning SoftKeyView TextView label fallback (toolbar chips & overflow tiles).
        if (iv.getParent() instanceof ViewGroup parent) {
            if (hasWritingToolsTextChild(parent, iv)) {
                return true;
            }
            if (ownerKey instanceof ViewGroup ownerVg && ownerVg != parent) {
                if (hasWritingToolsTextChild(ownerVg, iv)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean hasWritingToolsTextChild(ViewGroup scope, ImageView iv) {
        int halfW = scope.getWidth() / 2;
        boolean rtl = scope.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        int iconLeft = iv.getLeft();
        int iconRight = iv.getRight();
        for (View p = iv.getParent() instanceof View pv ? pv : null;
                p != null && p != scope;
                p = p.getParent() instanceof View pv2 ? pv2 : null) {
            iconLeft += p.getLeft();
            iconRight += p.getLeft();
        }
        boolean onStartSide = halfW <= 0 || (rtl ? iconRight >= halfW : iconLeft <= halfW);
        if (!onStartSide) return false;
        return hasWritingToolsTextRecursive(scope, 0);
    }

    private static boolean hasWritingToolsTextRecursive(ViewGroup group, int depth) {
        if (depth > 2) return false;
        for (int i = 0, c = group.getChildCount(); i < c; i++) {
            View sib = group.getChildAt(i);
            if (sib.getVisibility() != View.VISIBLE) continue;
            if (sib instanceof TextView tv && tv.getText() != null) {
                String txt = normalizeLower(tv.getText());
                if (matchesWritingToolsLabel(txt)) {
                    return true;
                }
            } else if (sib instanceof ViewGroup sub && !isSoftKeyOwner(sub)) {
                if (hasWritingToolsTextRecursive(sub, depth + 1)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean hasDeepWritingToolsResIdHint(View view) {
        View cur = view;
        boolean passedKeyOwner = false;
        for (int depth = 0; depth < DEEP_ANCESTOR_MAX_DEPTH && cur != null; depth++) {
            String entry = resolveResEntryName(cur);
            if (entry != null) {
                String lower = entry.toLowerCase(Locale.ROOT);
                if (isExcludedWritingToolsResEntry(lower)) {
                    if (depth <= 2) return false;
                } else if (hasWritingToolsResToken(lower)) {
                    if (!passedKeyOwner && depth < 4) {
                        if (!isContainerSurfaceResEntry(lower)) {
                            return true;
                        }
                    } else if (isActionOrEntryResEntry(lower) && !isContainerSurfaceResEntry(lower)) {
                        return true;
                    }
                }
            }
            if (isSoftKeyOwner(cur)) {
                passedKeyOwner = true;
            }
            cur = cur.getParent() instanceof View p ? p : null;
        }
        return false;
    }

    /** Buttons inside the writing tools panel (menu, edit, retry, back) keep Gboard's own icons. */
    private static boolean isWritingToolsPanelTag(String lower) {
        return lower.contains("jarvis-prompt")
                || lower.contains("jarvis-instruction")
                || lower.contains("jarvis-keyboard")
                || lower.contains("writing-tools-show-more");
    }

    private static boolean hasWritingToolsResToken(String lower) {
        if (lower == null || lower.isEmpty()) return false;
        if (lower.contains("autocorrect") || lower.contains("auto_correct")
                || lower.contains("handwriting")) {
            return false;
        }
        return lower.contains("writing_tools")
                || lower.contains("writing-tools")
                || lower.contains("writingtools")
                || lower.contains("writing_helper")
                || lower.contains("writing-helper")
                || lower.contains("writinghelper")
                || lower.contains("writing_tool")
                || lower.contains("proofread")
                || lower.contains("jarvis")
                || lower.contains("magic_rewrite")
                || lower.contains("magic-rewrite")
                || lower.contains("rewrite")
                || lower.contains("pen_spark")
                || lower.contains("edit_spark")
                || lower.contains("smart_edit")
                || lower.contains("smartedit")
                || lower.contains("ai_writing");
    }

    private static boolean isExcludedWritingToolsResEntry(String lower) {
        return lower.contains("arrow_back")
                || lower.contains("ic_back")
                || lower.contains("nav_back")
                || lower.contains("_back_")
                || lower.endsWith("_back")
                || lower.contains("back_button")
                || lower.contains("chevron")
                || lower.contains("ic_close")
                || lower.contains("gm_ic_close")
                || lower.contains("gs_close")
                || lower.contains("close_button")
                || lower.contains("close_access_points")
                || lower.contains("close_menu")
                || lower.contains("ic_cancel")
                || lower.contains("ic_mic")
                || lower.contains("gm_ic_mic")
                || lower.contains("gs_mic")
                || lower.contains("voice_mic");
    }

    private static boolean isContainerSurfaceResEntry(String lower) {
        return lower.contains("panel")
                || lower.contains("container")
                || lower.contains("root")
                || lower.contains("body")
                || lower.contains("header")
                || lower.contains("footer")
                || lower.contains("recycler")
                || lower.contains("pager")
                || lower.contains("scroll");
    }

    private static boolean isActionOrEntryResEntry(String lower) {
        return lower.contains("access_point")
                || lower.contains("softkey")
                || lower.contains("key_pos")
                || lower.contains("entry")
                || lower.contains("button")
                || lower.contains("chip")
                || lower.contains("icon")
                || lower.contains("item");
    }

    private static boolean hasCloseOrDoneToken(String lower) {
        if (lower == null || lower.isEmpty()) return false;
        if (lower.contains("open_access_points") || lower.contains("access_points_entry")) {
            return false;
        }
        return lower.contains("ic_close")
                || lower.contains("gm_ic_close")
                || lower.contains("gs_close")
                || lower.contains("close_")
                || lower.endsWith("_close")
                || lower.contains(".close")
                || lower.contains("-close")
                || "close".equals(lower)
                || lower.contains("cancel")
                || lower.contains("dismiss")
                || lower.contains("ic_check")
                || lower.contains("gm_ic_check")
                || lower.contains("gs_check")
                || lower.contains("ic_done")
                || lower.contains("gm_ic_done")
                || lower.contains("gs_done")
                || lower.contains("finish_edit")
                || lower.contains("exit_edit")
                || lower.contains("done_edit")
                || lower.endsWith("_done")
                || lower.endsWith("_check")
                || lower.startsWith("done_")
                || lower.startsWith("check_")
                || "done".equals(lower)
                || "check".equals(lower);
    }

    private static boolean matchesWritingToolsLabel(String text) {
        if (text == null || text.isEmpty()) return false;
        // Guard against autocorrect, voice typing (e.g. Arabic "الكتابة بالصوت"), and handwriting.
        if (containsAny(text,
                "autocorrect", "auto-correct", "auto correct", "otomatik", "автоисправ",
                "autocorrec", "تلقائي", "خودکار", "automatisch", "automatique", "automatic",
                "voice", "mic", "dictat", "صوت", "الصوت", "صدا", "گفتار", "suara", "ses",
                "голос", "voz", "voix", "sprache", "voce", "音声", "음성", "आवाज़", "आवाज",
                "handwriting", "hand writing", "بخط اليد", "خط اليد", "بالتمرير",
                "دست‌نوشته", "دست نوشته", "manuscrite", "a mano", "à mão", "a mão",
                "हस्तलेखन", "el yaz", "рукопис", "手写", "手書き", "손글씨", "tulisan tangan")) {
            return false;
        }
        if (containsAny(text,
                // English
                "writing", "proofread", "rewrite",
                // Turkish
                "yazma", "gözden geçir", "gozden gecir", "yeniden yaz",
                "metni düzelt", "metni duzelt", "yazımı düzelt", "yazimi duzelt",
                // Russian
                "провер", "правопис",
                // Spanish
                "escritura", "corregir",
                // Chinese
                "写作", "校对", "润色",
                // Arabic
                "أدوات الكتابة", "ادوات الكتابة", "الكتابة", "كتابة", "تدقيق",
                // Persian
                "نوشتن",
                // German
                "schreib",
                // French
                "écriture", "ecriture",
                // Italian
                "scrittura",
                // Portuguese
                "escrita",
                // Indonesian
                "menulis",
                // Japanese
                "文章", "校正",
                // Korean
                "글쓰기",
                // Hindi
                "लेखन")) {
            return true;
        }
        // Match standalone Turkish "düzelt" / "duzelt" without catching generic "düzeltme" icons.
        return containsWord(text, "düzelt") || containsWord(text, "duzelt");
    }

    private static int inspectKeyMetadata(View view) {
        View owner = findSoftKeyOwner(view);
        if (owner == null) return 0;
        Resources res = owner.getResources();
        Field[] fields = getOwnerMetaFields(owner.getClass());
        int mask = 0;
        for (int i = 0; i < fields.length; i++) {
            Object val;
            try {
                val = fields[i].get(owner);
            } catch (Throwable ignored) {
                continue;
            }
            if (val == null) continue;
            if (val instanceof String s) {
                mask |= classifyIdentifierString(s);
            } else {
                mask |= inspectCachedMetadataObject(val, res);
            }
        }
        return mask;
    }

    private static int inspectCachedMetadataObject(Object obj, Resources res) {
        synchronized (METADATA_KIND_CACHE) {
            Integer cached = METADATA_KIND_CACHE.get(obj);
            if (cached != null) return cached;
        }
        int computed = 0;
        try {
            IdentityHashMap<Object, Boolean> visited = new IdentityHashMap<>(8);
            computed = scanMetadataObject(obj, res, 0, visited);
        } catch (Throwable ignored) { }
        synchronized (METADATA_KIND_CACHE) {
            METADATA_KIND_CACHE.put(obj, computed);
        }
        return computed;
    }

    private static int scanMetadataObject(
            Object obj, Resources res, int depth, IdentityHashMap<Object, Boolean> visited) {
        if (obj == null || depth > 3 || visited.containsKey(obj)) return 0;
        visited.put(obj, Boolean.TRUE);
        Class<?> cls = obj.getClass();
        if (!isInspectableGboardDataClass(cls)) return 0;
        if (obj instanceof View || obj instanceof Drawable) return 0;

        int mask = 0;
        Field[] fields = getInspectableFields(cls);
        for (int i = 0; i < fields.length; i++) {
            Field f = fields[i];
            Class<?> ft = f.getType();
            try {
                if (ft == int.class) {
                    int v = f.getInt(obj);
                    mask |= classifyResourceId(res, v);
                } else if (ft == int[].class) {
                    int[] arr = (int[]) f.get(obj);
                    if (arr != null) {
                        for (int j = 0, n = Math.min(arr.length, 8); j < n; j++) {
                            mask |= classifyResourceId(res, arr[j]);
                        }
                    }
                } else if (ft == String.class) {
                    String s = (String) f.get(obj);
                    if (s != null) mask |= classifyIdentifierString(s);
                } else if (ft == String[].class) {
                    String[] arr = (String[]) f.get(obj);
                    if (arr != null) {
                        for (int j = 0, n = Math.min(arr.length, 8); j < n; j++) {
                            if (arr[j] != null) mask |= classifyIdentifierString(arr[j]);
                        }
                    }
                } else {
                    Object child = f.get(obj);
                    if (child == null) continue;
                    if (child instanceof String s) {
                        mask |= classifyIdentifierString(s);
                    } else if (child instanceof Integer iv) {
                        mask |= classifyResourceId(res, iv);
                    } else if (child instanceof Object[] arr) {
                        for (int j = 0, n = Math.min(arr.length, 8); j < n; j++) {
                            Object el = arr[j];
                            if (el == null) continue;
                            if (el instanceof String s) {
                                mask |= classifyIdentifierString(s);
                            } else if (el instanceof Integer iv) {
                                mask |= classifyResourceId(res, iv);
                            } else if (depth < 3) {
                                mask |= scanMetadataObject(el, res, depth + 1, visited);
                            }
                        }
                    } else if (depth < 3) {
                        mask |= scanMetadataObject(child, res, depth + 1, visited);
                    }
                }
            } catch (Throwable ignored) { }
        }
        return mask;
    }

    private static int classifyResourceId(Resources res, int id) {
        if (res == null || (id & 0xFF000000) != 0x7F000000) return 0;
        String entry = resolveResEntryNameById(res, id);
        if (entry == null) return 0;
        String lower = entry.toLowerCase(Locale.ROOT);
        int mask = 0;
        if (isExcludedWritingToolsResEntry(lower)) {
            mask |= META_EXCLUDED_NON_WT;
        }
        if (hasCloseOrDoneToken(lower)) {
            mask |= META_ENTRY_CLOSE_OR_DONE;
        }
        if (hasWritingToolsResToken(lower) && !isExcludedWritingToolsResEntry(lower)) {
            mask |= META_WRITING_TOOLS;
        }
        return mask;
    }

    private static int classifyIdentifierString(String raw) {
        if (raw == null || raw.isEmpty() || raw.length() > 80) return 0;
        // Identifier-shaped tokens only (no spaces) so this layer stays 100% locale-independent.
        for (int i = 0, n = raw.length(); i < n; i++) {
            if (Character.isWhitespace(raw.charAt(i))) return 0;
        }
        String lower = raw.toLowerCase(Locale.ROOT);
        int mask = 0;
        if (isExcludedWritingToolsResEntry(lower)) {
            mask |= META_EXCLUDED_NON_WT;
        }
        if (hasCloseOrDoneToken(lower)) {
            mask |= META_ENTRY_CLOSE_OR_DONE;
        }
        if (hasWritingToolsResToken(lower) && !isExcludedWritingToolsResEntry(lower)) {
            mask |= META_WRITING_TOOLS;
        }
        return mask;
    }

    private static Field[] getOwnerMetaFields(Class<?> ownerCls) {
        Field[] cached = OWNER_META_FIELDS_CACHE.get(ownerCls);
        if (cached != null) return cached;
        java.util.ArrayList<Field> found = new java.util.ArrayList<>(4);
        for (Class<?> c = ownerCls; c != null && c != Object.class; c = c.getSuperclass()) {
            String cn = c.getName();
            if (cn.startsWith("android.") || cn.startsWith("androidx.") || cn.startsWith("java.")) {
                break;
            }
            try {
                for (Field f : c.getDeclaredFields()) {
                    if (Modifier.isStatic(f.getModifiers())) continue;
                    Class<?> ft = f.getType();
                    String tn = ft.getName();
                    boolean match = SOFT_KEY_DEF_CLASS.equals(tn)
                            || ft == String.class
                            || (tn.startsWith("com.google.android.")
                                    && !View.class.isAssignableFrom(ft)
                                    && !Drawable.class.isAssignableFrom(ft)
                                    && (tn.contains("SoftKeyDef")
                                            || (tn.contains("AccessPoint")
                                                    && !tn.contains("Manager")
                                                    && !tn.contains("Controller")
                                                    && !tn.contains("Listener")
                                                    && !tn.contains("Adapter")
                                                    && !tn.contains("Bar")
                                                    && !tn.contains("Panel"))));
                    if (match) {
                        f.setAccessible(true);
                        found.add(f);
                    }
                }
            } catch (Throwable ignored) { }
        }
        Field[] result = found.isEmpty() ? NO_FIELDS : found.toArray(new Field[0]);
        OWNER_META_FIELDS_CACHE.putIfAbsent(ownerCls, result);
        return result;
    }

    private static Field[] getInspectableFields(Class<?> cls) {
        Field[] cached = INSPECT_FIELDS_CACHE.get(cls);
        if (cached != null) return cached;
        java.util.ArrayList<Field> found = new java.util.ArrayList<>(8);
        for (Class<?> c = cls; c != null && c != Object.class; c = c.getSuperclass()) {
            if (!isInspectableGboardDataClass(c)) break;
            try {
                for (Field f : c.getDeclaredFields()) {
                    if (Modifier.isStatic(f.getModifiers())) continue;
                    Class<?> ft = f.getType();
                    if (ft == int.class || ft == int[].class
                            || ft == String.class || ft == String[].class
                            || ft == Object.class || ft == Object[].class
                            || isInspectableGboardDataClass(ft)
                            || (ft.isArray() && ft.getComponentType() != null
                                    && isInspectableGboardDataClass(ft.getComponentType()))) {
                        f.setAccessible(true);
                        found.add(f);
                        if (found.size() >= 24) break;
                    }
                }
            } catch (Throwable ignored) { }
            if (found.size() >= 24) break;
        }
        Field[] result = found.isEmpty() ? NO_FIELDS : found.toArray(new Field[0]);
        INSPECT_FIELDS_CACHE.putIfAbsent(cls, result);
        return result;
    }

    /**
     * Accepts Gboard's unobfuscated {@code com.google.android.*} data structs and R8-obfuscated
     * short data classes inside {@code SoftKeyDef} (e.g. ActionDef / KeyData), while strictly
     * excluding framework, collection, view, and drawable types.
     */
    private static boolean isInspectableGboardDataClass(Class<?> cls) {
        if (cls == null || cls.isPrimitive() || cls.isArray() || cls.isEnum() || cls.isInterface()) {
            return false;
        }
        String cn = cls.getName();
        if (cn.startsWith("java.") || cn.startsWith("javax.") || cn.startsWith("kotlin.")
                || cn.startsWith("android.") || cn.startsWith("androidx.")
                || cn.startsWith("dalvik.") || cn.startsWith("sun.")
                || cn.startsWith("libcore.") || cn.startsWith("org.")) {
            return false;
        }
        return !View.class.isAssignableFrom(cls)
                && !Drawable.class.isAssignableFrom(cls)
                && !Throwable.class.isAssignableFrom(cls)
                && !java.util.Collection.class.isAssignableFrom(cls)
                && !java.util.Map.class.isAssignableFrom(cls);
    }

    private static View findSoftKeyOwner(View view) {
        View cur = view;
        for (int depth = 0; depth < 6 && cur != null; depth++) {
            if (isSoftKeyOwner(cur)) return cur;
            if (depth > 0 && isStructuralBoundary(cur, readTag(cur))) break;
            cur = cur.getParent() instanceof View p ? p : null;
        }
        return null;
    }

    private static boolean isSoftKeyOwner(View view) {
        if (view == null) return false;
        String name = view.getClass().getName();
        return name.endsWith(".SoftKeyView")
                || name.endsWith(".AccessPointsBarItemSoftKeyView")
                || name.endsWith(".EnterSoftKeyView")
                || name.endsWith(".ShadowedSoftKeyView")
                || name.endsWith(".SplittableSoftKeyView");
    }

    private static boolean isStructuralBoundary(View view, String tag) {
        if (view == null) return false;
        String name = view.getClass().getName();
        if (name.endsWith(".AccessPointsBar")
                || name.endsWith(".AccessPointsPanelV2")
                || name.endsWith(".AccessPointsPanel")
                || name.endsWith(".AccessPointsPanelViewPager")
                || name.endsWith(".AccessPointsPanelViewPage")
                || name.endsWith(".AccessPointsPanelEditPage")) {
            return true;
        }
        return tag != null && (tag.contains(".keyboard-header-area")
                || tag.contains(".keyboard-body-area")
                || tag.contains(".keyboard-base-area"));
    }

    private static boolean isActiveVoiceMicButton(ImageView iv, String tag, String desc) {
        if (tag.contains(".for-sticky-mic")
                || containsAny(desc, "pause", "stop", "listening", "durdur", "dinliyor",
                "пауза", "останов", "detener", "pausar", "暂停", "停止")) {
            return true;
        }
        View cur = iv;
        for (int depth = 0; depth < 3 && cur != null; depth++) {
            if (cur.getParent() instanceof ViewGroup parent) {
                if (readTag(parent).contains(".for-sticky-mic")) {
                    return true;
                }
                for (int i = 0, c = parent.getChildCount(); i < c; i++) {
                    View sib = parent.getChildAt(i);
                    if (sib.getVisibility() != View.VISIBLE) continue;
                    String st = readTag(sib);
                    if (st.contains(".for-sticky-mic")
                            || st.contains(".voice-active-mic-circle")
                            || st.contains(".for-voice-ring")
                            || st.contains(".for-voice-animation")) {
                        return true;
                    }
                }
                cur = parent;
            } else {
                break;
            }
        }
        return false;
    }

    private static boolean isNavBackIcon(ImageView iv, String desc) {
        if (iv.getParent() instanceof View parent) {
            String pTag = readTag(parent);
            if (pTag.startsWith(".nav_back_key") || pTag.startsWith(".writing-tools-back-button")) {
                if (onlySoundsLikeBack(desc)) return false;
                // The header keys use the same frame for exit (← or ×), info and minimize
                // (chevrons). "Close keyboard" labels must not turn those into a back arrow.
                if (hasDeepAncestorResIdHint(iv, "key_pos_header_")) {
                    return containsWord(desc, "back") || containsAny(desc, "geri", "назад",
                            "atrás", "atras", "volver", "返回");
                }
                return desc.isEmpty() || containsAny(desc, "back", "close", "return", "exit",
                        "geri", "kapat", "назад", "atrás", "atras", "volver", "返回");
            }
        }
        return false;
    }

    /**
     * Turkish has one word for "close" and "switch off", and "undo" starts with the word for "back":
     * "Panoyu kapat" is the clipboard's on/off key and "Geri al" is undo. An arrow there would
     * invite people to switch their clipboard off by mistake.
     */
    private static boolean onlySoundsLikeBack(String desc) {
        return containsAny(desc, "panoyu kapat", "bildirimi kapat", "geri al", "geri qaytar",
                "geri bildirim", "feedback");
    }

    private static boolean isActionKeyIcon(ImageView iv, String tag) {
        if (tag.contains(".for-action-key") || tag.contains(".for-action-key-holder")) {
            return true;
        }
        View cur = iv;
        for (int depth = 0; depth < 2 && cur != null; depth++) {
            if (cur.getParent() instanceof View parent) {
                String pTag = readTag(parent);
                if (pTag.contains(".for-action-key") || pTag.contains(".for-action-key-holder")) {
                    return true;
                }
                cur = parent;
            } else {
                break;
            }
        }
        return false;
    }

    private static boolean hasAncestorTag(View view, String token) {
        View cur = view;
        for (int depth = 0; depth < 3 && cur != null; depth++) {
            if (readTag(cur).contains(token)) return true;
            cur = cur.getParent() instanceof View p ? p : null;
        }
        return false;
    }

    private static boolean hasAncestorResIdHint(View view, String... hints) {
        View cur = view;
        for (int depth = 0; depth < 3 && cur != null; depth++) {
            String entry = resolveResEntryName(cur);
            if (entry != null) {
                String lower = entry.toLowerCase(Locale.ROOT);
                for (String hint : hints) {
                    if (lower.contains(hint)) return true;
                }
            }
            cur = cur.getParent() instanceof View p ? p : null;
        }
        return false;
    }

    /** Deep ancestor resource-ID scan (up to 8 levels) for nested header button hosts. */
    private static boolean hasDeepAncestorResIdHint(View view, String... hints) {
        View cur = view;
        for (int depth = 0; depth < DEEP_ANCESTOR_MAX_DEPTH && cur != null; depth++) {
            String entry = resolveResEntryName(cur);
            if (entry != null) {
                String lower = entry.toLowerCase(Locale.ROOT);
                for (String hint : hints) {
                    if (lower.contains(hint)) return true;
                }
            }
            cur = cur.getParent() instanceof View p ? p : null;
        }
        return false;
    }

    /** Package-private check for icons nested under the header access-points menu button. */
    static boolean isUnderAccessPointsMenu(View view) {
        return hasDeepAncestorResIdHint(view, "access_points_menu");
    }

    /**
     * Detects active voice dictation structurally by checking whether the same header's
     * {@code key_pos_header_access_points_menu} currently displays a {@code .for-header-icon}
     * instead of its idle {@code .entry} icon.
     */
    static boolean isVoiceDictationActiveInHeader(View iv, View keyboardRoot) {
        View headerScope = findHeaderScope(iv, keyboardRoot);
        if (headerScope == null) return false;
        View menuBtn = findVisibleDescendantByResId(headerScope, "key_pos_header_access_points_menu", 0);
        if (menuBtn == null) return false;
        int flags = scanAccessPointsMenuIconFlags(menuBtn, 0);
        return (flags & 1) != 0 && (flags & 2) == 0;
    }

    private static View findHeaderScope(View view, View keyboardRoot) {
        View cur = view;
        View highest = null;
        for (int depth = 0; depth < 10 && cur != null; depth++) {
            if (readTag(cur).contains(".keyboard-header-area")) {
                return cur;
            }
            highest = cur;
            if (cur == keyboardRoot) break;
            cur = cur.getParent() instanceof View p ? p : null;
        }
        return keyboardRoot != null ? keyboardRoot : highest;
    }

    private static View findVisibleDescendantByResId(View view, String resIdHint, int depth) {
        if (view == null || depth > 10 || view.getVisibility() != View.VISIBLE) return null;
        String entry = resolveResEntryName(view);
        if (entry != null && entry.contains(resIdHint)) {
            return view;
        }
        if (view instanceof ViewGroup vg) {
            for (int i = 0, c = vg.getChildCount(); i < c; i++) {
                View hit = findVisibleDescendantByResId(vg.getChildAt(i), resIdHint, depth + 1);
                if (hit != null) return hit;
            }
        }
        return null;
    }

    /** Bit 0: visible {@code .for-header-icon} ImageView; Bit 1: visible {@code .entry} ImageView. */
    private static int scanAccessPointsMenuIconFlags(View view, int depth) {
        if (view == null || depth > 8 || view.getVisibility() != View.VISIBLE) return 0;
        int flags = 0;
        if (view instanceof ImageView) {
            String t = readTag(view);
            if (t.contains(".for-header-icon")) flags |= 1;
            if (t.contains(".entry")) flags |= 2;
        }
        if (view instanceof ViewGroup vg) {
            for (int i = 0, c = vg.getChildCount(); i < c; i++) {
                flags |= scanAccessPointsMenuIconFlags(vg.getChildAt(i), depth + 1);
                if (flags == 3) return flags;
            }
        }
        return flags;
    }

    static String resolveResEntryName(View view) {
        int id = view.getId();
        if (id == View.NO_ID || id <= 0) return null;
        return resolveResEntryNameById(view.getResources(), id);
    }

    private static String resolveResEntryNameById(Resources res, int id) {
        if (res == null || id == View.NO_ID || id <= 0) return null;
        ConcurrentHashMap<Integer, String> map;
        synchronized (RES_ID_CACHE) {
            map = RES_ID_CACHE.computeIfAbsent(res, k -> new ConcurrentHashMap<>());
        }
        String cached = map.get(id);
        if (cached != null) return cached.isEmpty() ? null : cached;
        String name = "";
        try {
            String resolved = res.getResourceEntryName(id);
            if (resolved != null) name = resolved;
        } catch (Throwable ignored) { }
        map.putIfAbsent(id, name);
        return name.isEmpty() ? null : name;
    }

    private static String resolveKeyContentDescription(View view) {
        View cur = view;
        for (int depth = 0; depth < 5 && cur != null; depth++) {
            CharSequence cd = cur.getContentDescription();
            if (cd != null && cd.length() > 0) {
                return normalizeLower(cd);
            }
            if (isSoftKeyOwner(cur) || (depth > 0 && isStructuralBoundary(cur, readTag(cur)))) {
                break;
            }
            cur = cur.getParent() instanceof View p ? p : null;
        }
        return "";
    }

    /** Lowercases with {@link Locale#ROOT} and strips Turkish combining dot above ({@code U+0307}). */
    private static String normalizeLower(CharSequence cs) {
        if (cs == null || cs.length() == 0) return "";
        String lower = cs.toString().toLowerCase(Locale.ROOT);
        return lower.indexOf('\u0307') >= 0 ? lower.replace("\u0307", "") : lower;
    }

    private static boolean containsWord(String haystack, String word) {
        if (haystack == null || word == null || word.isEmpty()) return false;
        int len = haystack.length();
        int wLen = word.length();
        int from = 0;
        while (from <= len - wLen) {
            int idx = haystack.indexOf(word, from);
            if (idx < 0) return false;
            boolean startOk = idx == 0 || !Character.isLetterOrDigit(haystack.charAt(idx - 1));
            int end = idx + wLen;
            boolean endOk = end == len || !Character.isLetterOrDigit(haystack.charAt(end));
            if (startOk && endOk) return true;
            from = idx + 1;
        }
        return false;
    }

    private static String readTag(View view) {
        if (view == null) return "";
        Object raw = view.getTag();
        return raw instanceof String s ? s : "";
    }

    private static boolean containsAny(String haystack, String... needles) {
        if (haystack == null || haystack.isEmpty()) return false;
        for (String n : needles) {
            if (haystack.contains(n)) return true;
        }
        return false;
    }

    /**
     * Zero-allocation fine-stroke vector icon drawable with cached scale-dependent path effects
     * and gradients.
     */
    public static final class VectorIconDrawable extends Drawable {
        private final int iconType;
        private final int intrinsicPx;
        private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final RectF rectF = new RectF();

        private int baseColor;
        private int masterAlpha = 255;
        private boolean activated;
        private boolean selected;
        private boolean sawActivatedTrue;
        private boolean sawSelectedTrue;

        private float cachedScale = -1f;
        private boolean cachedLightTheme;
        private CornerPathEffect cachedShiftCorner;
        private CornerPathEffect cachedBackCorner;
        private LinearGradient cachedPencilGradient;

        VectorIconDrawable(int iconType, int color, float density, float sizeDp) {
            this.iconType = iconType;
            this.intrinsicPx = Math.max(16, Math.round(sizeDp * density));
            this.baseColor = color;

            strokePaint.setStyle(Paint.Style.STROKE);
            strokePaint.setStrokeCap(Paint.Cap.ROUND);
            strokePaint.setStrokeJoin(Paint.Join.ROUND);

            fillPaint.setStyle(Paint.Style.FILL);
            applyEffectiveColors();
        }

        public int getIconType() {
            return iconType;
        }

        public void setIconColor(int tintColor) {
            if (this.baseColor == tintColor) return;
            this.baseColor = tintColor;
            if (iconType == ICON_WRITING_TOOLS_GRADIENT) {
                cachedScale = -1f;
            }
            applyEffectiveColors();
            invalidateSelf();
        }

        private void applyEffectiveColors() {
            int modulated = modulateAlpha(baseColor, masterAlpha);
            strokePaint.setColor(modulated);
            fillPaint.setColor(modulated);
        }

        private static int modulateAlpha(int argb, int alpha) {
            if (alpha >= 255) return argb;
            int a = Math.round(((argb >>> 24) & 0xFF) * (alpha / 255f));
            return (a << 24) | (argb & 0x00FFFFFF);
        }

        private void ensureScaleCaches(float s) {
            boolean lightTheme = GlassHctColor.relativeLuminance(baseColor) < 0.30;
            if (Math.abs(s - cachedScale) < 0.01f
                    && (iconType != ICON_WRITING_TOOLS_GRADIENT || cachedLightTheme == lightTheme)) {
                return;
            }
            cachedScale = s;
            cachedLightTheme = lightTheme;
            if (iconType == ICON_SHIFT || iconType == ICON_SHIFTED || iconType == ICON_CAPS_LOCK) {
                cachedShiftCorner = new CornerPathEffect(1.45f * s);
            } else if (iconType == ICON_BACKSPACE) {
                cachedBackCorner = new CornerPathEffect(1.65f * s);
            } else if (iconType == ICON_WRITING_TOOLS_GRADIENT) {
                cachedPencilGradient = new LinearGradient(
                        5.0f * s, 19.0f * s, 18.5f * s, 5.5f * s,
                        lightTheme ? WRITING_GRADIENT_COLORS_LIGHT : WRITING_GRADIENT_COLORS_DARK,
                        WRITING_GRADIENT_STOPS, Shader.TileMode.CLAMP);
            }
        }

        @Override
        public int getIntrinsicWidth() {
            return intrinsicPx;
        }

        @Override
        public int getIntrinsicHeight() {
            return intrinsicPx;
        }

        @Override
        public boolean isAutoMirrored() {
            return iconType == ICON_BACK
                    || iconType == ICON_NEXT
                    || iconType == ICON_ENTER
                    || iconType == ICON_BACKSPACE;
        }

        @Override
        public boolean isStateful() {
            return iconType == ICON_SHIFT
                    || iconType == ICON_SHIFTED
                    || iconType == ICON_CAPS_LOCK;
        }

        @Override
        protected boolean onStateChange(int[] state) {
            if (!isStateful()) return false;
            boolean act = false;
            boolean sel = false;
            if (state != null) {
                for (int st : state) {
                    if (st == android.R.attr.state_activated) act = true;
                    else if (st == android.R.attr.state_selected) sel = true;
                }
            }
            if (act) sawActivatedTrue = true;
            if (sel) sawSelectedTrue = true;
            if (act != activated || sel != selected) {
                activated = act;
                selected = sel;
                invalidateSelf();
                return true;
            }
            return false;
        }

        @Override
        public void draw(Canvas canvas) {
            if (masterAlpha <= 0) return;
            Rect b = getBounds();
            int bw = b.width();
            int bh = b.height();
            if (bw <= 2 || bh <= 2) return;

            float size = Math.min(Math.min(bw, bh), intrinsicPx * 1.25f);
            float scale = size / 24f;
            float ox = b.left + (bw - size) * 0.5f;
            float oy = b.top + (bh - size) * 0.5f;
            ensureScaleCaches(scale);

            int saved = canvas.save();
            if (isAutoMirrored() && getLayoutDirection() == View.LAYOUT_DIRECTION_RTL) {
                canvas.scale(-1f, 1f, b.exactCenterX(), b.exactCenterY());
            }
            canvas.translate(ox, oy);
            try {
                switch (iconType) {
                    case ICON_MIC:
                        drawMic(canvas, scale);
                        break;
                    case ICON_MIC_SPARK:
                        drawMicSpark(canvas, scale);
                        break;
                    case ICON_EMOJI:
                        drawEmoji(canvas, scale);
                        break;
                    case ICON_SHIFT:
                        drawShift(canvas, scale, 0);
                        break;
                    case ICON_SHIFTED:
                        drawShift(canvas, scale, 1);
                        break;
                    case ICON_CAPS_LOCK:
                        drawShift(canvas, scale, 2);
                        break;
                    case ICON_BACKSPACE:
                        drawBackspace(canvas, scale);
                        break;
                    case ICON_BACK:
                        drawBackArrow(canvas, scale);
                        break;
                    case ICON_TOOLBOX:
                        drawToolbox(canvas, scale);
                        break;
                    case ICON_SEARCH:
                        drawSearch(canvas, scale);
                        break;
                    case ICON_ENTER:
                        drawEnter(canvas, scale);
                        break;
                    case ICON_DONE:
                        drawDone(canvas, scale);
                        break;
                    case ICON_NEXT:
                        drawNext(canvas, scale);
                        break;
                    case ICON_WRITING_TOOLS_GRADIENT:
                        drawWritingToolsGradient(canvas, scale);
                        break;
                    case ICON_CLOSE:
                        drawClose(canvas, scale);
                        break;
                    default:
                        break;
                }
            } finally {
                canvas.restoreToCount(saved);
            }
        }

        // The glyph color is slightly translucent, so strokes that touch each other share one path.
        // Drawn one by one, every crossing would show up as a darker spot.

        private void addLine(float x1, float y1, float x2, float y2) {
            path.moveTo(x1, y1);
            path.lineTo(x2, y2);
        }

        private void drawMic(Canvas canvas, float s) {
            strokePaint.setPathEffect(null);
            strokePaint.setStrokeWidth(1.78f * s);
            path.reset();
            rectF.set(8.8f * s, 3.6f * s, 15.2f * s, 13.6f * s);
            path.addRoundRect(rectF, 3.2f * s, 3.2f * s, Path.Direction.CW);
            rectF.set(5.9f * s, 7.6f * s, 18.1f * s, 16.9f * s);
            path.addArc(rectF, 12f, 156f);
            addLine(12f * s, 16.9f * s, 12f * s, 20.1f * s);
            addLine(9.7f * s, 20.2f * s, 14.3f * s, 20.2f * s);
            canvas.drawPath(path, strokePaint);
        }

        private void drawMicSpark(Canvas canvas, float s) {
            int saved = canvas.save();
            canvas.translate(-0.8f * s, 0.6f * s);
            drawMic(canvas, s);
            canvas.restoreToCount(saved);
            fillPaint.setPathEffect(null);
            drawFourPointSparkle(canvas, 19.7f * s, 5.0f * s, 3.7f * s);
        }

        private void drawEmoji(Canvas canvas, float s) {
            strokePaint.setPathEffect(null);
            strokePaint.setStrokeWidth(1.75f * s);
            canvas.drawCircle(12f * s, 12f * s, 8.4f * s, strokePaint);
            canvas.drawCircle(9.15f * s, 10.15f * s, 1.12f * s, fillPaint);
            canvas.drawCircle(14.85f * s, 10.15f * s, 1.12f * s, fillPaint);
            rectF.set(8.0f * s, 8.5f * s, 16.0f * s, 16.1f * s);
            canvas.drawArc(rectF, 26f, 128f, false, strokePaint);
        }

        private void drawShift(Canvas canvas, float s, int mode) {
            boolean locked = selected || (mode == 2 && !sawSelectedTrue);
            boolean filled = locked || activated || (mode == 1 && !sawActivatedTrue && !sawSelectedTrue);
            float liftY = locked ? -1.45f * s : 0f;

            strokePaint.setStrokeWidth(1.78f * s);
            strokePaint.setPathEffect(cachedShiftCorner);
            fillPaint.setPathEffect(cachedShiftCorner);

            path.reset();
            path.moveTo(12f * s, 4.3f * s + liftY);
            path.lineTo(19.4f * s, 12.1f * s + liftY);
            path.lineTo(15.2f * s, 12.1f * s + liftY);
            path.lineTo(15.2f * s, 18.4f * s + liftY);
            path.lineTo(8.8f * s, 18.4f * s + liftY);
            path.lineTo(8.8f * s, 12.1f * s + liftY);
            path.lineTo(4.6f * s, 12.1f * s + liftY);
            path.close();

            if (filled) {
                strokePaint.setStrokeWidth(0.6f * s);
                strokePaint.setStyle(Paint.Style.FILL_AND_STROKE);
                canvas.drawPath(path, strokePaint);
                strokePaint.setStyle(Paint.Style.STROKE);
                if (locked) {
                    fillPaint.setPathEffect(null);
                    float barH = 2.15f * s;
                    rectF.set(7.6f * s, 19.3f * s, 16.4f * s, 19.3f * s + barH);
                    canvas.drawRoundRect(rectF, barH * 0.5f, barH * 0.5f, fillPaint);
                }
            } else {
                canvas.drawPath(path, strokePaint);
            }
            strokePaint.setPathEffect(null);
            fillPaint.setPathEffect(null);
        }

        private void drawToolbox(Canvas canvas, float s) {
            strokePaint.setPathEffect(null);
            strokePaint.setStrokeWidth(1.68f * s);
            path.reset();
            rectF.set(3.8f * s, 7.6f * s, 20.2f * s, 19.2f * s);
            path.addRoundRect(rectF, 2.35f * s, 2.35f * s, Path.Direction.CW);

            path.moveTo(8.8f * s, 7.6f * s);
            path.lineTo(8.8f * s, 5.7f * s);
            path.quadTo(8.8f * s, 4.4f * s, 10.1f * s, 4.4f * s);
            path.lineTo(13.9f * s, 4.4f * s);
            path.quadTo(15.2f * s, 4.4f * s, 15.2f * s, 5.7f * s);
            path.lineTo(15.2f * s, 7.6f * s);

            addLine(4.0f * s, 12.6f * s, 20.0f * s, 12.6f * s);
            addLine(12.0f * s, 12.6f * s, 12.0f * s, 15.2f * s);
            canvas.drawPath(path, strokePaint);
        }

        private void drawSearch(Canvas canvas, float s) {
            strokePaint.setPathEffect(null);
            strokePaint.setStrokeWidth(1.88f * s);
            path.reset();
            path.addCircle(10.6f * s, 10.6f * s, 6.2f * s, Path.Direction.CW);
            addLine(15.1f * s, 15.1f * s, 19.7f * s, 19.7f * s);
            canvas.drawPath(path, strokePaint);
        }

        private void drawEnter(Canvas canvas, float s) {
            strokePaint.setPathEffect(null);
            strokePaint.setStrokeWidth(1.85f * s);
            path.reset();
            path.moveTo(18.6f * s, 6.6f * s);
            path.lineTo(18.6f * s, 12.1f * s);
            path.quadTo(18.6f * s, 14.1f * s, 16.6f * s, 14.1f * s);
            path.lineTo(5.8f * s, 14.1f * s);

            path.moveTo(9.8f * s, 10.1f * s);
            path.lineTo(5.6f * s, 14.1f * s);
            path.lineTo(9.8f * s, 18.1f * s);
            canvas.drawPath(path, strokePaint);
        }

        private void drawDone(Canvas canvas, float s) {
            strokePaint.setPathEffect(null);
            strokePaint.setStrokeWidth(1.92f * s);
            path.reset();
            path.moveTo(5.2f * s, 12.4f * s);
            path.lineTo(9.8f * s, 17.0f * s);
            path.lineTo(19.0f * s, 7.6f * s);
            canvas.drawPath(path, strokePaint);
        }

        private void drawNext(Canvas canvas, float s) {
            strokePaint.setPathEffect(null);
            strokePaint.setStrokeWidth(1.85f * s);
            path.reset();
            addLine(5.0f * s, 12.0f * s, 18.8f * s, 12.0f * s);
            path.moveTo(13.2f * s, 6.4f * s);
            path.lineTo(19.0f * s, 12.0f * s);
            path.lineTo(13.2f * s, 17.6f * s);
            canvas.drawPath(path, strokePaint);
        }

        private void drawWritingToolsGradient(Canvas canvas, float s) {
            strokePaint.setPathEffect(null);
            strokePaint.setStrokeWidth(1.85f * s);
            strokePaint.setAlpha(masterAlpha);
            strokePaint.setShader(cachedPencilGradient);

            path.reset();
            path.moveTo(5.6f * s, 18.4f * s);
            path.lineTo(6.9f * s, 13.7f * s);
            path.lineTo(14.6f * s, 6.0f * s);
            path.quadTo(15.9f * s, 4.7f * s, 17.2f * s, 6.0f * s);
            path.lineTo(18.0f * s, 6.8f * s);
            path.quadTo(19.3f * s, 8.1f * s, 18.0f * s, 9.4f * s);
            path.lineTo(10.3f * s, 17.1f * s);
            path.close();
            canvas.drawPath(path, strokePaint);

            canvas.drawLine(12.8f * s, 7.8f * s, 16.2f * s, 11.2f * s, strokePaint);
            strokePaint.setShader(null);

            fillPaint.setPathEffect(null);
            int sparkleWarm = cachedLightTheme ? 0xFFEA580C : 0xFFFFA37D;
            int sparkleCool = cachedLightTheme ? 0xFF0284C7 : 0xFF7ECEFF;
            fillPaint.setColor(modulateAlpha(sparkleWarm, masterAlpha));
            drawFourPointSparkle(canvas, 6.4f * s, 7.6f * s, 2.75f * s);

            fillPaint.setColor(modulateAlpha(sparkleCool, masterAlpha));
            drawFourPointSparkle(canvas, 17.6f * s, 16.9f * s, 2.75f * s);

            applyEffectiveColors();
        }

        private void drawFourPointSparkle(Canvas canvas, float cx, float cy, float r) {
            float inner = r * 0.30f;
            path.reset();
            path.moveTo(cx, cy - r);
            path.quadTo(cx + inner * 0.4f, cy - inner * 0.4f, cx + r, cy);
            path.quadTo(cx + inner * 0.4f, cy + inner * 0.4f, cx, cy + r);
            path.quadTo(cx - inner * 0.4f, cy + inner * 0.4f, cx - r, cy);
            path.quadTo(cx - inner * 0.4f, cy - inner * 0.4f, cx, cy - r);
            path.close();
            canvas.drawPath(path, fillPaint);
        }

        private void drawBackspace(Canvas canvas, float s) {
            strokePaint.setStrokeWidth(1.78f * s);
            strokePaint.setPathEffect(cachedBackCorner);
            path.reset();
            path.moveTo(3.5f * s, 12.0f * s);
            path.lineTo(8.5f * s, 5.9f * s);
            path.lineTo(19.9f * s, 5.9f * s);
            path.lineTo(19.9f * s, 18.1f * s);
            path.lineTo(8.5f * s, 18.1f * s);
            path.close();
            canvas.drawPath(path, strokePaint);

            strokePaint.setPathEffect(null);
            strokePaint.setStrokeWidth(1.78f * s);
            path.reset();
            addLine(11.3f * s, 9.6f * s, 16.1f * s, 14.4f * s);
            addLine(16.1f * s, 9.6f * s, 11.3f * s, 14.4f * s);
            canvas.drawPath(path, strokePaint);
        }

        private void drawClose(Canvas canvas, float s) {
            strokePaint.setPathEffect(null);
            strokePaint.setStrokeWidth(1.88f * s);
            path.reset();
            addLine(6.5f * s, 6.5f * s, 17.5f * s, 17.5f * s);
            addLine(17.5f * s, 6.5f * s, 6.5f * s, 17.5f * s);
            canvas.drawPath(path, strokePaint);
        }

        private void drawBackArrow(Canvas canvas, float s) {
            strokePaint.setPathEffect(null);
            strokePaint.setStrokeWidth(1.24f * s);
            path.reset();
            addLine(19.6f * s, 12.0f * s, 4.8f * s, 12.0f * s);
            path.moveTo(11.8f * s, 5.0f * s);
            path.lineTo(4.7f * s, 12.0f * s);
            path.lineTo(11.8f * s, 19.0f * s);
            canvas.drawPath(path, strokePaint);
        }

        @Override
        public void setAlpha(int alpha) {
            int clamped = Math.max(0, Math.min(255, alpha));
            if (clamped != masterAlpha) {
                masterAlpha = clamped;
                applyEffectiveColors();
                invalidateSelf();
            }
        }

        @Override
        public int getAlpha() {
            return masterAlpha;
        }

        @Override
        public void setColorFilter(ColorFilter colorFilter) {
            strokePaint.setColorFilter(colorFilter);
            fillPaint.setColorFilter(colorFilter);
            invalidateSelf();
        }

        @Override
        public void setTint(int tintColor) {
            setIconColor(tintColor);
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }
}
