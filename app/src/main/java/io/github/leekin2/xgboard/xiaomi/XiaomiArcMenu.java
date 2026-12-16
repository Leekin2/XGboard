package io.github.leekin2.xgboard.xiaomi;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.TimeInterpolator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.Resources;
import android.content.res.TypedArray;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewParent;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.LinearInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.PopupWindow;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Radial long-press arc menu shown above the left or right bottom bar slot.
 * Tracks drag-to-select and triggers the chosen bar function or bar settings on release.
 */
final class XiaomiArcMenu {
    private static final int ACCENT = 0xFF0D84FF;
    private static final int FIRST_ARC_COUNT = 4;
    private static final String ACTION_SETTINGS = "xgboard_arc_settings";

    private static final String[] ORDER = {
            "kashi_undo", "kashi_start", "kashi_end", "kashi_redo",
            "kashi_copy", "kashi_paste", "kashi_copypaste", "kashi_select_all",
            "kashi_cut", "clipboard_phrase", "switch_input_method", "kashi_emoji",
            "voice_input", "kashi_translate", "kashi_hide", "kashi_clear",
            "switch_keyboard_language", "switch_keyboard_type"
    };

    private static Session sSession;

    private XiaomiArcMenu() { }

    static boolean onLongClick(View anchor, ClassLoader phraseCl) {
        if (anchor == null || !anchor.isAttachedToWindow()) return false;
        Session session = null;
        try {
            dismissImmediate();
            List<Item> items = collectItems(anchor, phraseCl);
            if (items.isEmpty()) return false;
            Class<?> mgrCls = XiaomiEngineConfig.findClass("com.miui.inputmethod.InputMethodBottomManager", phraseCl);
            boolean isLeft = anchor == XiaomiEngineConfig.getStaticField(mgrCls, "sLeftLayout");
            session = new Session(anchor, isLeft, items, phraseCl);
            if (!session.show()) {
                return false;
            }
            sSession = session;
            ViewParent parent = anchor.getParent();
            if (parent != null) {
                parent.requestDisallowInterceptTouchEvent(true);
            }
            anchor.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            Log.i(XiaomiEngineConfig.TAG, "arc menu shown: items=" + items.size() + ", left=" + isLeft);
            return true;
        } catch (Throwable t) {
            Log.e(XiaomiEngineConfig.TAG, "arc show failed", t);
            if (session != null) {
                session.end(false, true);
            }
            sSession = null;
            return false;
        }
    }

