package io.github.leekin2.xgboard.visual;

import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.DrawableWrapper;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.Gravity;
import android.view.SurfaceView;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewStub;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.Space;
import android.widget.TextView;
import io.github.leekin2.xgboard.xiaomi.XiaomiHyperMaterial;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Recognition and styling helpers for buttons and bars injected by Gboard patches, plus
 * unknown header buttons that do not carry a known Gboard tag.
 */
final class GlassAddons {
    static final String HEADER_UNKNOWN_BUTTON_TAG = ".header-unknown-button";
    static final String FOREIGN_BAR_CHIP_TAG = ".foreign-bar-chip";
    static final String FOREIGN_BAR_ICON_TAG = ".foreign-bar-icon";
    static final String FOREIGN_BAR_SURFACE_TAG = ".foreign-bar-surface";
    static final int MAX_WAITING_BUTTONS = 8;

    private static final Object NO_FIELD = new Object();
    private static final ConcurrentHashMap<Class<?>, Object> CIRCLE_BG_FIELDS =
            new ConcurrentHashMap<>();

    interface TargetSink {
        void add(View view, String tag, int kind);
    }

    private GlassAddons() { }

    /**
     * The toolbar above the keys or the minimized voice bar, where patches add their buttons. The
     * headers of Gboard's panels carry longer tags and bring own extra views; those stay as they are.
     */
    static boolean isHeaderHost(View view) {
        if (view == null) return false;
        return (".keyboard-header-area".equals(view.getTag())
                        && view.getClass().getName().endsWith("SoftKeyboardView"))
                || XiaomiHyperMaterial.isMinimizedBar(view);
    }

    /**
     * Matches standalone clickable leaf buttons added directly into a header host (including
     * while still {@link View#INVISIBLE} or before their first layout pass).
     */
    static boolean isAddonButton(View view) {
        if (view == null || view instanceof ViewGroup || !view.isClickable()) return false;
        if (!(view.getParent() instanceof ViewGroup parent) || !isHeaderHost(parent)) return false;
        if (view instanceof TextView tv && hasNonEmptyText(tv.getText())) return false;
        String cls = view.getClass().getName();
        boolean foreign = cls.indexOf('.') >= 0
                && !cls.startsWith("android.")
                && !cls.startsWith("androidx.")
                && !cls.startsWith("com.google.");
        if (!foreign && parent.getChildCount() > 0 && parent.getChildAt(0) == view) {
            return false;
        }
        int w = effectiveSide(view.getWidth(), view.getLayoutParams(), true);
        int h = effectiveSide(view.getHeight(), view.getLayoutParams(), false);
        int max = Math.round(60f * view.getResources().getDisplayMetrics().density);
        return w > 0 && h > 0 && w <= max && h <= max;
    }

    /**
     * Matches extra bars injected into {@code KeyboardHolder} or into a header host after child 0.
     * A small clickable ViewGroup without text directly in a header host is a button, not a bar.
     */
    static boolean isForeignBar(View view) {
        if (!(view instanceof ViewGroup)) return false;
        if (view.getClass().getName().startsWith("com.google.")) return false;
        if (!(view.getParent() instanceof ViewGroup parent)) return false;
        boolean inKeyboardHolder = parent.getClass().getName().endsWith(".KeyboardHolder");
        boolean inHeaderHost = !inKeyboardHolder && isHeaderHost(parent);
        if (!inKeyboardHolder && !inHeaderHost) return false;
        if (inHeaderHost) {
            if (parent.getChildCount() > 0 && parent.getChildAt(0) == view) {
                return false;
            }
            if (view.isClickable() && !hasVisibleNonEmptyText(view, 0)) {
                int max = Math.round(60f * view.getResources().getDisplayMetrics().density);
                int w = effectiveSide(view.getWidth(), view.getLayoutParams(), true);
                int h = effectiveSide(view.getHeight(), view.getLayoutParams(), false);
                if (w > 0 && h > 0 && w <= max && h <= max) {
                    return false;
                }
            }
        }
        return true;
    }

