package io.github.leekin2.xgboard;

import android.content.res.Resources;
import android.view.View;
import android.view.ViewGroup;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Slims HyperOS's bottom bar under the keyboard (keyboard switcher + clipboard) from its stock
 * 55dp (com.miui.phrase input_bottom_height) to 36dp, keeping both buttons. It only edits the
 * bar's own views after the stock code added them, found by resource name; anything unexpected
 * leaves the bar as it is.
 */
final class CompactBar implements View.OnLayoutChangeListener {
    private static final int TARGET_DP = 36;
    /** How far the cursor slider is drawn above the bar's top edge. */
    private static final int LIFT_DP = 12;
    private static final String PHRASE = "com.miui.phrase";
    private static final String[] BUTTONS = {"input_bottom_button_left", "input_bottom_button_right"};
    private static final String[] SCALED = {"red_point_left", "red_point_right", "mec_logo",
            "input_bottom_seek_bar", "guide_rec_img", "guide_cir_img"};
    private static final int TAG_KEY = 0x7e0a11b5;
    private static final Map<ViewGroup, CompactBar> ATTACHED = new WeakHashMap<>();
    private static volatile java.lang.ref.WeakReference<View> liveBar = new java.lang.ref.WeakReference<>(null);
    private static final Map<View, Boolean> CLIPPED = new WeakHashMap<>();

    /** Hooks the HyperOS plugin loader to reach the bar manager inside the keyboard process. */
    static final class Hooks {
        private final XGboardModule module;

        Hooks(XGboardModule module) { this.module = module; }

        void install(ClassLoader loader) throws Exception {
            // The framework side runs for every IME and passes miuiBottomArea as argument 4.
            Class<?> injector = Class.forName("android.inputmethodservice.InputMethodServiceInjector", false, loader);
            for (Method m : injector.getDeclaredMethods()) {
                if (!m.getName().equals("addMiuiBottomView")) continue;
                Class<?>[] types = m.getParameterTypes();
                int index = -1;
                for (int i = 0; i < types.length; i++) {
                    if (ViewGroup.class.isAssignableFrom(types[i])) index = i; // last ViewGroup = miuiBottomArea
                }
                if (index < 0) continue;
                final int areaIndex = index;
                module.hook(m, chain -> {
                    Object result = chain.proceed();
                    try {
                        if (chain.getArg(areaIndex) instanceof ViewGroup area) attach(area);
                    } catch (Throwable failure) {
                        module.error("bottom bar skipped", failure);
                    }
                    return result;
                });
            }
            hookPopups();
            module.info("bottom bar hooks ready");
        }

        /**
         * HyperOS's clipboard / keyboard-switch panels are PopupWindows that reach down to the screen
         * bottom and used to hide under the opaque bar. With the glass bar they would show through,
         * so every popup that overlaps the bar is clipped at the bar's top edge.
         */
        private void hookPopups() {
            for (Method m : android.widget.PopupWindow.class.getDeclaredMethods()) {
                String n = m.getName();
                // Showing is enough: the root's layout listener (watch) follows later moves and resizes.
                if (!n.equals("showAtLocation") && !n.equals("showAsDropDown")) continue;
                module.hook(m, chain -> {
                    Object result = chain.proceed();
                    try {
                        if (chain.getThisObject() instanceof android.widget.PopupWindow popup) watch(popup);
                    } catch (Throwable ignored) { }
                    return result;
                });
            }
        }
    }