    static boolean onTouch(View anchor, MotionEvent event) {
        Session session = sSession;
        if (session == null || session.anchor != anchor) {
            return false;
        }
        try {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_MOVE:
                    session.panel.track(event.getRawX(), event.getRawY());
                    break;
                case MotionEvent.ACTION_UP:
                    session.panel.track(event.getRawX(), event.getRawY());
                    dismiss(true);
                    break;
                case MotionEvent.ACTION_CANCEL:
                    dismissImmediate();
                    break;
                default:
                    break;
            }
        } catch (Throwable t) {
            Log.e(XiaomiEngineConfig.TAG, "arc touch failed", t);
            dismissImmediate();
        }
        return true;
    }

    static void dismissIfShowing() {
        dismiss(false);
    }

    /** Dismisses synchronously with no animation (required on IME window hide / hide-keyboard). */
    static void dismissImmediate() {
        Session session = sSession;
        sSession = null;
        if (session != null) {
            session.end(false, true);
        }
    }

    static void dismiss(boolean executeSelected) {
        Session session = sSession;
        sSession = null;
        if (session != null) {
            session.end(executeSelected, false);
        }
    }

    private static List<Item> collectItems(View anchor, ClassLoader phraseCl) {
        List<Item> items = new ArrayList<>();
        Class<?> utilCls = XiaomiEngineConfig.findClass("com.miui.inputmethod.InputMethodUtil", phraseCl);
        Object valuesObj = XiaomiEngineConfig.getStaticField(utilCls, "sBottomValueList");
        Object titlesObj = XiaomiEngineConfig.getStaticField(utilCls, "sFunctionTitleList");
        Object iconsObj = XiaomiEngineConfig.getStaticField(utilCls, "sFunctionIconBlackArray");
        if (!(valuesObj instanceof List<?> values) || !(titlesObj instanceof List<?> titles)) {
            return items;
        }
        TypedArray iconArray = iconsObj instanceof TypedArray ? (TypedArray) iconsObj : null;
        int iconCount = 0;
        if (iconArray != null) {
            try {
                iconCount = iconArray.length();
            } catch (Throwable ignored) {
                iconArray = null;
            }
        }
        int n = Math.min(values.size(), titles.size());
        for (int i = 0; i < n; i++) {
            String value = String.valueOf(values.get(i));
            String title = String.valueOf(titles.get(i));
            Drawable icon = null;
            int customIdx = XiaomiSlotActions.customIndex(value);
            if (customIdx >= 0) {
                if (XiaomiSlotActions.isAvailable(value)) {
                    icon = new XiaomiLineIcon(XiaomiSlotActions.CUSTOM_ICONS[customIdx], Color.BLACK);
                }
            } else if (iconArray != null && i < iconCount) {
                try {
                    Drawable d = iconArray.getDrawable(i);
                    icon = d != null ? d.mutate() : null;
                } catch (Throwable ignored) { }
            }
            if (icon != null) {
                items.add(new Item(value, title, icon));
            }
        }
        items.sort(Comparator.comparingInt(item -> rank(item.value)));
        return items;
    }

    private static int rank(String value) {
        for (int i = 0; i < ORDER.length; i++) {
            if (ORDER[i].equals(value)) return i;
        }
        return ORDER.length;
    }

    private static Drawable loadSettingsIcon(View anchor) {
        Resources res = anchor.getResources();
        String[] pkgs = {"com.miui.phrase", anchor.getContext().getPackageName()};
        for (String pkg : pkgs) {
            try {
                int id = res.getIdentifier("input_method_bottom_icon_settings", "drawable", pkg);
                if (id != 0) {
                    Drawable d = res.getDrawable(id, anchor.getContext().getTheme());
                    if (d != null) return d.mutate();
                }
            } catch (Throwable ignored) { }
        }
        return new XiaomiLineIcon(XiaomiLineIcon.GLOBE, Color.BLACK);
    }

    private static void execute(String value, boolean isLeft, View anchor, ClassLoader phraseCl) {
        try {
            if (XiaomiSlotActions.customIndex(value) >= 0) {
                XiaomiSlotActions.runCustom(value);
                return;
            }
            Class<?> mgrCls = XiaomiEngineConfig.findClass("com.miui.inputmethod.InputMethodBottomManager", phraseCl);
            switch (value) {
                case ACTION_SETTINGS ->
                        XiaomiEngineConfig.callStaticMethod(mgrCls, "clickBottomIconSetting", isLeft, anchor);
                case "switch_keyboard_type" ->
                        XiaomiEngineConfig.callStaticMethod(mgrCls, "switchKeyboardType");
                case "switch_keyboard_language" ->
                        XiaomiEngineConfig.callStaticMethod(mgrCls, "switchKeyboardLanguage");
                case "voice_input" ->
                        XiaomiEngineConfig.callStaticMethod(mgrCls, "voiceInput");
                case "clipboard_phrase" ->
                        XiaomiEngineConfig.callStaticMethod(mgrCls, "showClipBoard", isLeft, anchor);
                case "switch_input_method" ->
                        XiaomiEngineConfig.callStaticMethod(mgrCls, "clickSwitchIme", isLeft, anchor);
                default ->
                        Log.w(XiaomiEngineConfig.TAG, "unknown arc function: " + value);
            }
        } catch (Throwable t) {
            Log.e(XiaomiEngineConfig.TAG, "arc execute " + value, t);
        }
    }

    private static final class Item {
        final String value;
        final String title;
        final Drawable icon;

        Item(String value, String title, Drawable icon) {
            this.value = value;
            this.title = title;
            this.icon = icon;
        }
    }

    private static final class Session {
        final View anchor;
        final boolean isLeft;
        final ClassLoader phraseCl;
        final Panel panel;
        final PopupWindow popup;

        Session(View anchor, boolean isLeft, List<Item> items, ClassLoader phraseCl) {
            this.anchor = anchor;
            this.isLeft = isLeft;
            this.phraseCl = phraseCl;
            this.panel = new Panel(anchor, items);
            this.popup = new PopupWindow(panel, 1, 1, false);
            popup.setTouchable(false);
            popup.setFocusable(false);
            popup.setClippingEnabled(false);
            popup.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            popup.setInputMethodMode(PopupWindow.INPUT_METHOD_NOT_NEEDED);
            popup.setAnimationStyle(0);
            popup.setIsLaidOutInScreen(true);
        }

        boolean show() {
            if (!anchor.isAttachedToWindow()) return false;
            int screenW;
            int screenH;
            try {
                WindowManager wm = anchor.getContext().getSystemService(WindowManager.class);
                if (wm != null) {
                    Rect bounds = wm.getCurrentWindowMetrics().getBounds();
                    screenW = bounds.width();
                    screenH = bounds.height();
                } else {
                    DisplayMetrics dm = anchor.getResources().getDisplayMetrics();
                    screenW = dm.widthPixels;
                    screenH = dm.heightPixels;
                }
            } catch (Throwable ignored) {
                DisplayMetrics dm = anchor.getResources().getDisplayMetrics();
                screenW = dm.widthPixels;
                screenH = dm.heightPixels;
            }
            if (screenW <= 0 || screenH <= 0) return false;
            popup.setWidth(screenW);
            popup.setHeight(screenH);
            int[] loc = new int[2];
            anchor.getLocationOnScreen(loc);
            panel.place(screenW, loc[0] + (anchor.getWidth() / 2.0f), loc[1] + (anchor.getHeight() / 2.0f));
            if (panel.layers == 0 || panel.placedCount == 0) {
                return false;
            }
            popup.showAtLocation(anchor, Gravity.TOP | Gravity.START, 0, 0);
            panel.animateAppear(1.0f, 380L, new OvershootInterpolator(0.9f), null);
            return true;
        }

        void end(boolean executeSelected, boolean immediate) {
            Item chosen = executeSelected ? panel.selectedItem() : null;
            boolean hubChosen = executeSelected && panel.selected == Panel.HUB;
            boolean hideImeAction = chosen != null && "kashi_hide".equals(chosen.value);
            if (chosen != null || hubChosen) {
                panel.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            }
            if (immediate || hideImeAction || !anchor.isAttachedToWindow()) {
                panel.cancelAnim();
                try {
                    if (popup.isShowing()) popup.dismiss();
                } catch (Throwable ignored) { }
            } else {
                panel.animateAppear(0.0f, 260L, new DecelerateInterpolator(1.2f), () -> {
                    try {
                        if (popup.isShowing()) popup.dismiss();
                    } catch (Throwable ignored) { }
                });
            }
            if (hubChosen) {
                execute(ACTION_SETTINGS, isLeft, anchor, phraseCl);
            } else if (chosen != null) {
                execute(chosen.value, isLeft, anchor, phraseCl);
            }
        }
    }

    private static final class Panel extends View {
        static final int HUB = -2;

        final List<Item> items;
        final int fg;
        final float iconSize;
        final float bandWidth;
        final float hubRadius;
        final float gap;
        final float sep;
        final Drawable settingsIcon;

        final Paint bandPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Paint hubPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Paint hiPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Paint pillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        final TextPaint labelPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);

        final int[] origin = new int[2];
        final float[] selAnim;
        float[] angle = new float[0];
        int[] layerOf = new int[0];
        float[] layerR = new float[0];
        float[] layerA0 = new float[0];
        float[] layerA1 = new float[0];
        int layers;
        int placedCount;
        float radius;
        float cx;
        float cy;
        float appear;
        float hubAnim;
        long lastFrame;
        int selected = -1;
        ValueAnimator appearAnim;
        TimeInterpolator ease = new LinearInterpolator();

        Panel(View anchor, List<Item> items) {
            super(anchor.getContext());
            this.items = items;
            Context ctx = anchor.getContext();
            boolean lightText = XiaomiBarEngine.isActiveDarkMode(ctx);
            this.fg = lightText ? 0xE6FFFFFF : 0xFF1A1A1A;
            this.iconSize = dp(ctx, 28.0f);
            this.bandWidth = dp(ctx, 46.0f);
            this.hubRadius = dp(ctx, 25.0f);
            this.gap = dp(ctx, 44.0f);
            this.sep = dp(ctx, 12.0f);

            boolean glassOn = XiaomiGlassHelper.isGlassModeOn();
            int surface = glassOn
                    ? (lightText ? 0xD8202329 : 0xDCF3F5F8)
                    : (lightText ? 0xF22B2B2E : 0xFAFFFFFF);
            bandPaint.setStyle(Paint.Style.STROKE);
            bandPaint.setStrokeCap(Paint.Cap.ROUND);
            bandPaint.setStrokeWidth(bandWidth);
            bandPaint.setColor(surface);
            bandPaint.setShadowLayer(dp(ctx, 4.0f), 0.0f, dp(ctx, 1.0f), lightText ? 0x40000000 : 0x1F000000);

            hubPaint.setColor(surface);
            hubPaint.setShadowLayer(dp(ctx, 10.0f), 0.0f, dp(ctx, 2.0f), lightText ? 0x66000000 : 0x24000000);

            hiPaint.setColor(ACCENT);

            pillPaint.setColor(glassOn
                    ? (lightText ? 0xE0202329 : 0xE6F3F5F8)
                    : (lightText ? 0xF23A3A3D : 0xFAFFFFFF));
            pillPaint.setShadowLayer(dp(ctx, 8.0f), 0.0f, dp(ctx, 2.0f), lightText ? 0x55000000 : 0x22000000);

            labelPaint.setColor(0xFF000000 | fg);
            labelPaint.setTextSize(dp(ctx, 13.0f));
            labelPaint.setTextAlign(Paint.Align.CENTER);

            this.selAnim = new float[items.size()];
            this.settingsIcon = loadSettingsIcon(anchor);
            for (Item item : items) {
                tint(item.icon, fg);
            }
            tint(settingsIcon, fg);
        }

        static int dp(Context ctx, float dp) {
            return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, dp,
                    ctx.getResources().getDisplayMetrics()));
        }

        static void tint(Drawable drawable, int color) {
            if (drawable instanceof XiaomiLineIcon line) {
                line.setColor(color);
            } else if (drawable != null) {
                drawable.setTint(color);
            }
        }

        void place(int screenW, float centerX, float centerY) {
            Context ctx = getContext();
            this.cx = centerX;
            this.cy = centerY;
            float baseR = dp(ctx, 70.0f);
            float step = bandWidth + sep;
            float margin = dp(ctx, 14.0f) + (iconSize / 2.0f);
            float topSafe = margin + dp(ctx, 24.0f);
            int n = items.size();
            this.layerOf = new int[n];
            this.angle = new float[n];

            List<float[]> spanList = new ArrayList<>();
            List<Float> rList = new ArrayList<>();
            int idx = 0;
            for (int ring = 0; idx < n && ring < 8; ring++) {
                float r = baseR + (ring * step);
                float start = -180.0f;
                while (start <= 0.0f && !onScreen(start, r, screenW, margin, topSafe)) {
                    start += 1.0f;
                }
                if (start > 0.0f) continue;

                float end = 0.0f;
                while (end >= -180.0f && !onScreen(end, r, screenW, margin, topSafe)) {
                    end -= 1.0f;
                }
                if (end < -180.0f) continue;

                float span = end - start;
                if (span >= 10.0f) {
                    int cap = rList.isEmpty()
                            ? FIRST_ARC_COUNT
                            : Math.max(1, ((int) (Math.toRadians(span) * r / gap)) + 1);
                    int count = Math.min(cap, n - idx);
                    float usedSpan = cap > 1 ? (span * (count - 1)) / (cap - 1) : 0.0f;
                    float mid = (start + end) / 2.0f;
                    float a0 = mid - (usedSpan / 2.0f);
                    boolean leftSide = centerX < screenW / 2.0f;
                    for (int k = 0; k < count; k++) {
                        int orderIdx = leftSide ? k : (count - 1) - k;
                        angle[idx] = count > 1 ? a0 + ((orderIdx * usedSpan) / (count - 1)) : mid;
                        layerOf[idx] = rList.size();
                        idx++;
                    }
                    float padDeg = (float) Math.toDegrees((gap * 0.5f) / r);
                    spanList.add(new float[]{a0 - padDeg, a0 + usedSpan + padDeg});
                    rList.add(r);
                }
            }
            placedCount = idx;
            layers = rList.size();
            layerR = new float[layers];
            layerA0 = new float[layers];
            layerA1 = new float[layers];
            for (int i = 0; i < layers; i++) {
                layerR[i] = rList.get(i);
                layerA0[i] = spanList.get(i)[0];
                layerA1[i] = spanList.get(i)[1];
            }
            radius = layers > 0 ? layerR[layers - 1] : baseR;
        }

        private boolean onScreen(float deg, float r, int screenW, float margin, float topSafe) {
            double rad = Math.toRadians(deg);
            float x = cx + (float) Math.cos(rad) * r;
            float y = cy + (float) Math.sin(rad) * r;
            return x >= margin && x <= screenW - margin && y >= topSafe;
        }

        @Override
        protected void onLayout(boolean changed, int l, int t, int r, int b) {
            super.onLayout(changed, l, t, r, b);
            getLocationOnScreen(origin);
        }

        void track(float rawX, float rawY) {
            double dx = rawX - cx;
            double dy = rawY - cy;
            float dist = (float) Math.hypot(dx, dy);

            int nextSelected = -1;
            if (dist <= hubRadius + dp(getContext(), 8.0f)) {
                nextSelected = HUB;
            } else if (layers > 0 && placedCount > 0) {
                int bestLayer = -1;
                float bestLayerDiff = Float.MAX_VALUE;
                for (int i = 0; i < layers; i++) {
                    float diff = Math.abs(dist - layerR[i]);
                    if (diff < bestLayerDiff) {
                        bestLayerDiff = diff;
                        bestLayer = i;
                    }
                }
                if (bestLayer >= 0 && bestLayerDiff <= (bandWidth / 2.0f) + dp(getContext(), 14.0f)) {
                    float touchDeg = (float) Math.toDegrees(Math.atan2(dy, dx));
                    int bestItem = -1;
                    float bestAngleDiff = Float.MAX_VALUE;
                    for (int i = 0; i < placedCount; i++) {
                        if (layerOf[i] != bestLayer) continue;
                        float delta = Math.abs(((((touchDeg - angle[i]) % 360.0f) + 540.0f) % 360.0f) - 180.0f);
                        if (delta < bestAngleDiff) {
                            bestAngleDiff = delta;
                            bestItem = i;
                        }
                    }
                    if (bestItem >= 0 && bestAngleDiff <= Math.toDegrees(gap / layerR[bestLayer])) {
                        nextSelected = bestItem;
                    }
                }
            }

            if (nextSelected != selected) {
                selected = nextSelected;
                if (selected != -1) {
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                }
                invalidate();
            }
        }

        Item selectedItem() {
            return (selected >= 0 && selected < placedCount && selected < items.size()) ? items.get(selected) : null;
        }

        void cancelAnim() {
            if (appearAnim != null) {
                appearAnim.removeAllListeners();
                appearAnim.cancel();
                appearAnim = null;
            }
        }

        void animateAppear(float target, long durationMs, TimeInterpolator interp, Runnable onEnd) {
            cancelAnim();
            appearAnim = ValueAnimator.ofFloat(appear, target);
            appearAnim.setDuration(durationMs);
            appearAnim.setInterpolator(new LinearInterpolator());
            ease = interp;
            appearAnim.addUpdateListener(anim -> {
                appear = (Float) anim.getAnimatedValue();
                invalidate();
            });
            if (onEnd != null) {
                appearAnim.addListener(new AnimatorListenerAdapter() {
                    @Override
                    public void onAnimationEnd(Animator animation) {
                        onEnd.run();
                    }
                });
            }
            appearAnim.start();
        }

        private boolean stepSelection() {
            long now = SystemClock.uptimeMillis();
            long prev = lastFrame;
            float factor = prev == 0L ? 1.0f : 1.0f - (float) Math.exp(-Math.min(48L, Math.max(1L, now - prev)) / 55.0f);
            lastFrame = now;
            boolean dirty = false;
            int count = Math.min(placedCount, selAnim.length);
            for (int i = 0; i < count; i++) {
                float target = i == selected ? 1.0f : 0.0f;
                float next = selAnim[i] + ((target - selAnim[i]) * factor);
                if (Math.abs(target - next) < 0.01f) {
                    selAnim[i] = target;
                } else {
                    selAnim[i] = next;
                    dirty = true;
                }
            }
            float hubTarget = selected == HUB ? 1.0f : 0.0f;
            float hubNext = hubAnim + ((hubTarget - hubAnim) * factor);
            if (Math.abs(hubTarget - hubNext) < 0.01f) {
                hubAnim = hubTarget;
            } else {
                hubAnim = hubNext;
                dirty = true;
            }
            return dirty;
        }

        private float layerAppear(int layer) {
            float delay = layers > 1 ? (float) layer / (layers - 1) : 0.0f;
            float t = Math.max(0.0f, Math.min(1.0f, (appear - (delay * 0.35f)) / 0.65f));
            return Math.max(0.0f, ease.getInterpolation(t));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (layers <= 0 || placedCount <= 0) return;
            boolean dirty = stepSelection();
            float global = Math.max(0.0f, Math.min(1.0f, ease.getInterpolation(Math.max(0.0f, Math.min(1.0f, appear)))));
            float ox = cx - origin[0];
            float oy = cy - origin[1];

            int baseAlpha = bandPaint.getAlpha();
            for (int i = layers - 1; i >= 0; i--) {
                float la = layerAppear(i);
                if (la <= 0.0f) continue;
                float r = layerR[i] * la;
                float mid = (layerA0[i] + layerA1[i]) / 2.0f;
                float sweep = Math.min(1.0f, la) * (layerA1[i] - layerA0[i]);
                bandPaint.setAlpha(Math.round(baseAlpha * Math.min(1.0f, la)));
                bandPaint.setStrokeWidth(bandWidth * Math.min(1.0f, la));
                canvas.drawArc(ox - r, oy - r, ox + r, oy + r, mid - (sweep / 2.0f), sweep, false, bandPaint);
            }
            bandPaint.setAlpha(baseAlpha);

            for (int i = 0; i < placedCount; i++) {
                int layer = layerOf[i];
                if (layer < 0 || layer >= layers) continue;
                float la = layerAppear(layer);
                if (la <= 0.0f) continue;
                float s = selAnim[i];
                double rad = Math.toRadians(angle[i]);
                float dist = (layerR[layer] * la) + (dp(getContext(), 3.0f) * s);
                float ix = ox + (float) Math.cos(rad) * dist;
                float iy = oy + (float) Math.sin(rad) * dist;
                float half = (iconSize * (1.0f + (0.3f * s)) * (0.3f + (0.7f * Math.min(1.0f, la)))) / 2.0f;
                if (s > 0.01f) {
                    hiPaint.setAlpha(Math.round(s * 46.0f));
                    canvas.drawCircle(ix, iy, half + (dp(getContext(), 7.0f) * s), hiPaint);
                }
                Drawable d = items.get(i).icon;
                tint(d, s > 0.5f ? ACCENT : fg);
                d.setAlpha(Math.round(Math.min(1.0f, la) * 255.0f));
                d.setBounds(Math.round(ix - half), Math.round(iy - half), Math.round(ix + half), Math.round(iy + half));
                d.draw(canvas);
            }

            int hubBaseAlpha = hubPaint.getAlpha();
            hubPaint.setAlpha(Math.round(hubBaseAlpha * global));
            float hr = hubRadius * global * (1.0f + (0.12f * hubAnim));
            canvas.drawCircle(ox, oy, hr, hubPaint);
            hubPaint.setAlpha(hubBaseAlpha);
            if (hubAnim > 0.01f) {
                hiPaint.setAlpha(Math.round(hubAnim * 46.0f));
                canvas.drawCircle(ox, oy, hr, hiPaint);
            }

            float sh = (iconSize * 0.5f * global) * (1.0f + (0.15f * hubAnim));
            tint(settingsIcon, hubAnim > 0.5f ? ACCENT : fg);
            settingsIcon.setAlpha(Math.round(global * 255.0f));
            settingsIcon.setBounds(Math.round(ox - sh), Math.round(oy - sh), Math.round(ox + sh), Math.round(oy + sh));
            settingsIcon.draw(canvas);

            String labelText = selected == HUB
                    ? XiaomiStrings.t(getContext(), "Settings")
                    : (selectedItem() != null ? selectedItem().title : null);
            if (labelText != null && global > 0.6f) {
                CharSequence ellipsized = TextUtils.ellipsize(labelText, labelPaint, dp(getContext(), 200.0f), TextUtils.TruncateAt.END);
                float halfW = (labelPaint.measureText(ellipsized, 0, ellipsized.length()) / 2.0f) + dp(getContext(), 12.0f);
                float halfH = dp(getContext(), 15.0f);
                float py = Math.max(dp(getContext(), 30.0f) + halfH,
                        (((oy - radius) - (bandWidth / 2.0f)) - halfH) - dp(getContext(), 8.0f));
                float px = Math.max(dp(getContext(), 8.0f) + halfW,
                        Math.min((getWidth() - halfW) - dp(getContext(), 8.0f), ox));
                canvas.drawRoundRect(px - halfW, py - halfH, px + halfW, py + halfH, halfH, halfH, pillPaint);
                canvas.drawText(ellipsized, 0, ellipsized.length(), px, py + (labelPaint.getTextSize() / 3.0f), labelPaint);
            }

            if (dirty) {
                postInvalidateOnAnimation();
            }
        }
    }
}
