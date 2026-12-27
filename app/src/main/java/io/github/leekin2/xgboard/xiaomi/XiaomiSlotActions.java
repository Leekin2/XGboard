package io.github.leekin2.xgboard.xiaomi;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.content.res.TypedArray;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.inputmethodservice.InputMethodService;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.TextUtils;
import android.util.Log;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;
import android.view.inputmethod.InputMethodSubtype;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.PopupWindow;
import android.widget.RelativeLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.Collections;
import java.util.List;
import java.util.Set;

/**
 * Implements the 13 extra bar functions, 4-column grid picker, Gboard-compatible voice
 * and language switching, and full left/right slot touch-stability fixes.
 */
final class XiaomiSlotActions {
    static final String[] CUSTOM_VALUES = {
            "kashi_emoji", "kashi_translate", "kashi_hide", "kashi_paste",
            "kashi_copy", "kashi_cut", "kashi_select_all", "kashi_undo",
            "kashi_redo", "kashi_start", "kashi_end", "kashi_clear", "kashi_copypaste"
    };
    static final String[] CUSTOM_TITLES = {
            "Emoji", "Translate", "Hide keyboard", "Paste",
            "Copy", "Cut", "Select all", "Undo",
            "Redo", "Jump to start", "Jump to end", "Clear text", "Copy / Paste"
    };
    /** What each action does, in the order of {@link #CUSTOM_VALUES}; shown on the settings page. */
    static final String[] CUSTOM_DESCRIPTIONS = {
            "Tap to open emoji", "Tap to translate while typing", "Tap to close the keyboard",
            "Tap to paste the last copied text",
            "Tap to copy the selected text, or all of it if nothing is selected",
            "Tap to cut the selected text, or all of it if nothing is selected",
            "Tap to select all text", "Tap to undo the last change", "Tap to bring back what was undone",
            "Tap to move the cursor to the start of the text", "Tap to move the cursor to the end of the text",
            "Tap to delete all text", "Tap to copy, tap again to paste"
    };
    static final int[] CUSTOM_ICONS = {
            XiaomiLineIcon.EMOJI, XiaomiLineIcon.TRANSLATE, XiaomiLineIcon.COLLAPSE, XiaomiLineIcon.CLIPBOARD,
            XiaomiLineIcon.COPY, XiaomiLineIcon.CUT, XiaomiLineIcon.SELECT_ALL, XiaomiLineIcon.UNDO,
            XiaomiLineIcon.REDO, XiaomiLineIcon.TO_START, XiaomiLineIcon.TO_END, XiaomiLineIcon.CLEAR_TEXT,
            XiaomiLineIcon.COPY
    };

    private static final Set<String> XIAOMI_IMES = Set.of(
            "com.baidu.input_mi", "com.baidu.input_heisha",
            "com.sohu.inputmethod.sogou.xiaomi",
            "com.iflytek.inputmethod.miui", "com.iflytek.inputmethod.blackshark",
            "com.miui.inputmethod", "com.xiaomi.type", "com.miui.catcherpatch");