    /**
     * True when {@code view} or a visible descendant (depth <= 5) renders a symbol: an ImageView
     * with a non-glass drawable, a SurfaceView/TextureView, or a self-drawing non-framework leaf.
     */
    static boolean hasGraphic(View view) {
        return hasGraphic(view, 0);
    }

    private static boolean hasGraphic(View view, int depth) {
        if (view == null || depth > 5 || view.getVisibility() != View.VISIBLE) return false;
        if (view.getTag() instanceof String tag && isExcludedGraphicTag(tag)) {
            return false;
        }
        if (view instanceof ImageView iv) {
            Drawable d = iv.getDrawable();
            return d != null
                    && !(d instanceof GlassKeyDrawable)
                    && !(d instanceof GlassActionKeyDrawable);
        }
        if (view instanceof SurfaceView || view instanceof TextureView) {
            return true;
        }
        if (view instanceof ViewGroup vg) {
            for (int i = 0, c = vg.getChildCount(); i < c; i++) {
                if (hasGraphic(vg.getChildAt(i), depth + 1)) return true;
            }
            return false;
        }
        if (view instanceof TextView || view instanceof Space
                || view instanceof ViewStub || view instanceof ProgressBar) {
            return false;
        }
        if (view.getClass().getName().startsWith("android.")) {
            return false;
        }
        return !view.willNotDraw();
    }

    private static boolean isExcludedGraphicTag(String tag) {
        // The microphone of the idle small voice bar is an icon that also carries the ripple tag.
        return tag.contains(".background-icon")
                || (tag.contains("ripple") && !tag.startsWith(".icon"))
                || tag.contains(".divider")
                || tag.contains(".for-voice-animation")
                || tag.contains(".for-voice-ring")
                || tag.contains(".for-mic-protection");
    }

    /**
     * Walks a header host to find outermost icon buttons not matched by any known tag rule.
     * Eligible views that currently lack a graphic are recorded in {@code waitingButtons}.
     */
    static void collectUnknownHeaderButtons(
            View host,
            int circlePillKind,
            TargetSink sink,
            List<WeakReference<View>> waitingButtons) {
        if (!(host instanceof ViewGroup vg) || host.getVisibility() != View.VISIBLE) return;
        float density = host.getResources().getDisplayMetrics().density;
        int minW = Math.round(24f * density);
        int maxW = Math.round(72f * density);
        int minH = Math.round(20f * density);
        int maxH = Math.round(60f * density);
        for (int i = 0, c = vg.getChildCount(); i < c; i++) {
            scanUnknownHeaderButton(vg.getChildAt(i), minW, maxW, minH, maxH,
                    circlePillKind, sink, waitingButtons, 0);
        }
    }

    private static void scanUnknownHeaderButton(
            View view,
            int minW,
            int maxW,
            int minH,
            int maxH,
            int circlePillKind,
            TargetSink sink,
            List<WeakReference<View>> waitingButtons,
            int depth) {
        if (view == null || depth > 12 || view.getVisibility() != View.VISIBLE) return;
        if (isExcludedUnknownHeaderBranch(view)) return;

        boolean clickableOrSlot = view.isClickable() || GlassVisualRuntime.isHeaderSlot(view);
        int w = view.getWidth();
        int h = view.getHeight();
        if (clickableOrSlot
                && w >= minW && w <= maxW && h >= minH && h <= maxH
                && !hasVisibleNonEmptyText(view, 0)) {
            if (hasGraphic(view)) {
                sink.add(view, HEADER_UNKNOWN_BUTTON_TAG, circlePillKind);
            } else if (waitingButtons.size() < MAX_WAITING_BUTTONS) {
                waitingButtons.add(new WeakReference<>(view));
            }
            return;
        }
        if (view instanceof ViewGroup vg) {
            for (int i = 0, c = vg.getChildCount(); i < c; i++) {
                scanUnknownHeaderButton(vg.getChildAt(i), minW, maxW, minH, maxH,
                        circlePillKind, sink, waitingButtons, depth + 1);
            }
        }
    }