    static void watch(android.widget.PopupWindow popup) {
        View content = popup.getContentView();
        if (content == null) return;
        View root = content.getRootView();
        synchronized (CLIPPED) {
            if (!CLIPPED.containsKey(root)) {
                CLIPPED.put(root, Boolean.FALSE);
                root.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> check(v));
                root.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                    @Override public void onViewAttachedToWindow(View v) { check(v); }
                    @Override public void onViewDetachedFromWindow(View v) {
                        synchronized (CLIPPED) { CLIPPED.put(v, Boolean.FALSE); }
                        refreshBar();
                    }
                });
            }
        }
        root.post(() -> check(root));
        check(root);
    }

    /** Marks whether this popup currently covers the bar, then repaints the bar accordingly. */
    private static void check(View root) {
        View bar = liveBar.get();
        boolean covers = false;
        if (bar != null && bar.isAttachedToWindow() && root.isAttachedToWindow() && root.isShown() && root.getHeight() > 0) {
            int[] at = new int[2];
            bar.getLocationOnScreen(at);
            int barTop = at[1];
            root.getLocationOnScreen(at);
            covers = at[1] < barTop && at[1] + root.getHeight() > barTop + 1;
        }
        Boolean was;
        synchronized (CLIPPED) { was = CLIPPED.put(root, covers); }
        if (!Boolean.valueOf(covers).equals(was)) refreshBar();
    }

    private static boolean popupOverBar() {
        synchronized (CLIPPED) {
            for (Map.Entry<View, Boolean> e : CLIPPED.entrySet()) {
                if (Boolean.TRUE.equals(e.getValue()) && e.getKey().isAttachedToWindow()) return true;
            }
        }
        return false;
    }

    private static void refreshBar() {
        View bar = liveBar.get();
        if (bar != null) bar.post(() -> glass(bar));
    }

    static void attach(ViewGroup area) {
        CompactBar bar;
        synchronized (ATTACHED) {
            bar = ATTACHED.get(area);
            if (bar == null) {
                bar = new CompactBar();
                ATTACHED.put(area, bar);
                area.addOnLayoutChangeListener(bar);
            }
        }
        bar.apply(area);
    }

    @Override
    public void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
        if (v instanceof ViewGroup area) apply(area);
    }

    /** Idempotent: writes only layout params that differ, so it never loops on layout. */
    void apply(ViewGroup area) {
        if (area.getChildCount() == 0) return;
        View root = area.getChildAt(0);
        Resources res = root.getResources();
        float density = res.getDisplayMetrics().density;
        String pkg = root.getContext().getPackageName();
        int stock = dimen(res, pkg, "input_bottom_height");
        if (stock <= 0) {
            pkg = PHRASE;
            stock = dimen(res, pkg, "input_bottom_height");
        }
        ViewGroup.LayoutParams rootLp = root.getLayoutParams();
        if (stock <= 0 || rootLp == null) return;
        int target = Math.round(TARGET_DP * density);
        if (target >= stock) return;
        boolean changed = false;
        if (rootLp.height != target) {
            rootLp.height = target;
            changed = true;
        }
        int button = dimen(res, pkg, "input_bottom_button_height");
        int buttonTop = Math.max(0, (target - (button > 0 ? button : Math.round(30 * density))) / 2);
        for (String name : BUTTONS) {
            View view = find(root, res, pkg, name);
            if (view != null) changed |= setTop(view, buttonTop);
        }
        int stockTop = dimen(res, pkg, "input_bottom_button_margin_top");
        for (String name : SCALED) {
            View view = find(root, res, pkg, name);
            if (view == null || !(view.getLayoutParams() instanceof ViewGroup.MarginLayoutParams mlp)) continue;
            int original = view.getTag(TAG_KEY) instanceof Integer saved ? saved : mlp.topMargin;
            view.setTag(TAG_KEY, original);
            int scaled = name.startsWith("red_point") ? buttonTop - (stockTop - original)
                    : Math.round(original * (float) target / stock);
            // The cursor slider is placed against the buttons; scaled alone it lands lower and
            // runs into the gesture line.
            if (name.equals("input_bottom_seek_bar")) {
                // Its own height even before the first layout, so the first frame and every later
                // one land on the same spot instead of jumping once it is measured.
                int h = mlp.height > 0 ? mlp.height : view.getHeight();
                if (h <= 0) {
                    view.measure(View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
                            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
                    h = view.getMeasuredHeight();
                }
                // At the bar's top edge it still sits on the gesture line, so it is drawn LIFT_DP
                // higher, into the gap under the keys; the bar no longer clips it there.
                scaled = 0;
                float lift = -LIFT_DP * density;
                if (view.getTranslationY() != lift) view.setTranslationY(lift);
                // Every container from the slider up to the bar area, plus the area's own parent.
                android.view.ViewParent up = view.getParent();
                for (int depth = 0; up instanceof ViewGroup group && depth < 8; depth++) {
                    if (group.getClipChildren()) group.setClipChildren(false);
                    if (group.getClipToPadding()) group.setClipToPadding(false);
                    if (group.getClipToOutline()) group.setClipToOutline(false);
                    if (group == area.getParent()) break;
                    up = group.getParent();
                }
            }
            changed |= setTop(view, Math.max(0, scaled));
        }
        if (changed) root.requestLayout();
        View bar = find(root, res, pkg, "input_bottom_view");
        if (bar != null) liveBar = new java.lang.ref.WeakReference<>(bar);
        glass(bar);
    }

    /**
     * Gives the bar the keyboard's glass: the same system background blur (ViewRootImpl's
     * BackgroundBlurDrawable) under the bar's own colour at the keyboard body's alpha. Runs again
     * whenever HyperOS repaints the bar with a new solid colour.
     */
    /** Set once the system blur cannot be reached, so the bar stays solid without retrying every layout. */
    private static volatile boolean blurBroken;

    private static void glass(View bar) {
        if (blurBroken) return;
        if (bar == null || bar.getWidth() <= 0 || !bar.isAttachedToWindow()) return;
        android.content.SharedPreferences prefs = GlassPrefs.get();
        // HyperOS panels (clipboard, keyboard switcher) slide under the bar; while one is open the
        // bar keeps its stock solid colour so the panel does not show through it.
        boolean on = prefs.getBoolean(Prefs.GLASS, true) && prefs.getBoolean(Prefs.BAR_GLASS, true) && !popupOverBar();
        android.graphics.drawable.Drawable bg = bar.getBackground();
        if (bg instanceof GlassLayer layer) {
            if (on) return;
            bar.setBackground(new android.graphics.drawable.ColorDrawable(layer.color));
            return;
        }
        if (!on || !(bg instanceof android.graphics.drawable.ColorDrawable solid)) return;
        int color = solid.getColor();
        int alpha = barAlpha();
        int radius = Math.round(parse(prefs.getString(Prefs.GLASS_BLUR, "20"), 20) * 1.6f);
        try {
            Method viewRoot = View.class.getDeclaredMethod("getViewRootImpl");
            viewRoot.setAccessible(true);
            Object root = viewRoot.invoke(bar);
            if (root == null) return;
            Method create = root.getClass().getDeclaredMethod("createBackgroundBlurDrawable");
            create.setAccessible(true);
            android.graphics.drawable.Drawable blur = (android.graphics.drawable.Drawable) create.invoke(root);
            Method setRadius = blur.getClass().getDeclaredMethod("setBlurRadius", int.class);
            setRadius.setAccessible(true);
            setRadius.invoke(blur, radius);
            bar.setBackground(new GlassLayer(blur, (color & 0x00ffffff) | (Math.max(0, Math.min(255, alpha)) << 24), color));
        } catch (Throwable failure) {
            // Missing framework API stays missing; anything else may work on the next layout.
            if (failure instanceof NoSuchMethodException || failure instanceof NoSuchFieldException) blurBroken = true;
            android.util.Log.w(XGboardModule.TAG, "bar glass unavailable: " + failure);
        }
    }

    /** Same alpha as the keyboard body: the "background opacity" slider is how see-through it is. */
    private static int barAlpha() {
        int opacity;
        try { opacity = GlassPrefs.get().getInt(Prefs.GLASS_OPACITY, 40); } catch (Throwable t) { opacity = 40; }
        return Math.round(255f * (100 - Math.max(0, Math.min(100, opacity))) / 100f);
    }

    private static int parse(String value, int def) {
        try { return Integer.parseInt(value.trim()); } catch (Throwable t) { return def; }
    }

    /** Blur + tint, remembering the bar's original solid colour so it can be put back. */
    private static final class GlassLayer extends android.graphics.drawable.LayerDrawable {
        final int color;

        GlassLayer(android.graphics.drawable.Drawable blur, int tint, int original) {
            super(new android.graphics.drawable.Drawable[]{blur, new android.graphics.drawable.ColorDrawable(tint)});
            this.color = original;
        }

        /** Follows the opacity slider without waiting for HyperOS to repaint the bar. */
        @Override public void draw(android.graphics.Canvas canvas) {
            if (getDrawable(1) instanceof android.graphics.drawable.ColorDrawable tint) {
                int want = (tint.getColor() & 0x00ffffff) | (Math.max(0, Math.min(255, barAlpha())) << 24);
                if (tint.getColor() != want) tint.setColor(want);
            }
            super.draw(canvas);
        }
    }

    private static boolean setTop(View view, int top) {
        if (!(view.getLayoutParams() instanceof ViewGroup.MarginLayoutParams mlp) || mlp.topMargin == top) return false;
        mlp.topMargin = top;
        view.setLayoutParams(mlp);
        return true;
    }

    private static View find(View root, Resources res, String pkg, String name) {
        int id = res.getIdentifier(name, "id", pkg);
        return id == 0 ? null : root.findViewById(id);
    }

    private static int dimen(Resources res, String pkg, String name) {
        try {
            int id = res.getIdentifier(name, "dimen", pkg);
            return id == 0 ? 0 : res.getDimensionPixelSize(id);
        } catch (Throwable ignored) {
            return 0;
        }
    }
}