    private static final int DEFAULT_ACCENT_COLOR = 0xFF0D84FF;
    private static final int TAG_GESTURE_EXCLUSION_SET = 0x58474201;
    private static final int TAG_SLOT_BASE_METRICS = 0x58474202;
    private static final int TAG_FUNCTION_GRID = 0x58474203;
    private static final int TAG_DIM_RUNNER = 0x58474204;
    private static final int TAG_EXCLUSION_SIZE = 0x58474205;
    private static final long DIM_POLL_MS = 350L;

    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());

    private static volatile ClassLoader sPhraseCl;
    private static volatile String sLeftCustom;
    private static volatile String sRightCustom;
    private static Runnable sPendingLangCheck;

    private XiaomiSlotActions() { }

    static void bindClassLoader(ClassLoader phraseCl) {
        sPhraseCl = phraseCl;
    }

    static int customIndex(String key) {
        if (key == null) return -1;
        for (int i = 0; i < CUSTOM_VALUES.length; i++) {
            if (CUSTOM_VALUES[i].equals(key)) return i;
        }
        return -1;
    }

    static InputMethodService currentIms() {
        Class<?> mgrCls = XiaomiEngineConfig.findClass("com.miui.inputmethod.InputMethodBottomManager", sPhraseCl);
        Object helper = XiaomiEngineConfig.getStaticField(mgrCls, "sBottomViewHelper");
        Object ims = XiaomiEngineConfig.getObjectField(helper, "mInputMethodService");
        return ims instanceof InputMethodService s ? s : null;
    }

    static boolean isAvailable(String key) {
        return isAvailable(key, null);
    }

    static boolean isAvailable(String key, Context fallbackCtx) {
        InputMethodService ims = currentIms();
        if (ims == null && fallbackCtx instanceof InputMethodService s) {
            ims = s;
        }
        if ("kashi_emoji".equals(key)) {
            return ims != null && XiaomiGboardBridge.isGboard(ims) && Build.VERSION.SDK_INT >= 34;
        }
        if ("kashi_translate".equals(key)) {
            return ims != null && XiaomiGboardBridge.canOpenExtension(ims, XiaomiGboardBridge.TRANSLATE_EXT);
        }
        return true;
    }

    static boolean needsGboardActionRefresh(Context ctx, List<?> values) {
        if (values == null) return false;
        if (!values.contains("kashi_emoji") && isAvailable("kashi_emoji", ctx)) {
            return true;
        }
        return !values.contains("kashi_translate") && isAvailable("kashi_translate", ctx);
    }

    static String filterLeft(String key) {
        return (customIndex(key) < 0 || isAvailable(key)) ? key : "switch_input_method";
    }

    static String filterRight(String key) {
        return (customIndex(key) < 0 || isAvailable(key)) ? key : "clipboard_phrase";
    }

    @SuppressWarnings("unchecked")
    static void extendFunctionList(Context context) {
        try {
            Class<?> utilCls = XiaomiEngineConfig.findClass("com.miui.inputmethod.InputMethodUtil", sPhraseCl);
            Object vObj = XiaomiEngineConfig.getStaticField(utilCls, "sBottomValueList");
            Object tObj = XiaomiEngineConfig.getStaticField(utilCls, "sFunctionTitleList");
            if (!(vObj instanceof List<?> rawValues) || !(tObj instanceof List<?> rawTitles)) return;
            List<String> values = (List<String>) rawValues;
            List<String> titles = (List<String>) rawTitles;

            // Remove existing custom entries by paired index so stock titles are never desynced.
            int minLen = Math.min(values.size(), titles.size());
            for (int i = minLen - 1; i >= 0; i--) {
                if (customIndex(values.get(i)) >= 0) {
                    values.remove(i);
                    titles.remove(i);
                }
            }
            for (int i = values.size() - 1; i >= 0; i--) {
                if (customIndex(values.get(i)) >= 0) {
                    values.remove(i);
                }
            }
            if (values.size() != titles.size()) {
                Log.w(XiaomiEngineConfig.TAG, "function lists differ: " + values.size() + "/" + titles.size());
                return;
            }
            for (int i = 0; i < CUSTOM_VALUES.length; i++) {
                if (isAvailable(CUSTOM_VALUES[i], context)) {
                    values.add(CUSTOM_VALUES[i]);
                    titles.add(XiaomiStrings.t(context, CUSTOM_TITLES[i]));
                }
            }
        } catch (Throwable t) {
            Log.e(XiaomiEngineConfig.TAG, "extendFunctionList failed", t);
        }
    }

    static void afterFunctionChanged(Context context) {
        refreshCustomSlots(context, sPhraseCl);
        stabilizeSlots(sPhraseCl);
    }

    /**
     * Ensures left/right custom slot icons, click listeners, and dim state remain intact after
     * initial bar creation, rotation rebuilds, or {@code setFunctionChanged}.
     */
    static void refreshCustomSlots(Context context, ClassLoader phraseCl) {
        try {
            ClassLoader cl = phraseCl != null ? phraseCl : sPhraseCl;
            if (cl == null) return;
            Class<?> utilCls = XiaomiEngineConfig.findClass("com.miui.inputmethod.InputMethodUtil", cl);
            Class<?> mgrCls = XiaomiEngineConfig.findClass("com.miui.inputmethod.InputMethodBottomManager", cl);
            if (utilCls == null || mgrCls == null) return;
            String leftKey = (String) XiaomiEngineConfig.getStaticField(utilCls, "sLeftSelectedKey");
            String rightKey = (String) XiaomiEngineConfig.getStaticField(utilCls, "sRightSelectedKey");
            View leftLayout = (View) XiaomiEngineConfig.getStaticField(mgrCls, "sLeftLayout");
            View rightLayout = (View) XiaomiEngineConfig.getStaticField(mgrCls, "sRightLayout");
            View leftButton = (View) XiaomiEngineConfig.getStaticField(mgrCls, "sLeftButton");
            View rightButton = (View) XiaomiEngineConfig.getStaticField(mgrCls, "sRightButton");

            sLeftCustom = customIndex(leftKey) >= 0 ? leftKey : null;
            sRightCustom = customIndex(rightKey) >= 0 ? rightKey : null;

            if (sLeftCustom != null) {
                setupCustomSlot(leftKey, leftLayout, leftButton, true);
            } else if (leftButton != null) {
                stopDimWatch(leftButton);
                if (leftButton.getAlpha() != 1.0f) leftButton.setAlpha(1.0f);
            }
            if (sRightCustom != null) {
                setupCustomSlot(rightKey, rightLayout, rightButton, false);
            } else if (rightButton != null) {
                stopDimWatch(rightButton);
                if (rightButton.getAlpha() != 1.0f) rightButton.setAlpha(1.0f);
            }
        } catch (Throwable t) {
            Log.e(XiaomiEngineConfig.TAG, "refreshCustomSlots failed", t);
        }
    }

    /**
     * Fixes every root cause of left/right slot unresponsiveness:
     * 1. Idempotently converts horizontal outer margin into inner padding (and grows fixed widths)
     *    so [0..margin] at the edge is inside clickable bounds without shifting or clipping the icon.
     * 2. Excludes slot bounds from HyperOS system back-gesture interception.
     * 3. Ensures child ImageView / red-dot badge never intercept or steal touches.
     * 4. Prevents cloud-clipboard bubble flags from lingering on non-clipboard slots.
     * 5. Keeps clickable/longClickable/enabled/z-order valid without layout churn.
     */
    static void stabilizeSlots(ClassLoader phraseCl) {
        try {
            ClassLoader cl = phraseCl != null ? phraseCl : sPhraseCl;
            Class<?> utilCls = XiaomiEngineConfig.findClass("com.miui.inputmethod.InputMethodUtil", cl);
            Class<?> mgrCls = XiaomiEngineConfig.findClass("com.miui.inputmethod.InputMethodBottomManager", cl);
            if (mgrCls == null) return;
            String leftKey = (String) XiaomiEngineConfig.getStaticField(utilCls, "sLeftSelectedKey");
            String rightKey = (String) XiaomiEngineConfig.getStaticField(utilCls, "sRightSelectedKey");
            View leftLayout = (View) XiaomiEngineConfig.getStaticField(mgrCls, "sLeftLayout");
            View rightLayout = (View) XiaomiEngineConfig.getStaticField(mgrCls, "sRightLayout");
            View leftButton = (View) XiaomiEngineConfig.getStaticField(mgrCls, "sLeftButton");
            View rightButton = (View) XiaomiEngineConfig.getStaticField(mgrCls, "sRightButton");
            View leftRed = (View) XiaomiEngineConfig.getStaticField(mgrCls, "sLeftRedPoint");
            View rightRed = (View) XiaomiEngineConfig.getStaticField(mgrCls, "sRightRedPoint");
            stabilizeSlot(leftLayout, leftButton, leftRed, leftKey, true);
            stabilizeSlot(rightLayout, rightButton, rightRed, rightKey, false);
        } catch (Throwable ignored) { }
    }

    private static void stabilizeSlot(View layout, View button, View redPoint, String key, boolean isLeft) {
        if (button != null) {
            button.setClickable(false);
            button.setFocusable(false);
            button.setLongClickable(false);
        }
        if (redPoint != null) {
            redPoint.setClickable(false);
            redPoint.setFocusable(false);
            redPoint.setLongClickable(false);
        }

        if (!"clipboard_phrase".equals(key)) {
            Class<?> clipCls = XiaomiEngineConfig.findClass("com.miui.inputmethod.MiuiClipboardManager", sPhraseCl);
            XiaomiEngineConfig.setStaticBoolean(clipCls,
                    isLeft ? "sCanPopCloudClipboardViewLeft" : "sCanPopCloudClipboardViewRight", false);
        }

        if (layout == null || "no_function".equals(key)) return;

        // Idempotently convert outer start/end margin into inner padding using recorded base metrics
        // so repeated calls / orientation changes never accumulate padding or clip fixed-width slots.
        ViewGroup.LayoutParams rawLp = layout.getLayoutParams();
        if (rawLp instanceof ViewGroup.MarginLayoutParams lp) {
            int[] screenMetrics = readRealWindowMetrics(layout.getContext());
            int orientation = screenMetrics[0];
            int screenW = screenMetrics[1];
            int[] base = layout.getTag(TAG_SLOT_BASE_METRICS) instanceof int[] b && b.length == 6 ? b : null;
            if (base == null) {
                base = new int[]{
                        layout.getPaddingStart(),
                        layout.getPaddingEnd(),
                        lp.width,
                        0,
                        orientation,
                        screenW
                };
                layout.setTag(TAG_SLOT_BASE_METRICS, base);
            } else if (base[4] != orientation || base[5] != screenW) {
                // Orientation or multi-window width changed: refresh base metrics only when fresh
                // margins arrive (or revert prior shift first) so stale dimensions never carry over.
                int prevShift = base[3];
                int curMargin = isLeft ? lp.getMarginStart() : lp.getMarginEnd();
                if (curMargin > 0) {
                    int freshPadStart = layout.getPaddingStart();
                    int freshPadEnd = layout.getPaddingEnd();
                    if (prevShift > 0) {
                        if (isLeft && freshPadStart == base[0] + prevShift) {
                            freshPadStart = base[0];
                        } else if (!isLeft && freshPadEnd == base[1] + prevShift) {
                            freshPadEnd = base[1];
                        }
                    }
                    int freshWidth = (prevShift > 0 && lp.width > 0 && lp.width == base[2] + prevShift)
                            ? base[2] : lp.width;
                    base[0] = freshPadStart;
                    base[1] = freshPadEnd;
                    base[2] = freshWidth;
                    base[3] = 0;
                    base[4] = orientation;
                    base[5] = screenW;
                } else if (prevShift > 0) {
                    boolean reverted = false;
                    if (isLeft && layout.getPaddingStart() == base[0] + prevShift) {
                        layout.setPaddingRelative(
                                base[0], layout.getPaddingTop(), layout.getPaddingEnd(), layout.getPaddingBottom());
                        reverted = true;
                    } else if (!isLeft && layout.getPaddingEnd() == base[1] + prevShift) {
                        layout.setPaddingRelative(
                                layout.getPaddingStart(), layout.getPaddingTop(), base[1], layout.getPaddingBottom());
                        reverted = true;
                    }
                    if (lp.width > 0 && base[2] > 0 && lp.width == base[2] + prevShift) {
                        lp.width = base[2];
                        reverted = true;
                    }
                    base[3] = 0;
                    if (reverted) {
                        layout.setLayoutParams(lp);
                    }
                }
            }
            boolean changed = false;
            if (isLeft && lp.getMarginStart() > 0) {
                int shift = lp.getMarginStart();
                int targetPadStart = base[0] + shift;
                if (layout.getPaddingStart() != targetPadStart) {
                    layout.setPaddingRelative(
                            targetPadStart,
                            layout.getPaddingTop(),
                            layout.getPaddingEnd(),
                            layout.getPaddingBottom());
                }
                if (base[2] > 0 && lp.width != base[2] + shift) {
                    lp.width = base[2] + shift;
                }
                lp.setMarginStart(0);
                base[3] = shift;
                changed = true;
            } else if (!isLeft && lp.getMarginEnd() > 0) {
                int shift = lp.getMarginEnd();
                int targetPadEnd = base[1] + shift;
                if (layout.getPaddingEnd() != targetPadEnd) {
                    layout.setPaddingRelative(
                            layout.getPaddingStart(),
                            layout.getPaddingTop(),
                            targetPadEnd,
                            layout.getPaddingBottom());
                }
                if (base[2] > 0 && lp.width != base[2] + shift) {
                    lp.width = base[2] + shift;
                }
                lp.setMarginEnd(0);
                base[3] = shift;
                changed = true;
            }
            if (changed) {
                layout.setLayoutParams(lp);
            }
        }

        attachSystemGestureExclusion(layout);
        if (layout.getVisibility() == View.VISIBLE) {
            if (!layout.isEnabled()) layout.setEnabled(true);
            if (!layout.isClickable()) layout.setClickable(true);
            if (!layout.isLongClickable()) layout.setLongClickable(true);
            if (layout.getTranslationZ() < 1.0f) {
                layout.setTranslationZ(1.0f);
            }
        }
    }

    private static int[] readRealWindowMetrics(Context ctx) {
        try {
            if (ctx != null) {
                WindowManager wm = ctx.getSystemService(WindowManager.class);
                if (wm != null) {
                    Rect b = wm.getCurrentWindowMetrics().getBounds();
                    int w = b.width();
                    int h = b.height();
                    if (w > 0 && h > 0) {
                        int orient = w > h ? Configuration.ORIENTATION_LANDSCAPE : Configuration.ORIENTATION_PORTRAIT;
                        return new int[]{orient, w};
                    }
                }
            }
        } catch (Throwable ignored) { }
        try {
            Resources sys = Resources.getSystem();
            return new int[]{sys.getConfiguration().orientation, sys.getDisplayMetrics().widthPixels};
        } catch (Throwable ignored) {
            return new int[]{Configuration.ORIENTATION_PORTRAIT, 0};
        }
    }

    private static void attachSystemGestureExclusion(View layout) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return;
        if (!Boolean.TRUE.equals(layout.getTag(TAG_GESTURE_EXCLUSION_SET))) {
            layout.setTag(TAG_GESTURE_EXCLUSION_SET, Boolean.TRUE);
            layout.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
                if ((r - l) != (or - ol) || (b - t) != (ob - ot)) {
                    applyExclusionRect(v);
                }
            });
        }
        applyExclusionRect(layout);
    }

    private static void applyExclusionRect(View view) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return;
        int w = view.getWidth();
        int h = view.getHeight();
        if (w <= 0 || h <= 0) return;
        long key = (((long) w) << 32) | (h & 0xFFFFFFFFL);
        if (view.getTag(TAG_EXCLUSION_SIZE) instanceof Long prev && prev == key) {
            return;
        }
        view.setTag(TAG_EXCLUSION_SIZE, key);
        view.setSystemGestureExclusionRects(Collections.singletonList(new Rect(0, 0, w, h)));
    }

    /**
     * Guards against the HyperOS MATCH_PARENT (-1) height bug in {@code setMiuiBottomMargin}
     * that sets negative {@code sBottomAreaMargin} and shifts the bar out of alignment.
     */
    static boolean handleSetBottomMargin(Context context, ClassLoader phraseCl) {
        Class<?> mgrCls = XiaomiEngineConfig.findClass("com.miui.inputmethod.InputMethodBottomManager", phraseCl);
        Class<?> utilCls = XiaomiEngineConfig.findClass("com.miui.inputmethod.InputMethodUtil", phraseCl);
        if (mgrCls == null || utilCls == null) return false;

        if (XiaomiEngineConfig.isCompactBar()) {
            XiaomiEngineConfig.callStaticMethod(utilCls, "updateBottomMargin", 0);
            XiaomiEngineConfig.callStaticMethod(mgrCls, "updateBottomMarginReal", 0);
            return true;
        }

        Object helper = XiaomiEngineConfig.getStaticField(mgrCls, "sBottomViewHelper");
        if (helper == null) return true;
        if (!Boolean.TRUE.equals(XiaomiEngineConfig.callStaticMethod(utilCls, "isShowNavigationHandle"))) {
            XiaomiEngineConfig.callStaticMethod(utilCls, "updateBottomMargin", 0);
            XiaomiEngineConfig.callStaticMethod(mgrCls, "updateBottomMarginReal", 0);
            return true;
        }

        View bottomView = (View) XiaomiEngineConfig.getStaticField(mgrCls, "sBottomView");
        View leftBtn = (View) XiaomiEngineConfig.getStaticField(mgrCls, "sLeftButton");
        if (bottomView == null || leftBtn == null || context == null) return true;

        int barH = bottomView.getLayoutParams() != null && bottomView.getLayoutParams().height > 0
                ? bottomView.getLayoutParams().height
                : Math.max(bottomView.getHeight(), bottomView.getMeasuredHeight());
        if (barH <= 0) {
            barH = XiaomiEngineConfig.getStaticInt(utilCls, "sBottomAreaHeight", 0);
        }
        int btnH = leftBtn.getLayoutParams() != null && leftBtn.getLayoutParams().height > 0
                ? leftBtn.getLayoutParams().height
                : leftBtn.getHeight();
        int topMargin = leftBtn.getLayoutParams() instanceof ViewGroup.MarginLayoutParams lp
                ? lp.topMargin : 0;
        int spaceBelow = Math.max(0, barH - btnH - topMargin);
        int gestureLineH = Math.max(0, (int) callIntStatic(utilCls, "getGestureLineHeight", context));
        int computed = spaceBelow >= gestureLineH ? 0 : Math.max(0, gestureLineH - spaceBelow);
        XiaomiEngineConfig.callStaticMethod(utilCls, "updateBottomMargin", computed);
        if (context.getApplicationInfo().targetSdkVersion < 35) {
            XiaomiEngineConfig.callStaticMethod(mgrCls, "updateBottomMarginReal", -computed);
        } else {
            XiaomiEngineConfig.callStaticMethod(mgrCls, "updateBottomMarginReal", 0);
        }
        return true;
    }

    /** Resets shared listener press state on DOWN/UP/CANCEL and dismisses stale arc popup on DOWN/CANCEL. */
    static void resetListenerOnTouch(Object listener, MotionEvent event) {
        if (event == null) return;
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN
                || action == MotionEvent.ACTION_UP
                || action == MotionEvent.ACTION_CANCEL) {
            if (listener != null) {
                XiaomiEngineConfig.setBooleanField(listener, "mIsLongPressed", false);
            }
        }
        if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_CANCEL) {
            XiaomiArcMenu.dismissImmediate();
        }
    }

    private static void setupCustomSlot(String key, View layout, View button, boolean isLeft) {
        if (layout == null || button == null) return;
        int idx = customIndex(key);
        if (idx < 0) return;

        Class<?> clipCls = XiaomiEngineConfig.findClass("com.miui.inputmethod.MiuiClipboardManager", sPhraseCl);
        XiaomiEngineConfig.setStaticBoolean(clipCls,
                isLeft ? "sCanPopCloudClipboardViewLeft" : "sCanPopCloudClipboardViewRight", false);

        layout.setVisibility(View.VISIBLE);
        int initColor = XiaomiBarEngine.isActiveDarkMode(layout.getContext()) ? 0xE6FFFFFF : 0xCC1C1E22;
        if (button.getBackground() instanceof XiaomiLineIcon existing) {
            existing.setType(CUSTOM_ICONS[idx]);
        } else {
            button.setBackground(new XiaomiLineIcon(CUSTOM_ICONS[idx], initColor));
        }

        Class<?> utilCls = XiaomiEngineConfig.findClass("com.miui.inputmethod.InputMethodUtil", sPhraseCl);
        Object idsObj = XiaomiEngineConfig.getStaticField(utilCls, "sIconDrawableIdList");
        if (idsObj instanceof List<?> ids && !ids.isEmpty()) {
            layout.setTag(ids.get(ids.size() - 1));
        }

        layout.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            runCustom(key);
            applyDim(button, isLeft);
        });
        layout.setContentDescription(XiaomiStrings.t(layout.getContext(), CUSTOM_TITLES[idx]));
        scheduleDimWatch(button, isLeft, key);
    }

    private static boolean needsDynamicDim(String key) {
        return "kashi_copypaste".equals(key) || "kashi_undo".equals(key) || "kashi_redo".equals(key);
    }

    static void cancelPendingDimWatchers() {
        Runnable prevLang = sPendingLangCheck;
        if (prevLang != null) {
            sPendingLangCheck = null;
            MAIN_HANDLER.removeCallbacks(prevLang);
        }
        try {
            ClassLoader cl = sPhraseCl;
            if (cl == null) return;
            Class<?> mgrCls = XiaomiEngineConfig.findClass("com.miui.inputmethod.InputMethodBottomManager", cl);
            if (mgrCls == null) return;
            if (XiaomiEngineConfig.getStaticField(mgrCls, "sLeftButton") instanceof View lv) {
                stopDimWatch(lv);
            }
            if (XiaomiEngineConfig.getStaticField(mgrCls, "sRightButton") instanceof View rv) {
                stopDimWatch(rv);
            }
        } catch (Throwable ignored) { }
    }

    private static void stopDimWatch(View button) {
        if (button == null) return;
        Object prev = button.getTag(TAG_DIM_RUNNER);
        if (prev instanceof Runnable r) {
            MAIN_HANDLER.removeCallbacks(r);
            button.setTag(TAG_DIM_RUNNER, null);
        }
    }

    private static void scheduleDimWatch(View button, boolean isLeft, String key) {
        stopDimWatch(button);
        applyDim(button, isLeft);
        if (!needsDynamicDim(key)) return;
        Runnable poll = new Runnable() {
            @Override
            public void run() {
                String activeKey = isLeft ? sLeftCustom : sRightCustom;
                if (!button.isAttachedToWindow() || !button.isShown()
                        || activeKey == null || !needsDynamicDim(activeKey)) {
                    button.setTag(TAG_DIM_RUNNER, null);
                    return;
                }
                applyDim(button, isLeft);
                MAIN_HANDLER.postDelayed(this, DIM_POLL_MS);
            }
        };
        button.setTag(TAG_DIM_RUNNER, poll);
        MAIN_HANDLER.postDelayed(poll, DIM_POLL_MS);
    }

    private static void applyDim(View button, boolean isLeft) {
        try {
            String key = isLeft ? sLeftCustom : sRightCustom;
            if ("kashi_copypaste".equals(key)) {
                InputMethodService ims = currentIms();
                XiaomiCopyPasteHelper.check(ims);
                if (button.getBackground() instanceof XiaomiLineIcon icon) {
                    icon.setType(XiaomiCopyPasteHelper.isPasteMode(ims)
                            ? XiaomiLineIcon.CLIPBOARD : XiaomiLineIcon.COPY);
                }
            }
            float targetAlpha = (key == null || usableNow(key)) ? 1.0f : 0.32f;
            if (button.getAlpha() != targetAlpha) {
                button.setAlpha(targetAlpha);
            }
        } catch (Throwable ignored) { }
    }

    private static boolean usableNow(String key) {
        if (!"kashi_undo".equals(key) && !"kashi_redo".equals(key)) return true;
        InputMethodService ims = currentIms();
        if (ims == null) return true;
        int state = XiaomiGboardBridge.undoState(ims, "kashi_redo".equals(key));
        if (state >= 0) return state == 1;
        EditorInfo ei = ims.getCurrentInputEditorInfo();
        return ims.getCurrentInputConnection() != null && ei != null && ei.inputType != 0;
    }

    static void fitFunctionList(ListView listView, Object settingsPopup) {
        try {
            Context ctx = listView.getContext();
            boolean isLeft = Boolean.TRUE.equals(XiaomiEngineConfig.getObjectField(settingsPopup, "mIsLeft"));
            Class<?> utilCls = XiaomiEngineConfig.findClass("com.miui.inputmethod.InputMethodUtil", sPhraseCl);
            List<?> values = (List<?>) XiaomiEngineConfig.getStaticField(utilCls, "sBottomValueList");
            List<?> titles = (List<?>) XiaomiEngineConfig.getStaticField(utilCls, "sFunctionTitleList");
            TypedArray blackIcons = (TypedArray) XiaomiEngineConfig.getStaticField(utilCls, "sFunctionIconBlackArray");
            TypedArray blueIcons = (TypedArray) XiaomiEngineConfig.getStaticField(utilCls, "sFunctionIconBlueArray");
            String currentKey = (String) XiaomiEngineConfig.getStaticField(utilCls,
                    isLeft ? "sLeftSelectedKey" : "sRightSelectedKey");
            if (values == null || titles == null || !(listView.getParent() instanceof ViewGroup parent)) return;

            // Remove any previously injected grid before rebuilding so repeated initPopupWindow never duplicates it.
            View existingGrid = parent.findViewWithTag(TAG_FUNCTION_GRID);
            if (existingGrid != null) {
                parent.removeView(existingGrid);
            }

            float d = ctx.getResources().getDisplayMetrics().density;
            boolean glassOn = XiaomiGlassHelper.isGlassModeOn();
            boolean dark = XiaomiBarEngine.isActiveDarkMode(ctx);
            int strokeW = Math.max(1, Math.round(d));

            if (glassOn) {
                clearSettingsPopupWrappers(settingsPopup, parent);
            }

            LinearLayout grid = new LinearLayout(ctx);
            grid.setOrientation(LinearLayout.VERTICAL);
            grid.setBackground(null);
            grid.setPadding(Math.round(8.0f * d), Math.round(6.0f * d), Math.round(8.0f * d), Math.round(10.0f * d));

            int count = Math.min(values.size(), titles.size());
            int m = Math.round(2.0f * d);
            LinearLayout row = null;
            for (int i = 0; i < count; i++) {
                if (i % 4 == 0) {
                    row = new LinearLayout(ctx);
                    row.setOrientation(LinearLayout.HORIZONTAL);
                    row.setBackground(null);
                    grid.addView(row, new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                }
                String value = String.valueOf(values.get(i));
                String title = String.valueOf(titles.get(i));
                boolean selected = value.equals(currentKey);

                LinearLayout tile = new LinearLayout(ctx);
                tile.setOrientation(LinearLayout.VERTICAL);
                tile.setGravity(android.view.Gravity.CENTER);
                tile.setMinimumHeight(Math.round(72.0f * d));
                tile.setPadding(Math.round(4.0f * d), Math.round(8.0f * d), Math.round(4.0f * d), Math.round(6.0f * d));

                GradientDrawable bg = new GradientDrawable();
                bg.setCornerRadius(16.0f * d);
                int rippleColor;
                if (glassOn) {
                    if (selected) {
                        bg.setColor(dark ? 0x420D84FF : 0x2B0D84FF);
                        bg.setStroke(strokeW, dark ? 0x803DA0FF : 0x580D84FF);
                    } else {
                        bg.setColor(dark ? 0x1EFFFFFF : 0x85FFFFFF);
                        bg.setStroke(strokeW, dark ? 0x2AFFFFFF : 0x1A000000);
                    }
                    rippleColor = dark ? 0x38FFFFFF : 0x1F000000;
                } else {
                    bg.setColor(selected ? resColor(listView, "input_method_bottom_function_check_item_background", 0x2E0D84FF) : 0);
                    rippleColor = resColor(listView, "input_method_list_view_background_pressed", 0x22888888);
                }
                GradientDrawable mask = new GradientDrawable();
                mask.setCornerRadius(16.0f * d);
                mask.setColor(Color.WHITE);
                tile.setBackground(new RippleDrawable(ColorStateList.valueOf(rippleColor), bg, mask));

                int labelColor = glassOn
                        ? (selected ? (dark ? 0xFF5CAEFF : DEFAULT_ACCENT_COLOR) : (dark ? 0xF0FFFFFF : 0xE614161A))
                        : listColor(listView, selected);

                ImageView iv = new ImageView(ctx);
                setListIcon(iv, selected ? blueIcons : blackIcons, i, selected, values, glassOn, labelColor);
                iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                tile.addView(iv, new LinearLayout.LayoutParams(Math.round(28.0f * d), Math.round(28.0f * d)));

                TextView tv = new TextView(ctx);
                tv.setText(title);
                tv.setTextSize(12.0f);
                tv.setGravity(android.view.Gravity.CENTER);
                tv.setMaxLines(2);
                tv.setEllipsize(TextUtils.TruncateAt.END);
                tv.setTextColor(labelColor);
                LinearLayout.LayoutParams tvLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                tvLp.topMargin = Math.round(6.0f * d);
                tile.addView(tv, tvLp);
                tile.setContentDescription(title);
                tile.setOnClickListener(v -> {
                    XiaomiEngineConfig.callStaticMethod(utilCls, "setBottomSelectValue", ctx, value, isLeft);
                    if (settingsPopup instanceof PopupWindow pw) pw.dismiss();
                });

                LinearLayout.LayoutParams tileLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f);
                tileLp.setMargins(m, m, m, m);
                row.addView(tile, tileLp);
            }
            if (row != null) {
                for (int c = row.getChildCount(); c < 4; c++) {
                    // Same side margins as a tile, or the tiles of the last row come out wider.
                    LinearLayout.LayoutParams gapLp = new LinearLayout.LayoutParams(0, 1, 1.0f);
                    gapLp.setMargins(m, 0, m, 0);
                    row.addView(new View(ctx), gapLp);
                }
            }
            int edge = Math.round(16.0f * d);
            int maxTabletW = Math.round(520.0f * d);
            int screenW = readRealWindowMetrics(ctx)[1];
            if (screenW <= 0) {
                screenW = ctx.getResources().getDisplayMetrics().widthPixels;
            }
            boolean capWidth = screenW > maxTabletW + (2 * edge);
            int targetWidth = capWidth ? maxTabletW : ViewGroup.LayoutParams.MATCH_PARENT;

            ViewGroup.LayoutParams parentLp = parent.getLayoutParams();
            if (parentLp != null) {
                parentLp.width = targetWidth;
                if (parentLp instanceof ViewGroup.MarginLayoutParams mlp) {
                    mlp.leftMargin = Math.max(mlp.leftMargin, edge);
                    mlp.rightMargin = Math.max(mlp.rightMargin, edge);
                }
                if (capWidth) {
                    if (parentLp instanceof LinearLayout.LayoutParams llp) {
                        llp.gravity = Gravity.CENTER_HORIZONTAL;
                    } else if (parentLp instanceof FrameLayout.LayoutParams flp) {
                        flp.gravity = Gravity.CENTER_HORIZONTAL | (flp.gravity & Gravity.VERTICAL_GRAVITY_MASK);
                    } else if (parentLp instanceof RelativeLayout.LayoutParams rlp) {
                        rlp.addRule(RelativeLayout.CENTER_HORIZONTAL);
                    }
                }
                parent.setLayoutParams(parentLp);
            }

            ScrollView scroll = new ScrollView(ctx);
            scroll.setTag(TAG_FUNCTION_GRID);
            scroll.setBackground(null);
            scroll.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
            scroll.setVerticalScrollBarEnabled(false);
            scroll.addView(grid, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            int childWidth = parentLp != null ? ViewGroup.LayoutParams.MATCH_PARENT : targetWidth;
            LinearLayout.LayoutParams scrollLp = new LinearLayout.LayoutParams(
                    childWidth, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (capWidth && parentLp == null) {
                scrollLp.gravity = Gravity.CENTER_HORIZONTAL;
            }
            parent.addView(scroll, parent.indexOfChild(listView) + 1, scrollLp);
            listView.setVisibility(View.GONE);
        } catch (Throwable t) {
            Log.e(XiaomiEngineConfig.TAG, "fitFunctionList failed", t);
            listView.setVisibility(View.VISIBLE);
        }
    }

    private static void clearSettingsPopupWrappers(Object settingsPopup, ViewGroup parent) {
        try {
            if (settingsPopup instanceof PopupWindow pw) {
                pw.setElevation(0.0f);
                View content = pw.getContentView();
                if (content != null && content != parent) {
                    content.setBackground(null);
                    content.setBackgroundTintList(null);
                    content.setElevation(0.0f);
                }
            }
            parent.setBackgroundTintList(null);
            parent.setElevation(0.0f);
            android.view.ViewParent up = parent.getParent();
            for (int depth = 0; up instanceof View v && depth < 5; depth++) {
                v.setBackground(null);
                v.setBackgroundTintList(null);
                v.setElevation(0.0f);
                up = v.getParent();
            }
            for (int i = 0; i < parent.getChildCount(); i++) {
                View child = parent.getChildAt(i);
                if (child == null) continue;
                child.setBackground(null);
                child.setBackgroundTintList(null);
            }
        } catch (Throwable ignored) { }
    }

    private static void setListIcon(
            ImageView iv,
            TypedArray array,
            int idx,
            boolean selected,
            List<?> values,
            boolean glassOn,
            int targetColor) {
        String key = (values != null && idx >= 0 && idx < values.size()) ? String.valueOf(values.get(idx)) : null;
        int customIdx = customIndex(key);
        if (customIdx >= 0) {
            iv.setImageTintList(null);
            iv.setImageDrawable(new XiaomiLineIcon(
                    CUSTOM_ICONS[customIdx], glassOn ? targetColor : listColor(iv, selected))
                    .size(stockIconSize(iv, array)));
            return;
        }
        if (array != null) {
            try {
                if (idx >= 0 && idx < array.length()) {
                    iv.setImageResource(array.getResourceId(idx, 0));
                    if (glassOn || !selected) {
                        iv.setImageTintList(ColorStateList.valueOf(targetColor));
                    } else {
                        iv.setImageTintList(null);
                    }
                    return;
                }
            } catch (Throwable ignored) { }
        }
        iv.setImageDrawable(null);
    }

    private static int stockIconSize(View view, TypedArray array) {
        if (array != null) {
            try {
                if (array.length() > 0) {
                    Drawable d = array.getDrawable(0);
                    if (d != null && d.getIntrinsicWidth() > 0) return d.getIntrinsicWidth();
                }
            } catch (Throwable ignored) { }
        }
        return Math.round(view.getResources().getDisplayMetrics().density * 24.0f);
    }

    static int resColor(View view, String name, int fallback) {
        Resources res = view.getResources();
        String[] pkgs = {"com.miui.phrase", view.getContext().getPackageName()};
        for (String pkg : pkgs) {
            try {
                int id = res.getIdentifier(name, "color", pkg);
                if (id != 0) return res.getColor(id, view.getContext().getTheme());
            } catch (Throwable ignored) { }
        }
        return fallback;
    }

    static int listColor(View view, boolean selected) {
        Resources res = view.getResources();
        String name = selected ? "input_method_bottom_function_check_state" : "input_method_text_color";
        String[] pkgs = {"com.miui.phrase", view.getContext().getPackageName()};
        for (String pkg : pkgs) {
            try {
                int id = res.getIdentifier(name, "color", pkg);
                if (id != 0) return res.getColor(id, view.getContext().getTheme());
            } catch (Throwable ignored) { }
        }
        if (selected) return DEFAULT_ACCENT_COLOR;
        boolean night = XiaomiBarEngine.isActiveDarkMode(view.getContext());
        return night ? 0xE6FFFFFF : Color.BLACK;
    }

    static void runCustom(String key) {
        InputMethodService ims = currentIms();
        if (ims == null || key == null) return;
        try {
            InputConnection ic = ims.getCurrentInputConnection();
            switch (key) {
                case "kashi_select_all" -> {
                    if (ic != null) ic.performContextMenuAction(android.R.id.selectAll);
                }
                case "kashi_cut" -> copyOrCut(ims, ic, true);
                case "kashi_copy" -> copyOrCut(ims, ic, false);
                case "kashi_paste" -> pasteLatest(ims, ic);
                case "kashi_copypaste" -> XiaomiCopyPasteHelper.tap(ims);
                case "kashi_start" -> {
                    if (ic != null) ic.setSelection(0, 0);
                }
                case "kashi_end" -> {
                    int len = XiaomiCopyPasteHelper.fieldLength(ic);
                    if (ic != null && len >= 0) ic.setSelection(len, len);
                }
                case "kashi_clear" -> clearField(ic);
                case "kashi_hide" -> {
                    XiaomiArcMenu.dismissImmediate();
                    ims.requestHideSelf(0);
                }
                case "kashi_emoji" -> XiaomiGboardBridge.sendImeKey(ims, XiaomiGboardBridge.KEYCODE_EMOJI_PICKER);
                case "kashi_translate" -> XiaomiGboardBridge.toggleExtension(ims, XiaomiGboardBridge.TRANSLATE_EXT);
                case "kashi_undo" -> {
                    if (!XiaomiGboardBridge.undo(ims, false)) {
                        sendShortcutKey(ic, KeyEvent.KEYCODE_Z, KeyEvent.META_CTRL_ON);
                    }
                }
                case "kashi_redo" -> {
                    if (!XiaomiGboardBridge.undo(ims, true)) {
                        sendShortcutKey(ic, KeyEvent.KEYCODE_Z, KeyEvent.META_CTRL_ON | KeyEvent.META_SHIFT_ON);
                    }
                }
                default -> { }
            }
        } catch (Throwable t) {
            Log.e(XiaomiEngineConfig.TAG, "runCustom " + key, t);
        }
    }

    static boolean thirdPartyVoice() {
        InputMethodService ims = currentIms();
        if (isXiaomiIme(ims)) return false;
        try {
            if (XiaomiGboardBridge.isGboard(ims) && Build.VERSION.SDK_INT >= 34
                    && XiaomiGboardBridge.sendImeKey(ims, XiaomiGboardBridge.KEYCODE_DICTATE)) {
                return true;
            }
            InputMethodManager imm = ims.getSystemService(InputMethodManager.class);
            if (imm != null) {
                for (InputMethodInfo info : imm.getEnabledInputMethodList()) {
                    for (InputMethodSubtype sub : imm.getEnabledInputMethodSubtypeList(info, true)) {
                        if ("voice".equals(sub.getMode())) {
                            try {
                                ims.switchInputMethod(info.getId(), sub);
                                return true;
                            } catch (Throwable ignored) { }
                        }
                    }
                }
            }
            Toast.makeText(ims, XiaomiStrings.t(ims, "No voice typing for this keyboard"), Toast.LENGTH_SHORT).show();
            return true;
        } catch (Throwable t) {
            Log.e(XiaomiEngineConfig.TAG, "thirdPartyVoice failed", t);
            return false;
        }
    }

    /**
     * Switches keyboard language cleanly for third-party keyboards.
     * For Gboard, dispatches native globe/language-cycle keycode (-10011) first, and verifies
     * whether the active spacebar language label changed; if unchanged or unsupported, falls back
     * to KEYCODE_LANGUAGE_SWITCH (204) -> switchToNextInputMethod.
     */
    static boolean thirdPartyLanguage() {
        InputMethodService ims = currentIms();
        if (isXiaomiIme(ims)) return false;
        try {
            if (XiaomiGboardBridge.isGboard(ims)) {
                Runnable prevCheck = sPendingLangCheck;
                if (prevCheck != null) {
                    sPendingLangCheck = null;
                    MAIN_HANDLER.removeCallbacks(prevCheck);
                }
                String beforeSpace = XiaomiGboardBridge.readSpacebarLanguageSignature(ims);
                if (XiaomiGboardBridge.switchLanguage(ims)) {
                    if (beforeSpace != null) {
                        Runnable checkTask = () -> {
                            sPendingLangCheck = null;
                            try {
                                if (!ims.isInputViewShown()) return;
                                String afterSpace = XiaomiGboardBridge.readSpacebarLanguageSignature(ims);
                                if (beforeSpace.equals(afterSpace)) {
                                    if (!XiaomiGboardBridge.sendImeKey(ims, XiaomiGboardBridge.KEYCODE_LANGUAGE_SWITCH)) {
                                        ims.switchToNextInputMethod(true);
                                    }
                                }
                            } catch (Throwable ignored) { }
                        };
                        sPendingLangCheck = checkTask;
                        MAIN_HANDLER.postDelayed(checkTask, 120L);
                    }
                    return true;
                }
            }
            if (!XiaomiGboardBridge.sendImeKey(ims, XiaomiGboardBridge.KEYCODE_LANGUAGE_SWITCH)
                    && !ims.switchToNextInputMethod(true)) {
                ims.switchToNextInputMethod(false);
            }
        } catch (Throwable t) {
            Log.e(XiaomiEngineConfig.TAG, "thirdPartyLanguage failed", t);
        }
        return true;
    }

    private static boolean isXiaomiIme(InputMethodService ims) {
        return ims == null || XIAOMI_IMES.contains(ims.getPackageName());
    }

    private static void pasteLatest(InputMethodService ims, InputConnection ic) {
        if (ic == null) return;
        try {
            ClipboardManager cm = ims.getSystemService(ClipboardManager.class);
            ClipData clip = cm != null ? cm.getPrimaryClip() : null;
            if (clip != null && clip.getItemCount() > 0) {
                CharSequence text = clip.getItemAt(0).coerceToText(ims);
                if (text != null && text.length() > 0) {
                    ic.commitText(text, 1);
                }
            }
        } catch (Throwable ignored) { }
    }

    private static void sendShortcutKey(InputConnection ic, int keyCode, int metaState) {
        if (ic == null) return;
        try {
            long now = SystemClock.uptimeMillis();
            ic.sendKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0, metaState));
            ic.sendKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0, metaState));
        } catch (Throwable ignored) { }
    }

    private static void clearField(InputConnection ic) {
        if (ic == null) return;
        try {
            ic.finishComposingText();
        } catch (Throwable ignored) { }
        int len = XiaomiCopyPasteHelper.fieldLength(ic);
        boolean cleared = false;
        if (len > 0) {
            boolean batchStarted = false;
            try {
                batchStarted = ic.beginBatchEdit();
                if (ic.setSelection(0, len)) {
                    cleared = ic.commitText("", 1);
                }
            } catch (Throwable ignored) {
            } finally {
                if (batchStarted) {
                    try { ic.endBatchEdit(); } catch (Throwable ignored) { }
                }
            }
        }
        if (!cleared) {
            // Chrome / WebView / custom Compose editor fallback.
            try {
                if (ic.performContextMenuAction(android.R.id.selectAll)) {
                    if (!ic.commitText("", 1)) {
                        sendShortcutKey(ic, KeyEvent.KEYCODE_DEL, 0);
                    }
                }
            } catch (Throwable ignored) { }
        }
    }

    private static void copyOrCut(InputMethodService ims, InputConnection ic, boolean cut) {
        if (ic == null) return;
        XiaomiCopyPasteHelper.copyOrCut(ims, ic, cut, curIc -> copyOrCutWholeField(ims, curIc, cut));
    }

    private static void copyOrCutWholeField(InputMethodService ims, InputConnection ic, boolean cut) {
        if (ims == null || ic == null) return;
        try {
            CharSequence full = XiaomiCopyPasteHelper.readFullTextFallback(ic);
            if (full == null || full.length() == 0) return;
            ClipboardManager cm = ims.getSystemService(ClipboardManager.class);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("text", full));
            }
            if (cut) clearField(ic);
            Toast.makeText(ims, XiaomiStrings.t(ims, cut ? "Cut all text" : "Copied all text"), Toast.LENGTH_SHORT).show();
        } catch (Throwable ignored) { }
    }

    private static long callIntStatic(Class<?> cls, String name, Object... args) {
        Object res = XiaomiEngineConfig.callStaticMethod(cls, name, args);
        return res instanceof Number n ? n.intValue() : 0;
    }
}