    private static boolean isExcludedUnknownHeaderBranch(View view) {
        if (XiaomiHyperMaterial.isBottomBarSubtree(view)
                || isForeignBar(view)
                || GlassVisualRuntime.isSuggestionChipHolder(view)) {
            return true;
        }
        if (view instanceof ScrollView || view instanceof HorizontalScrollView) {
            return true;
        }
        if (view.getTag() instanceof String tag
                && (tag.contains(".for-candidate-key") || tag.contains(".candidates-area"))) {
            return true;
        }
        String cls = view.getClass().getName();
        if (cls.endsWith(".AccessPointsBar")) {
            return true;
        }
        for (Class<?> c = view.getClass();
                c != null && c != ViewGroup.class && c != View.class && c != Object.class;
                c = c.getSuperclass()) {
            String name = c.getName();
            if (name.contains("Candidate")
                    || name.contains("RecyclerView")
                    || name.contains("ScrollView")
                    || name.contains("ViewPager")) {
                return true;
            }
        }
        return "key_pos_header_notice".equals(GlassVectorIcons.resolveResEntryName(view));
    }

    /**
     * Collects text pills, icon circles, and container surfaces inside a patch-injected bar.
     */
    static void collectForeignBar(
            View view,
            View barRoot,
            int depth,
            int chipKind,
            int circlePillKind,
            int surfaceKind,
            TargetSink sink) {
        if (view == null || depth > 8 || view.getVisibility() != View.VISIBLE) return;
        if (XiaomiHyperMaterial.isBottomBarSubtree(view)) return;

        int max60 = Math.round(60f * view.getResources().getDisplayMetrics().density);
        if (isForeignTextPill(view, barRoot, max60)) {
            sink.add(view, FOREIGN_BAR_CHIP_TAG, chipKind);
            return;
        }
        if (view != barRoot && (view.isClickable() || isSwitchedOffButton(view))
                && !hasVisibleNonEmptyText(view, 0)) {
            int w = view.getWidth();
            int h = view.getHeight();
            if (w > 0 && h > 0 && w <= max60 && h <= max60) {
                sink.add(view, FOREIGN_BAR_ICON_TAG, circlePillKind);
                return;
            }
        }
        if (hasVisibleBackground(view)) {
            sink.add(view, FOREIGN_BAR_SURFACE_TAG, surfaceKind);
        }
        if (view instanceof ViewGroup vg) {
            for (int i = 0, c = vg.getChildCount(); i < c; i++) {
                collectForeignBar(vg.getChildAt(i), barRoot, depth + 1,
                        chipKind, circlePillKind, surfaceKind, sink);
            }
        }
    }

    /** Undo with nothing to undo takes no taps, but it still stands in the row like the others. */
    private static boolean isSwitchedOffButton(View view) {
        return !view.isEnabled() && view instanceof ViewGroup && hasGraphic(view);
    }

    private static boolean isForeignTextPill(View view, View barRoot, int max60) {
        if (view instanceof EditText) return true;
        if (view instanceof TextView tv) {
            return view.isClickable() && hasNonEmptyText(tv.getText());
        }
        if (view != barRoot && view instanceof ViewGroup vg) {
            int h = view.getHeight();
            return h > 0 && h <= max60
                    && hasVisibleBackground(view)
                    && hasVisibleNonEmptyText(vg, 0)
                    && !hasClickableDescendant(vg, 0);
        }
        return false;
    }

    private static boolean hasClickableDescendant(ViewGroup group, int depth) {
        if (depth > 6) return false;
        for (int i = 0, c = group.getChildCount(); i < c; i++) {
            View child = group.getChildAt(i);
            if (child.getVisibility() != View.VISIBLE) continue;
            if (child.isClickable()) return true;
            if (child instanceof ViewGroup sub && hasClickableDescendant(sub, depth + 1)) {
                return true;
            }
        }
        return false;
    }

    static boolean hasVisibleBackground(View view) {
        Drawable bg = view.getBackground();
        if (bg == null) return false;
        if (bg instanceof ColorDrawable cd && Color.alpha(cd.getColor()) == 0) return false;
        return bg.getAlpha() > 0;
    }

