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
            hookTabletLandscape(injector);
            hookBarRecolor(injector);
            hookManagerRecolor(loader);
            hookInputViewNavPadding(loader);
            hookBarIconCopies();
            hookPopups();
            module.info("bottom bar hooks ready");
        }

        /**
         * When a message is sent in chat apps (Telegram/WhatsApp/Instagram), Gboard rewrites
         * InputView's bottom padding with the navigation-bar inset (~75px) and KashiIme trims it
         * back to 0 on the next layout pass (~12ms later). That 1091 -> 1016px height bounce
         * triggers WindowManager CONTROLS_CHANGED -> client onCancelled, leaving the IME animation
         * leash misaligned. Intercept InputView.setPadding/setPaddingRelative synchronously before
         * the nav-inset padding is applied whenever the HyperOS bottom bar is visible.
         */
        private void hookInputViewNavPadding(ClassLoader loader) {
            try {
                Class<?> inputView = Class.forName(
                        "com.google.android.libraries.inputmethod.inputview.InputView", false, loader);
                for (String name : new String[]{"setPadding", "setPaddingRelative"}) {
                    Method m = inputView.getMethod(name, int.class, int.class, int.class, int.class);
                    module.hook(m, chain -> {
                        if (chain.getThisObject() instanceof View v && inputView.isInstance(v)
                                && chain.getArg(3) instanceof Integer bottom && bottom > 0) {
                            View bar = liveBar.get();
                            if (bar != null && bar.isAttachedToWindow() && bar.isShown()) {
                                int nav = navBottomInset(v);
                                float density = v.getResources().getDisplayMetrics().density;
                                int limit = (nav > 0 ? nav : Math.round(32f * density)) + Math.round(8f * density);
                                if (bottom <= limit) {
                                    int dp;
                                    try { dp = GlassPrefs.get().getInt(Prefs.BOTTOM_PADDING, 0); }
                                    catch (Throwable t) { dp = 0; }
                                    int want = dp > 0
                                            ? Math.round(Math.max(0, Math.min(64, dp)) * density)
                                            : 0;
                                    if (bottom != want) {
                                        Object[] args = chain.getArgs().toArray();
                                        args[3] = want;
                                        return chain.proceed(args);
                                    }
                                }
                            }
                        }
                        return chain.proceed();
                    });
                }
            } catch (Throwable failure) {
                module.error("input view nav padding guard unavailable", failure);
            }
        }

        private static int navBottomInset(View v) {
            try {
                android.view.WindowInsets wi = v.getRootWindowInsets();
                if (wi == null) return 0;
                return wi.getInsetsIgnoringVisibility(android.view.WindowInsets.Type.navigationBars()).bottom;
            } catch (Throwable ignored) {
                return 0;
            }
        }

        /**
         * The keyboard recolours the bar through InputMethodServiceInjector.customizeBottomViewColor
         * (Gboard does it when its own colours change, e.g. switching to voice typing). HyperOS then
         * paints the bar with a plain colour, replacing its glass; reject vivid/theme-mismatched
         * colours BEFORE they recolour the bar icons black, and put the glass back right away.
         */
        private void hookBarRecolor(Class<?> injector) {
            for (Method m : injector.getDeclaredMethods()) {
                if (!m.getName().equals("customizeBottomViewColor") || m.getReturnType() != void.class) continue;
                try {
                    module.hook(m, chain -> {
                        if (hasBadColorArg(chain.getArgs())) return null;
                        Object result = chain.proceed();
                        refreshBar();
                        return result;
                    });
                } catch (Throwable failure) {
                    module.error("bar recolour watch unavailable", failure);
                }
            }
        }

        /**
         * The bar code itself (InputMethodBottomManager.setBottomColor, in the HyperOS plugin dex)
         * is also called directly, e.g. by the Kashi bar when it samples the keyboard colour; that
         * paints the bar solid and switches icon tint to black when it samples a bright blue button
         * (like Writing Tools' "Proofread" chip). Block bad colour updates before they run.
         */
        private void hookManagerRecolor(ClassLoader loader) {
            try {
                Class<?> modules = Class.forName("android.inputmethodservice.InputMethodModuleManager");
                Method load = modules.getDeclaredMethod("loadDex", ClassLoader.class, String.class);
                java.util.Set<ClassLoader> done = java.util.Collections.synchronizedSet(
                        java.util.Collections.newSetFromMap(new WeakHashMap<>()));
                // If the HyperOS plugin dex was already loaded before onPackageReady, hook it now.
                tryHookLoadedManager(modules, loader, done);
                module.hook(load, chain -> {
                    Object result = chain.proceed();
                    try {
                        if (chain.getArg(0) instanceof ClassLoader cl) {
                            hookBottomManager(cl, done);
                        }
                    } catch (Throwable failure) {
                        module.error("bar manager recolour watch unavailable", failure);
                    }
                    return result;
                });
            } catch (Throwable failure) {
                module.error("bar manager recolour watch unavailable", failure);
            }
        }

        private void tryHookLoadedManager(Class<?> modules, ClassLoader loader, java.util.Set<ClassLoader> done) {
            try {
                hookBottomManager(loader, done);
            } catch (Throwable ignored) { }
            try {
                for (java.lang.reflect.Field f : modules.getDeclaredFields()) {
                    if (!java.lang.reflect.Modifier.isStatic(f.getModifiers())) continue;
                    f.setAccessible(true);
                    Object v = f.get(null);
                    if (v instanceof ClassLoader cl) {
                        try { hookBottomManager(cl, done); } catch (Throwable ignored) { }
                    } else if (v instanceof Map<?, ?> map) {
                        for (Object val : map.values()) {
                            if (val instanceof ClassLoader cl) {
                                try { hookBottomManager(cl, done); } catch (Throwable ignored) { }
                            }
                        }
                    }
                }
            } catch (Throwable ignored) { }
        }

        private void hookBottomManager(ClassLoader cl, java.util.Set<ClassLoader> done) throws ClassNotFoundException {
            if (cl == null) return;
            Class<?> mgr = Class.forName("com.miui.inputmethod.InputMethodBottomManager", false, cl);
            if (!done.add(mgr.getClassLoader())) return;
            int hookedColor = 0, hookedInsets = 0;
            for (Method m : mgr.getDeclaredMethods()) {
                if (m.getName().equals("setBottomColor") && m.getReturnType() == void.class) {
                    module.hook(m, c -> {
                        if (hasBadColorArg(c.getArgs())) return null;
                        Object r = c.proceed();
                        refreshBar();
                        return r;
                    });
                    hookedColor++;
                } else if (m.getName().equals("afterComputeInsets") && m.getParameterCount() == 1
                        && m.getParameterTypes()[0] == android.inputmethodservice.InputMethodService.Insets.class) {
                    // HyperOS's afterComputeInsets compares insets.contentTopInsets against
                    // (screenHeightWithoutStatusBar - bottomBarHeight - 20) to detect floating
                    // keyboards and hides mMiuiBottomArea (sFloatEnable = true -> GONE). During
                    // typing in chat apps (Telegram/WhatsApp/Instagram), transient computeInsets
                    // passes can exceed that threshold while the keyboard is still docked, hiding
                    // the whole bottom bar on every keystroke. Mask contentTopInsets during the
                    // stock check unless the keyboard is genuinely floating (TOUCHABLE_INSETS_REGION
                    // narrower than the screen), then restore it unchanged.
                    module.hook(m, c -> {
                        if (!(c.getArg(0) instanceof android.inputmethodservice.InputMethodService.Insets insets)) {
                            return c.proceed();
                        }
                        if (isFloatingKeyboard(mgr, insets)) {
                            module.info("floating keyboard insets: tb=" + insets.touchableRegion.getBounds()
                                    + " contentTop=" + insets.contentTopInsets);
                            return c.proceed();
                        }
                        int saved = insets.contentTopInsets;
                        insets.contentTopInsets = 0;
                        try {
                            return c.proceed();
                        } finally {
                            insets.contentTopInsets = saved;
                        }
                    });
                    hookedInsets++;
                }
            }
            module.info("bottom manager hooks ready: color=" + hookedColor + ", insets=" + hookedInsets);
        }

        private static volatile java.lang.reflect.Field bottomHelperField;
        private static volatile java.lang.reflect.Field bottomImsField;

        private static boolean isFloatingKeyboard(Class<?> mgr, android.inputmethodservice.InputMethodService.Insets insets) {
            if (insets.touchableInsets != android.inputmethodservice.InputMethodService.Insets.TOUCHABLE_INSETS_REGION
                    || insets.touchableRegion == null) {
                return false;
            }
            android.graphics.Rect tb = insets.touchableRegion.getBounds();
            if (tb.width() <= 0 || tb.height() <= 0) return false;
            try {
                java.lang.reflect.Field hf = bottomHelperField;
                if (hf == null || hf.getDeclaringClass() != mgr) {
                    hf = mgr.getDeclaredField("sBottomViewHelper");
                    hf.setAccessible(true);
                    bottomHelperField = hf;
                }
                Object helper = hf.get(null);
                if (helper == null) return false;
                java.lang.reflect.Field imsField = bottomImsField;
                if (imsField == null || imsField.getDeclaringClass() != helper.getClass()) {
                    imsField = helper.getClass().getDeclaredField("mInputMethodService");
                    imsField.setAccessible(true);
                    bottomImsField = imsField;
                }
                if (!(imsField.get(helper) instanceof android.inputmethodservice.InputMethodService ims)) return false;
                android.util.DisplayMetrics dm = ims.getResources().getDisplayMetrics();
                int screenW = dm.widthPixels;
                int screenH = dm.heightPixels;
                // A genuine floating keyboard is both narrower than the screen and lifted above the bottom edge.
                return screenW > 0 && screenH > 0
                        && tb.width() < screenW - 40
                        && tb.bottom < screenH - Math.round(60 * dm.density);
            } catch (Throwable ignored) {
                return false;
            }
        }

        private static boolean hasBadColorArg(java.util.List<Object> args) {
            if (args == null || !GlassPrefs.get().getBoolean(Prefs.GLASS, true)) return false;
            boolean night = (android.content.res.Resources.getSystem().getConfiguration().uiMode
                    & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                    == android.content.res.Configuration.UI_MODE_NIGHT_YES;
            // Inspect the first ARGB colour argument (alpha >= 0x80 skips resource IDs / small flags).
            for (Object a : args) {
                if (!(a instanceof Integer i)) continue;
                int c = i;
                if ((c >>> 24) >= 0x80) {
                    return vivid(c) || !matchesTheme(c, night);
                }
            }
            return false;
        }

        /**
         * With the soft glass panel on, the clipboard engine draws its own copy of the bar's two
         * icons onto the panel (its OfficialBarIcons overlay), made for a panel that hides the bar.
         * XGboard's bar stays visible under the panel, so the copy showed up as doubled icons.
         */
        private void hookBarIconCopies() {
            try {
                Method add = android.view.ViewOverlay.class.getDeclaredMethod("add", android.graphics.drawable.Drawable.class);
                module.hook(add, chain -> {
                    Object d = chain.getArg(0);
                    if (d != null && d.getClass().getName().endsWith("OfficialBarIcons")) return null;
                    return chain.proceed();
                });
            } catch (Throwable failure) {
                module.error("bar icon copy fix unavailable", failure);
            }
        }

        /**
         * The HyperOS bar plugin leaves the bar out whenever its context is in landscape. The plugin's
         * context (InputMethodServiceInjector.getModuleContext, used only to add the bar) reports
         * portrait, so the bar is there in landscape too, on phones and tablets.
         */
        private void hookTabletLandscape(Class<?> injector) {
            try {
                Method m = injector.getDeclaredMethod("getModuleContext", android.content.Context.class);
                module.hook(m, chain -> {
                    Object result = chain.proceed();
                    try {
                        if (result instanceof android.content.Context ctx) {
                            android.content.res.Configuration c = ctx.getResources().getConfiguration();
                            if (c.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE) {
                                android.content.res.Configuration portrait = new android.content.res.Configuration(c);
                                portrait.orientation = android.content.res.Configuration.ORIENTATION_PORTRAIT;
                                return ctx.createConfigurationContext(portrait);
                            }
                        }
                    } catch (Throwable failure) {
                        module.error("tablet bar skipped", failure);
                    }
                    return result;
                });
            } catch (Throwable failure) {
                module.error("tablet bar unavailable", failure);
            }
        }

        /**
         * HyperOS's clipboard / keyboard-switch panels are PopupWindows that reach down to the screen
         * bottom and used to hide under the opaque bar. With the glass bar they would show through,
         * so every popup that overlaps the bar is clipped at the bar's top edge (see clip).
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
        // The clipboard engine recolours the panel a moment after it shows (its own retries).
        for (long delay : RECHECK_MS) root.postDelayed(() -> check(root), delay);
    }

    private static final long[] RECHECK_MS = {150, 450, 1100};

    /** Marks whether this popup currently covers the bar, then repaints the bar accordingly. */
    private static void check(View root) {
        View bar = liveBar.get();
        boolean covers = false;
        int visible = 0;
        if (bar != null && bar.isAttachedToWindow() && root.isAttachedToWindow() && root.isShown() && root.getHeight() > 0) {
            int[] at = new int[2];
            bar.getLocationOnScreen(at);
            int barTop = at[1];
            root.getLocationOnScreen(at);
            covers = at[1] < barTop && at[1] + root.getHeight() > barTop + 1;
            visible = barTop - at[1];
        }
        clip(root, covers ? visible : -1);
        boolean glassy = covers && glassPanel(root);
        Integer color = covers && !glassy ? panelColor(root) : null;
        // A glass panel (soft glass option) blurs through the system, which ignores view clipping:
        // end its content at the bar's top so the blur does not cover the bar icons.
        lift(root, glassy ? root.getHeight() - visible : 0);
        Boolean was;
        synchronized (CLIPPED) { was = CLIPPED.put(root, covers); }
        boolean repaint = !Boolean.valueOf(covers).equals(was);
        // The panel's colour can change while it is open (the clipboard engine tints it once it
        // knows the bar colour): the bar follows every change, not just the first one.
        if (covers && !java.util.Objects.equals(panelColor, color)) {
            panelColor = color;
            repaint = true;
        }
        if (repaint) refreshBar();
    }

    private static final int CLIP_TAG = 0x7f0b5a10, LIFT_TAG = 0x7f0b5a11;

    private static void lift(View root, int px) {
        if (!(root instanceof ViewGroup g) || g.getChildCount() == 0) return;
        View content = g.getChildAt(0);
        if (!(content.getLayoutParams() instanceof ViewGroup.MarginLayoutParams lp)) return;
        Object saved = content.getTag(LIFT_TAG);
        if (px <= 0 && saved == null) return;
        int base = saved instanceof Integer i ? i : lp.bottomMargin;
        int want = base + Math.max(0, px);
        if (px <= 0) content.setTag(LIFT_TAG, null);
        else content.setTag(LIFT_TAG, base);
        if (lp.bottomMargin != want) {
            lp.bottomMargin = want;
            content.setLayoutParams(lp);
        }
    }

    /**
     * Cuts the panel's drawing at the bar's top edge. The soft glass panel paints its background
     * down over the slim bar (made for the taller stock bar), which hid the top of the bar icons.
     */
    private static void clip(View root, int height) {
        if (height > 0) {
            android.graphics.Rect r = root.getClipBounds();
            if (r == null || r.top != 0 || r.left != 0 || r.right != root.getWidth() || r.bottom != height) {
                root.setClipBounds(new android.graphics.Rect(0, 0, root.getWidth(), height));
            }
            root.setTag(CLIP_TAG, Boolean.TRUE);
        } else if (root.getTag(CLIP_TAG) != null) {
            root.setTag(CLIP_TAG, null);
            root.setClipBounds(null);
        }
    }

    /** Background colour of the panel now covering the bar, so the bar can wear the same colour. */
    private static volatile Integer panelColor;

    /** The clipboard engine's soft glass puts a layered blur background on the panel's content view. */
    private static boolean glassPanel(View root) {
        if (!(root instanceof ViewGroup g) || g.getChildCount() == 0) return false;
        if (!(g.getChildAt(0).getBackground() instanceof android.graphics.drawable.LayerDrawable layers)) return false;
        for (int i = 0; i < layers.getNumberOfLayers(); i++) {
            android.graphics.drawable.Drawable d = layers.getDrawable(i);
            String n = d == null ? "" : d.getClass().getName();
            if (n.endsWith("TopEdgeHighlight") || n.contains("BlurDrawable")) return true;
        }
        return false;
    }

    /** The first solid background in the panel's top few levels (HyperOS: LinearLayout inside_view). */
    private static Integer panelColor(View root) {
        View v = root;
        for (int depth = 0; depth < 5 && v != null; depth++) {
            Integer shown = shownColor(v.getBackground());
            if (shown != null) return shown;
            v = v instanceof ViewGroup g && g.getChildCount() > 0 ? g.getChildAt(0) : null;
        }
        return null;
    }

    private static final int SAMPLE = 16;
    private static final android.graphics.Bitmap PIXELS =
            android.graphics.Bitmap.createBitmap(SAMPLE, SAMPLE, android.graphics.Bitmap.Config.ARGB_8888);
    private static final android.graphics.Canvas PIXEL_CANVAS = new android.graphics.Canvas(PIXELS);

    /**
     * The colour a plain background really paints, tint included. The clipboard engine recolours
     * the panel with setTint, which ColorDrawable.getColor() does not report, so a copy of the
     * drawable is painted into a few pixels and read back. Null unless the result is opaque.
     */
    private static Integer shownColor(android.graphics.drawable.Drawable bg) {
        if (!(bg instanceof android.graphics.drawable.ColorDrawable)
                && !(bg instanceof android.graphics.drawable.GradientDrawable)) return null;
        try {
            android.graphics.drawable.Drawable.ConstantState state = bg.getConstantState();
            android.graphics.drawable.Drawable copy = state == null ? null : state.newDrawable();
            if (copy == null) return null;
            copy.setBounds(0, 0, SAMPLE, SAMPLE);
            synchronized (PIXELS) {
                PIXELS.eraseColor(0);
                copy.draw(PIXEL_CANVAS);
                int c = PIXELS.getPixel(SAMPLE / 2, SAMPLE / 2);
                return (c >>> 24) == 0xff ? c : null;
            }
        } catch (Throwable t) {
            return null;
        }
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
        keepOverlaysAboveBar(area);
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
        if (bar == null || bar.getWidth() <= 0 || !bar.isAttachedToWindow()) return;
        android.content.SharedPreferences prefs = GlassPrefs.get();
        // HyperOS panels (clipboard, keyboard switcher) slide over the bar. Under a solid panel the
        // bar wears the panel's own colour so the two read as one surface; a glass panel leaves
        // the bar its glass.
        Integer panel = popupOverBar() ? panelColor : null;
        boolean glassEnabled = prefs.getBoolean(Prefs.GLASS, true);
        boolean on = !blurBroken && glassEnabled && prefs.getBoolean(Prefs.BAR_GLASS, true);
        android.graphics.drawable.Drawable bg = bar.getBackground();
        boolean night = (android.content.res.Resources.getSystem().getConfiguration().uiMode
                & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                == android.content.res.Configuration.UI_MODE_NIGHT_YES;
        int fallbackColor = night ? 0xFF1B1B1B : 0xFFF2F2F7;
        int color;
        if (bg instanceof GlassLayer layer) color = layer.color;
        else if (bg instanceof PanelColor borrowed) color = borrowed.original;
        else if (bg instanceof android.graphics.drawable.ColorDrawable solid) color = solid.getColor();
        else {
            Integer sampled = shownColor(bg);
            color = sampled != null ? sampled : (plainColor != null ? plainColor : fallbackColor);
        }
        // HyperOS colours the bar from the keyboard's bottom row. When glass mode is on, a coloured
        // button (writing tools' blue chip) or a light dialog/settings popup in dark mode turned
        // the bar blue or white: keep the last plain theme-matching colour instead.
        if (glassEnabled) {
            boolean badColor = vivid(color) || !matchesTheme(color, night);
            if (badColor) {
                color = (plainColor != null && matchesTheme(plainColor, night)) ? plainColor : fallbackColor;
            } else {
                plainColor = color;
            }
        }
        if (panel != null) {
            if (!(bg instanceof PanelColor shown) || shown.getColor() != panel) bar.setBackground(new PanelColor(panel, color));
            return;
        }
        if (!on) {
            if (bg instanceof GlassLayer || bg instanceof PanelColor
                    || (bg instanceof android.graphics.drawable.ColorDrawable solid && solid.getColor() != color)) {
                bar.setBackground(new android.graphics.drawable.ColorDrawable(color));
            }
            return;
        }
        // The blur belongs to the window it was made for. If Gboard rebuilt the keyboard window
        // (voice typing does), the old blur draws nothing and the text behind shows.
        Object currentRoot = viewRoot(bar);
        if (bg instanceof GlassLayer layer && layer.root == currentRoot) {
            if (layer.color != color) layer.updateColor(color);
            return;
        }
        int alpha = barAlpha();
        int radius = Math.round(parse(prefs.getString(Prefs.GLASS_BLUR, "20"), 20) * 1.6f);
        try {
            if (currentRoot == null) return;
            watchBlur(bar);
            Method create = currentRoot.getClass().getDeclaredMethod("createBackgroundBlurDrawable");
            create.setAccessible(true);
            android.graphics.drawable.Drawable blur = (android.graphics.drawable.Drawable) create.invoke(currentRoot);
            Method setRadius = blur.getClass().getDeclaredMethod("setBlurRadius", int.class);
            setRadius.setAccessible(true);
            setRadius.invoke(blur, radius);
            bar.setBackground(new GlassLayer(blur, (color & 0x00ffffff) | (Math.max(0, Math.min(255, alpha)) << 24), color, currentRoot));
        } catch (Throwable failure) {
            // Missing framework API stays missing; anything else may work on the next layout.
            if (failure instanceof NoSuchMethodException || failure instanceof NoSuchFieldException) blurBroken = true;
            android.util.Log.w(XGboardModule.TAG, "bar glass unavailable: " + failure);
        }
    }

    private static volatile Integer plainColor;

    private static boolean vivid(int c) {
        int r = (c >> 16) & 0xff, g = (c >> 8) & 0xff, b = c & 0xff;
        return Math.max(r, Math.max(g, b)) - Math.min(r, Math.min(g, b)) > 40;
    }

    /** Rejects bright white bar tints in dark mode (e.g. voice settings tap) and dark tints in light mode. */
    private static boolean matchesTheme(int c, boolean night) {
        int r = (c >> 16) & 0xff, g = (c >> 8) & 0xff, b = c & 0xff;
        int luma = (r * 299 + g * 587 + b * 114) / 1000;
        return night ? luma < 140 : luma > 110;
    }

    private static volatile Method viewRootMethod;

    private static Object viewRoot(View view) {
        try {
            Method m = viewRootMethod;
            if (m == null) {
                m = View.class.getDeclaredMethod("getViewRootImpl");
                m.setAccessible(true);
                viewRootMethod = m;
            }
            return m.invoke(view);
        } catch (Throwable t) {
            return null;
        }
    }

    /**
     * Whether the system draws cross-window blur right now. HyperOS turns it off at times (power
     * saving, heat, some full-screen states); the bar then goes solid instead of showing the text
     * behind it through a bare tint.
     */
    private static volatile boolean systemBlur = true;
    private static volatile boolean blurWatched;

    private static void watchBlur(View bar) {
        if (blurWatched) return;
        blurWatched = true;
        try {
            android.view.WindowManager wm = bar.getContext().getSystemService(android.view.WindowManager.class);
            if (wm == null) return;
            wm.addCrossWindowBlurEnabledListener(enabled -> {
                systemBlur = enabled;
                View live = liveBar.get();
                if (live != null) live.invalidate();
            });
        } catch (Throwable t) {
            android.util.Log.w(XGboardModule.TAG, "blur state unavailable: " + t);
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

    /** The panel's colour lent to the bar, remembering the bar's own colour for the glass. */
    private static final class PanelColor extends android.graphics.drawable.ColorDrawable {
        /** The bar's own colour. HyperOS repainting the bar meanwhile (setBackgroundColor) lands here. */
        int original;
        private final boolean built;

        PanelColor(int color, int original) {
            super(color);
            this.original = original;
            built = true;
        }

        @Override public void setColor(int color) {
            if (built) original = color;
            else super.setColor(color);
        }
    }

    /** Blur + tint, remembering the bar's original solid colour so it can be put back. */
    private static final class GlassLayer extends android.graphics.drawable.LayerDrawable {
        int color;
        final Object root;

        GlassLayer(android.graphics.drawable.Drawable blur, int tint, int original, Object root) {
            super(new android.graphics.drawable.Drawable[]{blur, new android.graphics.drawable.ColorDrawable(tint)});
            this.color = original;
            this.root = root;
        }

        void updateColor(int original) {
            this.color = original;
            if (getDrawable(1) instanceof android.graphics.drawable.ColorDrawable tint) {
                int alpha = tint.getColor() >>> 24;
                tint.setColor((original & 0x00ffffff) | (alpha << 24));
            }
            invalidateSelf();
        }

        /** Follows the opacity slider without waiting for HyperOS to repaint the bar. */
        @Override public void draw(android.graphics.Canvas canvas) {
            if (getDrawable(1) instanceof android.graphics.drawable.ColorDrawable tint) {
                // No blur behind (system blur off, or a software canvas): solid, not see-through.
                int alpha = systemBlur && canvas.isHardwareAccelerated() ? barAlpha() : 255;
                int want = (color & 0x00ffffff) | (Math.max(0, Math.min(255, alpha)) << 24);
                if (tint.getColor() != want) tint.setColor(want);
            }
            super.draw(canvas);
        }
    }

    private static final int OVERLAY_PAD_KEY = 0x7f0b5a12;
    private static final int INPUT_MIN_KEY = 0x7f0b5a13;
    private static final int PILL_ACTIVE_KEY = 0x7f0b5a14;

    /**
     * Gboard's compact voice-typing pill lives in an overlay frame next to the keyboard panel
     * (both in the window's content view). In that mode Gboard shrinks the keyboard to a strip and
     * lets the pill hang down over the navigation area, which on HyperOS is the bar: the pill
     * covered the bar's buttons. While the keyboard is that short, the keyboard area is made one
     * bar taller and the overlay ends at the bar's top edge, so the pill sits right above the bar.
     */
    private static void keepOverlaysAboveBar(ViewGroup area) {
        if (!(area.getParent() instanceof android.widget.LinearLayout panel)) return;
        if (!(panel.getParent() instanceof ViewGroup content)) return;
        int barHeight = area.getVisibility() == View.VISIBLE ? area.getHeight() : 0;
        if (barHeight <= 0) return;
        // Only inspect the real keyboard inputArea (never candidatesArea / fullscreenArea above it:
        // when text is typed and candidatesArea becomes VISIBLE with a small height, picking the
        // first visible child treated candidatesArea as a short voice pill and inflated its
        // minimumHeight, pushing the whole keyboard and bottom bar down off-screen).
        View input = panel.findViewById(android.R.id.inputArea);
        if (!(input instanceof ViewGroup inputArea) || inputArea == area || inputArea.getVisibility() != View.VISIBLE) {
            return;
        }
        int h = inputArea.getHeight();
        int baseMin = inputArea.getTag(INPUT_MIN_KEY) instanceof Integer saved ? saved : inputArea.getMinimumHeight();
        inputArea.setTag(INPUT_MIN_KEY, baseMin);
        boolean wasPill = Boolean.TRUE.equals(inputArea.getTag(PILL_ACTIVE_KEY));
        boolean pill = false;
        if (h > 0 && inputArea.isShown()) {
            // Subtract the bar height we added when in pill mode, and use hysteresis so transient
            // height changes (translate bar, voice command sheet) never oscillate and jitter.
            int natural = wasPill ? Math.max(0, h - barHeight) : h;
            int enterLimit = barHeight * 2;
            int exitLimit = barHeight * 3;
            pill = wasPill ? (natural > 0 && natural < exitLimit) : (natural > 0 && natural < enterLimit);
        }
        inputArea.setTag(PILL_ACTIVE_KEY, pill);
        int wantMin = pill ? Math.max(baseMin, (wasPill ? Math.max(0, h - barHeight) : h) + barHeight) : baseMin;
        // Avoid micro-adjustments that trigger continuous layout passes (screen vibration/jitter).
        if (Math.abs(inputArea.getMinimumHeight() - wantMin) > 2) {
            inputArea.setMinimumHeight(wantMin);
        }
        for (int i = 0; i < content.getChildCount(); i++) {
            View child = content.getChildAt(i);
            if (child == panel || !(child instanceof ViewGroup)) continue;
            int base = child.getTag(OVERLAY_PAD_KEY) instanceof Integer saved ? saved : child.getPaddingBottom();
            child.setTag(OVERLAY_PAD_KEY, base);
            // Only lift overlays tall enough to hold content above the bar; lifting a short
            // accessory strip (e.g. Rambler listening pill) pushes it outside its 315px window.
            boolean canLift = pill && child.getHeight() > barHeight * 2;
            int want = base + (canLift ? barHeight : 0);
            if (child.getPaddingBottom() != want) {
                child.setPadding(child.getPaddingLeft(), child.getPaddingTop(), child.getPaddingRight(), want);
            }
        }
    }

    private static boolean setTop(View view, int top) {
        if (!(view.getLayoutParams() instanceof ViewGroup.MarginLayoutParams mlp) || mlp.topMargin == top) return false;
        mlp.topMargin = top;
        view.setLayoutParams(mlp);
        return true;
    }

    /** getIdentifier is a slow string lookup and apply() runs on every keyboard layout pass. */
    private static final Map<String, Integer> IDS = new java.util.concurrent.ConcurrentHashMap<>();

    private static int id(Resources res, String pkg, String type, String name) {
        String key = pkg + ':' + type + '/' + name;
        Integer id = IDS.get(key);
        if (id == null) {
            id = res.getIdentifier(name, type, pkg);
            IDS.put(key, id);
        }
        return id;
    }

    private static View find(View root, Resources res, String pkg, String name) {
        int id = id(res, pkg, "id", name);
        return id == 0 ? null : root.findViewById(id);
    }

    private static int dimen(Resources res, String pkg, String name) {
        try {
            int id = id(res, pkg, "dimen", name);
            return id == 0 ? 0 : res.getDimensionPixelSize(id);
        } catch (Throwable ignored) {
            return 0;
        }
    }
}