    /**
     * Picks the fill color for a chip inside a foreign bar. When the chip's text color would be
     * unreadable on our glass (highlighted chip), keeps its own fill at 70% alpha instead.
     */
    static int resolveForeignChipFill(View view, GlassPalette palette) {
        Integer textColor = findVisibleTextColor(view, 0);
        if (textColor != null && Color.alpha(textColor) >= 0x40) {
            float lum = Color.luminance(textColor | 0xFF000000);
            boolean unreadable = palette.dark ? (lum < 0.35f) : (lum > 0.65f);
            if (unreadable) {
                Integer ownColor = extractOwnFillColor(view.getBackground());
                if (ownColor != null) {
                    int alpha70 = Math.round(255f * 0.70f);
                    return (alpha70 << 24) | (ownColor & 0x00FFFFFF);
                }
                return palette.modifierActivatedFill;
            }
        }
        return palette.chipFill;
    }

    private static Integer findVisibleTextColor(View view, int depth) {
        if (view == null || depth > 4 || view.getVisibility() != View.VISIBLE) return null;
        if (view instanceof TextView tv) {
            return hasNonEmptyText(tv.getText()) ? tv.getCurrentTextColor() : null;
        }
        if (view instanceof ViewGroup vg) {
            for (int i = 0, c = vg.getChildCount(); i < c; i++) {
                Integer found = findVisibleTextColor(vg.getChildAt(i), depth + 1);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static Integer extractOwnFillColor(Drawable bg) {
        if (bg instanceof GlassKeyDrawable gl) {
            bg = gl.getOriginal();
        }
        return extractDrawableFillColor(bg, 0);
    }

    private static Integer extractDrawableFillColor(Drawable d, int depth) {
        if (d == null || depth > 6) return null;
        if (d instanceof RippleDrawable rd) {
            int n = rd.getNumberOfLayers();
            for (int i = 0; i < n; i++) {
                Drawable layer = rd.getDrawable(i);
                if (layer == null || layer == rd) continue;
                Integer c = extractGradientOrColor(layer, depth + 1);
                if (c != null) return c;
            }
            return null;
        }
        return extractGradientOrColor(d, depth);
    }

    private static Integer extractGradientOrColor(Drawable d, int depth) {
        if (d == null || depth > 6) return null;
        if (d instanceof GradientDrawable gd) {
            ColorStateList csl = gd.getColor();
            if (csl != null) {
                int c = csl.getColorForState(gd.getState(), csl.getDefaultColor());
                if (Color.alpha(c) > 0) return c;
            }
            int[] colors = gd.getColors();
            if (colors != null) {
                for (int c : colors) {
                    if (Color.alpha(c) > 0) return c;
                }
            }
            return null;
        }
        if (d instanceof ColorDrawable cd) {
            int c = cd.getColor();
            return Color.alpha(c) > 0 ? c : null;
        }
        if (d instanceof DrawableWrapper dw) {
            Drawable inner = dw.getDrawable();
            return inner != d ? extractDrawableFillColor(inner, depth + 1) : null;
        }
        if (d instanceof StateListDrawable sld) {
            Drawable cur = sld.getCurrent();
            return cur != d ? extractDrawableFillColor(cur, depth + 1) : null;
        }
        return null;
    }

    /**
     * Some patch icon views draw their own solid circle from a private {@code int circleBg} field.
     * Clears it while glass is active and records the previous value for restoration.
     */
    static void clearCircleBg(View view, Map<View, Integer> saved) {
        if (view == null) return;
        clearCircleBgSingle(view, saved);
        if (view instanceof ViewGroup vg) {
            for (int i = 0, c = vg.getChildCount(); i < c; i++) {
                View ch = vg.getChildAt(i);
                if (ch.getVisibility() == View.VISIBLE && !(ch instanceof ViewGroup)) {
                    clearCircleBgSingle(ch, saved);
                }
            }
        }
    }

    private static void clearCircleBgSingle(View view, Map<View, Integer> saved) {
        Field f = resolveCircleBgField(view.getClass());
        if (f == null) return;
        try {
            int cur = f.getInt(view);
            if (cur != 0) {
                if (!saved.containsKey(view)) {
                    saved.put(view, cur);
                }
                f.setInt(view, 0);
                view.invalidate();
            }
        } catch (Throwable ignored) { }
    }

    static void restoreCircleBgs(Map<View, Integer> saved) {
        if (saved.isEmpty()) return;
        for (Map.Entry<View, Integer> e : saved.entrySet()) {
            try {
                View v = e.getKey();
                Integer orig = e.getValue();
                if (v == null || orig == null) continue;
                Field f = resolveCircleBgField(v.getClass());
                if (f != null) {
                    f.setInt(v, orig);
                    v.invalidate();
                }
            } catch (Throwable ignored) { }
        }
        saved.clear();
    }

    private static Field resolveCircleBgField(Class<?> cls) {
        Object cached = CIRCLE_BG_FIELDS.get(cls);
        if (cached != null) {
            return cached instanceof Field f ? f : null;
        }
        Field found = null;
        for (Class<?> cur = cls;
                cur != null && cur != View.class && cur != Object.class;
                cur = cur.getSuperclass()) {
            try {
                Field f = cur.getDeclaredField("circleBg");
                if (f.getType() == int.class) {
                    f.setAccessible(true);
                    found = f;
                    break;
                }
            } catch (NoSuchFieldException ignored) {
            } catch (Throwable ignored) {
                break;
            }
        }
        CIRCLE_BG_FIELDS.put(cls, found != null ? found : NO_FIELD);
        return found;
    }

    /** True while a foreign bar in a header host covers >= 80% of its width and >= 60% of its height. */
    static boolean isForeignBarCoveringHost(View bar) {
        if (bar == null || !bar.isAttachedToWindow() || !bar.isShown()) return false;
        if (!(bar.getParent() instanceof ViewGroup host) || !isHeaderHost(host)) return false;
        int hostW = host.getWidth();
        int hostH = host.getHeight();
        return hostW > 0 && hostH > 0
                && bar.getWidth() * 5 >= hostW * 4
                && bar.getHeight() * 5 >= hostH * 3;
    }

    /**
     * A patch bar that stands in for the header mixes buttons of different sizes on slightly
     * different lines. Gives them the size and the line of the header buttons they replace.
     */
    static void levelBarIcon(View icon) {
        if (!(icon.getParent() instanceof FrameLayout bar) || !isForeignBarCoveringHost(bar)
                || !(icon.getLayoutParams() instanceof FrameLayout.LayoutParams lp)
                || lp.gravity != (Gravity.TOP | Gravity.LEFT) || lp.width <= 0 || lp.height <= 0) {
            return;
        }
        float density = icon.getResources().getDisplayMetrics().density;
        int side = Math.min(Math.round(44f * density), bar.getHeight());
        int top = (bar.getHeight() - side) / 2;
        if (lp.width == side && lp.height == side && lp.topMargin == top) return;
        lp.leftMargin -= (side - lp.width) / 2;
        lp.topMargin = top;
        lp.width = side;
        lp.height = side;
        icon.setLayoutParams(lp);
        // The layout pass comes after this frame; place it now so the first frame is right too.
        icon.layout(lp.leftMargin, top, lp.leftMargin + side, top + side);
    }

    private static int effectiveSide(int actual, ViewGroup.LayoutParams lp, boolean width) {
        if (actual > 0) return actual;
        if (lp == null) return 0;
        int fixed = width ? lp.width : lp.height;
        return fixed > 0 ? fixed : 0;
    }

    private static boolean hasVisibleNonEmptyText(View view, int depth) {
        if (view == null || depth > 4 || view.getVisibility() != View.VISIBLE) return false;
        if (view instanceof TextView tv) {
            return tv.getAlpha() > 0.05f && hasNonEmptyText(tv.getText());
        }
        if (view instanceof ViewGroup vg) {
            for (int i = 0, c = vg.getChildCount(); i < c; i++) {
                if (hasVisibleNonEmptyText(vg.getChildAt(i), depth + 1)) return true;
            }
        }
        return false;
    }

    private static boolean hasNonEmptyText(CharSequence cs) {
        if (cs == null) return false;
        for (int i = 0, n = cs.length(); i < n; i++) {
            if (!Character.isWhitespace(cs.charAt(i))) return true;
        }
        return false;
    }
}
