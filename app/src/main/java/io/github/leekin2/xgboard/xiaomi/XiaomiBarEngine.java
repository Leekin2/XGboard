package io.github.leekin2.xgboard.xiaomi;

import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Resources;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.inputmethodservice.InputMethodService;
import android.os.Handler;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.ImageView;
import android.widget.ListView;
import android.widget.PopupWindow;
import android.widget.RelativeLayout;
import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.IntSupplier;

/**
 * Main pure-Java engine for the HyperOS bottom bar, Settings unlock, slot stabilization,
 * radial arc menu, and single-piece glass / panel color coordination.
 */
public final class XiaomiBarEngine {
    private static final String INJECTOR_CLASS = "android.inputmethodservice.InputMethodServiceInjector";
    private static final String MODULES_CLASS = "android.inputmethodservice.InputMethodModuleManager";
    private static final String SETTINGS_UTILS_CLASS = "com.android.settings.inputmethod.InputMethodFunctionSelectUtils";
    private static final String PHRASE_PKG = "com.miui.phrase";

    private static final int ICON_DARK_UNPRESSED = 0xE6FFFFFF;
    private static final int ICON_DARK_PRESSED = 0x80FFFFFF;
    private static final int ICON_LIGHT_UNPRESSED = 0xCC1C1E22;
    private static final int ICON_LIGHT_PRESSED = 0x7A1C1E22;

    private static final int[][] DEFAULT_ICON_STATES = {
            new int[]{-android.R.attr.state_pressed},
            new int[]{android.R.attr.state_pressed}
    };

    private static final int TAG_SHEET_HOOKED = 0x7A5A2101;
    private static final int TAG_CARD_CACHED = 0x7A5A2102;
    private static final int TAG_SHEET_LAST_COLOR = 0x7A5A2103;

    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());

    private static final Set<ClassLoader> HOOKED_LOADERS =
            Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));
    private static final WeakHashMap<Resources, ConcurrentHashMap<Integer, String>> VIEW_ID_NAMES =
            new WeakHashMap<>();

    private static volatile Boolean sHyperOsAvailable;
    private static volatile Boolean sPhraseInstalled;
    private static volatile ClassLoader sActivePhraseCl;
    private static volatile boolean sInSyncBar;

    private XiaomiBarEngine() { }

    // ---- Public Integration Entrypoints ----

    /**
     * Installs all framework, HyperOS bottom bar, slot-stability, arc-menu, color/glass
     * coordination, and clipboard hooks in the keyboard process.
     */
    public static void installKeyboard(
            XposedInterface xposed,
            boolean compactBar,
            boolean glassActive,
            boolean glassTheme,
            boolean barGlass,
            IntSupplier clipboardLimitSupplier) {
        if (xposed == null) return;
        XiaomiEngineConfig.ensureHiddenApi();
        XiaomiEngineConfig.configure(compactBar, glassActive, glassTheme, barGlass, clipboardLimitSupplier);

        ClassLoader fwCl = InputMethodService.class.getClassLoader();
        hookFrameworkInjector(xposed, fwCl);
        hookHideImeNavButtons(xposed, fwCl);
        hookModuleDexLoader(xposed, fwCl);
        XiaomiEngineConfig.info(xposed, "bar engine: framework & dex loader hooks ready");
    }

    /**
     * Installs Settings app hook keeping the enhanced keyboard bar configuration section unlocked.
     */
    public static void installSettings(XposedInterface xposed, ClassLoader settingsCl) {
        if (xposed == null || settingsCl == null) return;
        XiaomiEngineConfig.ensureHiddenApi();
        Class<?> utilsCls = XiaomiEngineConfig.findClass(SETTINGS_UTILS_CLASS, settingsCl);
        if (utilsCls == null) return;
        Method isFullScreen = XiaomiEngineConfig.findMethod(utilsCls, "isFullScreenDevice");
        for (Method m : XiaomiEngineConfig.findMethodsByName(utilsCls, "isMiuiImeBottomSupport")) {
            XiaomiEngineConfig.hook(xposed, m, chain -> {
                Object res = chain.proceed();
                if (Boolean.TRUE.equals(res) || !isPhrasePackageInstalled()) {
                    return res;
                }
                return isFullScreen != null ? isFullScreen.invoke(null) : Boolean.TRUE;
            });
        }
        XiaomiEngineConfig.info(xposed, "bar engine: settings unlocked");
    }

    /**
     * Updates live single-piece glass / theme state from the host UI or CompactBar and refreshes
     * bottom bar icons and transparency immediately on the main thread.
     */
    public static void notifyGlassState(boolean glassActive, boolean glassTheme, boolean isNight) {
        XiaomiEngineConfig.syncGlassState(glassActive, glassTheme, isNight);
        postSyncBarAppearance();
    }

    public static void notifyCompactBar(boolean compactBar) {
        XiaomiEngineConfig.setCompactBar(compactBar);
        postSyncBarAppearance();
    }

    public static void notifyBarGlass(boolean barGlass) {
        XiaomiEngineConfig.notifyBarGlass(barGlass);
        postSyncBarAppearance();
    }

    public static void notifyOpaquePopupCoveringBar(boolean covering) {
        XiaomiEngineConfig.setOpaquePopupCoveringBar(covering);
        postSyncBarAppearance();
    }

    /** Returns the active dark/light panel theme color (#202329 / #F3F5F8 or current bar color). */
    public static int getAuthoritativeBarColor() {
        return XiaomiEngineConfig.getEffectiveThemeColor();
    }

    /** Forces an immediate refresh of bar icon tint, transparency, and left/right slot hitboxes. */
    public static void refreshBarState() {
        ClassLoader cl = sActivePhraseCl;
        if (cl == null) return;
        runOnMain(() -> {
            XiaomiSlotActions.stabilizeSlots(cl);
            syncBarAppearance(cl);
        });
    }

    private static void postSyncBarAppearance() {
        ClassLoader cl = sActivePhraseCl;
        if (cl == null) return;
        runOnMain(() -> syncBarAppearance(cl));
    }

    private static void runOnMain(Runnable task) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            task.run();
        } else {
            MAIN_HANDLER.post(task);
        }
    }

    // ---- Framework Hooks ----

    private static void hookFrameworkInjector(XposedInterface xposed, ClassLoader fwCl) {
        Class<?> injector = XiaomiEngineConfig.findClass(INJECTOR_CLASS, fwCl);
        if (injector == null) return;

        for (Method m : XiaomiEngineConfig.findMethodsByName(injector, "isImeSupport")) {
            if (m.getReturnType() == boolean.class && Modifier.isStatic(m.getModifiers())) {
                XiaomiEngineConfig.hook(xposed, m, chain -> {
                    Context ctx = !chain.getArgs().isEmpty() && chain.getArg(0) instanceof Context c ? c : null;
                    if (isHyperOsBarAvailable(ctx)) return Boolean.TRUE;
                    return chain.proceed();
                });
            }
        }

        for (Method m : XiaomiEngineConfig.findMethodsByName(injector, "addMiuiBottomView")) {
            if (!Modifier.isStatic(m.getModifiers())) {
                XiaomiEngineConfig.hook(xposed, m, chain -> {
                    List<Object> args = chain.getArgs();
                    Context ctx = args.isEmpty() ? null
                            : (args.get(args.size() - 1) instanceof Context c ? c : null);
                    if (isHyperOsBarAvailable(ctx)) {
                        XiaomiEngineConfig.setStaticBoolean(injector, "sIsMiuiBottomSupport", true);
                    }
                    return chain.proceed();
                });
            }
        }

        for (Method m : XiaomiEngineConfig.findMethodsByName(injector, "customizeBottomViewColor")) {
            XiaomiEngineConfig.hook(xposed, m, chain -> handleCustomizeBottomViewColor(chain, sActivePhraseCl));
        }

        Class<?> switchListener = XiaomiEngineConfig.findClass(
                INJECTOR_CLASS + "$MiuiSwitchInputMethodListener", fwCl);
        if (switchListener != null) {
            for (Method m : XiaomiEngineConfig.findMethodsByName(switchListener, "deleteNotSupportIme")) {
                XiaomiEngineConfig.hook(xposed, m, chain -> null);
            }
        }
    }

    private static void hookHideImeNavButtons(XposedInterface xposed, ClassLoader fwCl) {
        Class<?> imsCls = XiaomiEngineConfig.findClass("android.inputmethodservice.InputMethodService", fwCl);
        if (imsCls == null) return;
        for (Method m : XiaomiEngineConfig.findMethodsByName(imsCls, "hideImeRenderGesturalNavButtons")) {
            XiaomiEngineConfig.hook(xposed, m, chain -> {
                Boolean available = sHyperOsAvailable;
                if (available == null && chain.getThisObject() instanceof Context ctx) {
                    available = isHyperOsBarAvailable(ctx);
                }
                if (Boolean.TRUE.equals(available)) {
                    return Boolean.TRUE;
                }
                return chain.proceed();
            });
        }
    }

    private static void hookModuleDexLoader(XposedInterface xposed, ClassLoader fwCl) {
        Class<?> modMgr = XiaomiEngineConfig.findClass(MODULES_CLASS, fwCl);
        if (modMgr == null) return;

        // Attach immediately if the HyperOS plugin DEX was already loaded before installKeyboard ran.
        tryAttachAlreadyLoadedPlugin(xposed, modMgr, fwCl);

        Method loadDex = XiaomiEngineConfig.findMethod(modMgr, "loadDex", ClassLoader.class, String.class);
        if (loadDex == null) return;

        XiaomiEngineConfig.hook(xposed, loadDex, chain -> {
            Object res = chain.proceed();
            if (res instanceof ClassLoader resCl) {
                onPluginClassLoaderReady(xposed, resCl);
            }
            if (!chain.getArgs().isEmpty() && chain.getArg(0) instanceof ClassLoader argCl) {
                onPluginClassLoaderReady(xposed, argCl);
            }
            return res;
        });
    }

    private static void tryAttachAlreadyLoadedPlugin(XposedInterface xposed, Class<?> modMgr, ClassLoader fwCl) {
        onPluginClassLoaderReady(xposed, fwCl);
        try {
            ClassLoader tccl = Thread.currentThread().getContextClassLoader();
            if (tccl != null && tccl != fwCl) {
                onPluginClassLoaderReady(xposed, tccl);
            }
        } catch (Throwable ignored) { }
        try {
            for (Field f : modMgr.getDeclaredFields()) {
                if (!Modifier.isStatic(f.getModifiers())) continue;
                f.setAccessible(true);
                Object v = f.get(null);
                if (v instanceof ClassLoader cl) {
                    onPluginClassLoaderReady(xposed, cl);
                } else if (v instanceof Map<?, ?> map) {
                    for (Object val : map.values()) {
                        if (val instanceof ClassLoader cl) {
                            onPluginClassLoaderReady(xposed, cl);
                        }
                    }
                }
            }
        } catch (Throwable ignored) { }
    }

    private static void onPluginClassLoaderReady(XposedInterface xposed, ClassLoader cl) {
        if (cl == null) return;
        // Verify InputMethodBottomManager actually lives in this ClassLoader BEFORE marking it hooked,
        // so unrelated module DEX loads never lock out future com.miui.phrase loads.
        Class<?> mgrCls = XiaomiEngineConfig.findClass("com.miui.inputmethod.InputMethodBottomManager", cl);
        if (mgrCls == null) return;
        ClassLoader ownerCl = mgrCls.getClassLoader();
        if (ownerCl == null) ownerCl = cl;
        if (!HOOKED_LOADERS.add(ownerCl)) return;

        sActivePhraseCl = ownerCl;
        XiaomiSlotActions.bindClassLoader(ownerCl);
        hookPluginClasses(xposed, ownerCl, mgrCls);
        XiaomiClipboardEngine.installKeyboard(xposed, ownerCl, null);
        XiaomiEngineConfig.info(xposed, "bar engine: plugin hooks attached");
    }

    // ---- Plugin ClassLoader Hooks (com.miui.inputmethod.*) ----

    private static void hookPluginClasses(XposedInterface xposed, ClassLoader cl, Class<?> mgrCls) {
        Class<?> utilCls = XiaomiEngineConfig.findClass("com.miui.inputmethod.InputMethodUtil", cl);
        Class<?> settingsPopupCls = XiaomiEngineConfig.findClass(
                "com.miui.inputmethod.InputMethodBottomIconSettingsView", cl);
        Class<?> longClickCls = XiaomiEngineConfig.findClass(
                "com.miui.inputmethod.SwitchFunctionLongClickListener", cl);
        Class<?> clipPopupCls = XiaomiEngineConfig.findClass(
                "com.miui.inputmethod.InputMethodClipboardPhrasePopupView", cl);
        Class<?> switchPopupCls = XiaomiEngineConfig.findClass(
                "com.miui.inputmethod.InputMethodSwitchPopupView", cl);

        // 1) Support checks & third-party IME enablement
        for (Method m : XiaomiEngineConfig.findMethodsByName(mgrCls, "isImeSupport")) {
            if (m.getReturnType() == boolean.class) {
                XiaomiEngineConfig.hook(xposed, m, chain -> Boolean.TRUE);
            }
        }
        for (Method m : XiaomiEngineConfig.findMethodsByName(mgrCls, "getSupportIme")) {
            XiaomiEngineConfig.hook(xposed, m, chain -> {
                Object helper = XiaomiEngineConfig.getStaticField(mgrCls, "sBottomViewHelper");
                Object immObj = XiaomiEngineConfig.getObjectField(helper, "mImm");
                if (immObj instanceof InputMethodManager imm) {
                    List<InputMethodInfo> enabled = imm.getEnabledInputMethodList();
                    if (enabled != null && !enabled.isEmpty()) {
                        return enabled;
                    }
                }
                return chain.proceed();
            });
        }
        for (Method m : XiaomiEngineConfig.findMethodsByName(mgrCls, "isXiaoAiEnable")) {
            if (m.getReturnType() == boolean.class) {
                XiaomiEngineConfig.hook(xposed, m, chain -> {
                    InputMethodService ims = XiaomiSlotActions.currentIms();
                    if (ims != null && !XiaomiGboardBridge.GBOARD_PKG.equals(ims.getPackageName())) {
                        return chain.proceed();
                    }
                    return ims != null ? Boolean.FALSE : chain.proceed();
                });
            }
        }
        Class<?> switchListener = XiaomiEngineConfig.findClass(
                "com.miui.inputmethod.InputMethodBottomManager$MiuiSwitchInputMethodListener", cl);
        if (switchListener != null) {
            for (Method m : XiaomiEngineConfig.findMethodsByName(switchListener, "deleteNotSupportIme")) {
                XiaomiEngineConfig.hook(xposed, m, chain -> null);
            }
        }

        // 2) Lifecycle: pre-init function titles, restore custom slots, stabilize slots, sync glass/tint
        for (Method m : XiaomiEngineConfig.findMethodsByName(mgrCls, "addMiuiBottomViewInner")) {
            XiaomiEngineConfig.hook(xposed, m, chain -> {
                Context ctx = !chain.getArgs().isEmpty() && chain.getArg(0) instanceof Context c ? c : null;
                ensureUtilInitialized(utilCls, ctx);
                Object res = chain.proceed();
                XiaomiSlotActions.refreshCustomSlots(ctx, cl);
                XiaomiSlotActions.stabilizeSlots(cl);
                syncBarAppearance(cl);
                return res;
            });
        }
        for (Method m : XiaomiEngineConfig.findMethodsByName(mgrCls, "onWindowShown")) {
            XiaomiEngineConfig.hook(xposed, m, chain -> {
                Object res = chain.proceed();
                Object clipWin = XiaomiEngineConfig.getStaticField(mgrCls, "sClipboardWindow");
                if (!(clipWin instanceof PopupWindow pw) || !pw.isShowing()) {
                    XiaomiGlassHelper.restoreAllHiddenKeyboards();
                }
                XiaomiSlotActions.refreshCustomSlots(resolveContext(mgrCls), cl);
                XiaomiSlotActions.stabilizeSlots(cl);
                syncBarAppearance(cl);
                return res;
            });
        }
        for (Method m : XiaomiEngineConfig.findMethodsByName(mgrCls, "onWindowHidden")) {
            XiaomiEngineConfig.hook(xposed, m, chain -> {
                XiaomiArcMenu.dismissImmediate();
                XiaomiGlassHelper.restoreAllHiddenKeyboards();
                XiaomiEngineConfig.setOpaquePopupCoveringBar(false);
                return chain.proceed();
            });
        }
        for (Method m : XiaomiEngineConfig.findMethodsByName(mgrCls, "setFunctionChanged")) {
            XiaomiEngineConfig.hook(xposed, m, chain -> {
                Object res = chain.proceed();
                if (!chain.getArgs().isEmpty() && chain.getArg(0) instanceof Context ctx) {
                    XiaomiSlotActions.afterFunctionChanged(ctx);
                } else {
                    XiaomiSlotActions.refreshCustomSlots(resolveContext(mgrCls), cl);
                    XiaomiSlotActions.stabilizeSlots(cl);
                }
                syncBarAppearance(cl);
                return res;
            });
        }

        // 3) Voice input & Gboard language switch
        for (Method m : XiaomiEngineConfig.findMethodsByName(mgrCls, "voiceInput")) {
            XiaomiEngineConfig.hook(xposed, m, chain -> {
                if (XiaomiSlotActions.thirdPartyVoice()) return null;
                return chain.proceed();
            });
        }
        Class<?> voiceListener = XiaomiEngineConfig.findClass(
                "com.miui.inputmethod.InputMethodBottomManager$MiuiVoiceInputListener", cl);
        if (voiceListener != null) {
            for (Method m : XiaomiEngineConfig.findMethodsByName(voiceListener, "onClick")) {
                XiaomiEngineConfig.hook(xposed, m, chain -> {
                    if (XiaomiSlotActions.thirdPartyVoice()) return null;
                    return chain.proceed();
                });
            }
        }
        for (Method m : XiaomiEngineConfig.findMethodsByName(mgrCls, "switchKeyboardLanguage")) {
            XiaomiEngineConfig.hook(xposed, m, chain -> {
                if (XiaomiSlotActions.thirdPartyLanguage()) return null;
                return chain.proceed();
            });
        }
        Class<?> langListener = XiaomiEngineConfig.findClass(
                "com.miui.inputmethod.InputMethodBottomManager$MiuiSwitchKeyboardLanguageListener", cl);
        if (langListener != null) {
            for (Method m : XiaomiEngineConfig.findMethodsByName(langListener, "onClick")) {
                XiaomiEngineConfig.hook(xposed, m, chain -> {
                    if (XiaomiSlotActions.thirdPartyLanguage()) return null;
                    return chain.proceed();
                });
            }
        }

        // 4) Bottom margin guard (touchableRegion expansion is owned solely by CompactBar)
        for (Method m : XiaomiEngineConfig.findMethodsByName(mgrCls, "setMiuiBottomMargin")) {
            XiaomiEngineConfig.hook(xposed, m, chain -> {
                Context ctx = !chain.getArgs().isEmpty() && chain.getArg(0) instanceof Context c ? c : null;
                if (XiaomiSlotActions.handleSetBottomMargin(ctx, cl)) {
                    return null;
                }
                return chain.proceed();
            });
        }

        // 5) Long-press arc menu + shared listener press-state reset
        if (longClickCls != null) {
            for (Method m : XiaomiEngineConfig.findMethodsByName(longClickCls, "onLongClick")) {
                XiaomiEngineConfig.hook(xposed, m, chain -> {
                    if (!chain.getArgs().isEmpty() && chain.getArg(0) instanceof View v) {
                        ensureUtilInitialized(utilCls, v.getContext());
                        if (XiaomiArcMenu.onLongClick(v, cl)) {
                            return Boolean.TRUE;
                        }
                    }
                    return chain.proceed();
                });
            }
            for (Method m : XiaomiEngineConfig.findMethodsByName(longClickCls, "onTouch")) {
                XiaomiEngineConfig.hook(xposed, m, chain -> {
                    if (chain.getArgs().size() >= 2
                            && chain.getArg(0) instanceof View v
                            && chain.getArg(1) instanceof MotionEvent ev) {
                        XiaomiSlotActions.resetListenerOnTouch(chain.getThisObject(), ev);
                        if (XiaomiArcMenu.onTouch(v, ev)) {
                            int action = ev.getActionMasked();
                            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                                v.setPressed(false);
                                XiaomiSlotActions.resetListenerOnTouch(chain.getThisObject(), ev);
                                return Boolean.FALSE;
                            }
                            return Boolean.TRUE;
                        }
                    }
                    return chain.proceed();
                });
            }
        }

        // 6) Functions list + 4-column grid picker
        if (utilCls != null) {
            for (Method m : XiaomiEngineConfig.findMethodsByName(utilCls, "initBottomFunctionRes")) {
                XiaomiEngineConfig.hook(xposed, m, chain -> {
                    Object res = chain.proceed();
                    if (!chain.getArgs().isEmpty() && chain.getArg(0) instanceof Context ctx) {
                        XiaomiSlotActions.extendFunctionList(ctx);
                    }
                    return res;
                });
            }
            for (Method m : XiaomiEngineConfig.findMethodsByName(utilCls, "getLeftBottomSelectValue")) {
                XiaomiEngineConfig.hook(xposed, m, chain -> {
                    Object res = chain.proceed();
                    return res instanceof String s ? XiaomiSlotActions.filterLeft(s) : res;
                });
            }
            for (Method m : XiaomiEngineConfig.findMethodsByName(utilCls, "getRightBottomSelectValue")) {
                XiaomiEngineConfig.hook(xposed, m, chain -> {
                    Object res = chain.proceed();
                    return res instanceof String s ? XiaomiSlotActions.filterRight(s) : res;
                });
            }
        }
        if (settingsPopupCls != null) {
            for (Method m : XiaomiEngineConfig.findMethodsByName(settingsPopupCls, "initPopupWindow")) {
                XiaomiEngineConfig.hook(xposed, m, chain -> {
                    Object res = chain.proceed();
                    if (chain.getThisObject() instanceof PopupWindow pw) {
                        ListView lv = findFirstListView(pw.getContentView());
                        if (lv != null) {
                            XiaomiSlotActions.fitFunctionList(lv, pw);
                            if (XiaomiGlassHelper.isGlassModeOn() && lv.getParent() instanceof View inside) {
                                XiaomiGlassHelper.applyFloatingPopupGlass(
                                        pw, inside, isActiveDarkMode(inside.getContext()), 22.0f);
                            }
                        }
                    }
                    return res;
                });
            }
        }

        // 7) Bar color / single-piece glass protection (incl. white-toast pixel-sampling guard) + popups
        hookColorAndPopups(xposed, cl, mgrCls, clipPopupCls, switchPopupCls);
    }

    private static Object handleCustomizeBottomViewColor(
            XposedInterface.Chain chain, ClassLoader cl) throws Throwable {
        if (XiaomiEngineConfig.shouldKeepBarTransparent()) {
            if (cl != null) {
                syncBarAppearance(cl);
            }
            return null;
        }
        Class<?> mgrCls = cl != null
                ? XiaomiEngineConfig.findClass("com.miui.inputmethod.InputMethodBottomManager", cl) : null;
        boolean dark = resolveDarkMode(mgrCls);
        List<Object> args = chain.getArgs();
        if (args != null && !args.isEmpty()) {
            boolean needsPatch = false;
            for (Object a : args) {
                if (a instanceof Integer i && isArgbColor(i) && isMismatchedBarColor(i, dark)) {
                    needsPatch = true;
                    break;
                }
            }
            if (needsPatch) {
                int panelColor = XiaomiEngineConfig.getEffectiveThemeColor(resolveContext(mgrCls)) | 0xFF000000;
                int unpressed = dark ? ICON_DARK_UNPRESSED : ICON_LIGHT_UNPRESSED;
                int pressed = dark ? ICON_DARK_PRESSED : ICON_LIGHT_PRESSED;
                Object[] patched = args.toArray();
                if (patched.length >= 4 && patched[0] instanceof Boolean) {
                    patched[0] = Boolean.TRUE;
                    patched[1] = panelColor;
                    patched[2] = unpressed;
                    patched[3] = pressed;
                    syncPhraseThemeFollow(mgrCls, dark);
                    return chain.proceed(patched);
                }
                for (int idx = 0; idx < patched.length; idx++) {
                    if (patched[idx] instanceof Integer i && isArgbColor(i) && isMismatchedBarColor(i, dark)) {
                        patched[idx] = panelColor;
                    }
                }
                syncPhraseThemeFollow(mgrCls, dark);
                Object res = chain.proceed(patched);
                if (cl != null) applyAuthoritativeIcons(cl, mgrCls, dark);
                return res;
            }
        }
        return chain.proceed();
    }

    private static void hookColorAndPopups(
            XposedInterface xposed,
            ClassLoader cl,
            Class<?> mgrCls,
            Class<?> clipPopupCls,
            Class<?> switchPopupCls) {
        for (Method m : XiaomiEngineConfig.findMethodsByName(mgrCls, "setBottomColor")) {
            XiaomiEngineConfig.hook(xposed, m, chain -> {
                boolean dark = resolveDarkMode(mgrCls);
                if (XiaomiEngineConfig.shouldKeepBarTransparent()) {
                    applyTransparentGlassBarColors(cl);
                    return null;
                }

                List<Object> args = chain.getArgs();
                if (args.size() < 4) {
                    // Guard 1..3-arg overloads against sampled white/vivid toast colors.
                    boolean bad = false;
                    Object[] patched = args.toArray();
                    int panelColor = XiaomiEngineConfig.getEffectiveThemeColor(resolveContext(mgrCls)) | 0xFF000000;
                    for (int i = 0; i < patched.length; i++) {
                        if (patched[i] instanceof Integer c && isArgbColor(c) && isMismatchedBarColor(c, dark)) {
                            patched[i] = panelColor;
                            bad = true;
                        }
                    }
                    syncPhraseThemeFollow(mgrCls, dark);
                    if (bad) {
                        Object res = chain.proceed(patched);
                        applyAuthoritativeIcons(cl, mgrCls, dark);
                        return res;
                    }
                    return chain.proceed();
                }

                int bg = args.get(1) instanceof Integer i ? i : 0;
                int unpressed = args.get(2) instanceof Integer i ? i : 0;
                int pressed = args.get(3) instanceof Integer i ? i : 0;

                boolean bgMismatched = bg != 0 && isMismatchedBarColor(bg, dark);
                boolean iconsMismatched = unpressed != 0 && (XiaomiEngineConfig.isDarkColor(unpressed) == dark);

                if (bg != 0 && !bgMismatched && !XiaomiEngineConfig.isGlassTheme()) {
                    XiaomiEngineConfig.setActivePanelColor(bg);
                }

                if (XiaomiEngineConfig.isOpaquePopupCoveringBar()
                        || bgMismatched
                        || iconsMismatched
                        || XiaomiEngineConfig.isGlassTheme()) {
                    int panelColor = XiaomiEngineConfig.getEffectiveThemeColor(resolveContext(mgrCls)) | 0xFF000000;
                    Object[] patched = args.toArray();
                    patched[0] = Boolean.TRUE;
                    patched[1] = panelColor;
                    patched[2] = dark ? ICON_DARK_UNPRESSED : ICON_LIGHT_UNPRESSED;
                    patched[3] = dark ? ICON_DARK_PRESSED : ICON_LIGHT_PRESSED;
                    syncPhraseThemeFollow(mgrCls, dark);
                    return chain.proceed(patched);
                }

                syncPhraseThemeFollow(mgrCls, dark);
                return chain.proceed();
            });
        }

        for (Method m : XiaomiEngineConfig.findMethodsByName(mgrCls, "customizeBottomViewColor")) {
            XiaomiEngineConfig.hook(xposed, m, chain -> handleCustomizeBottomViewColor(chain, cl));
        }

        for (Method m : XiaomiEngineConfig.findMethodsByName(mgrCls, "setMiuiPhraseThemeFollowInputMethod")) {
            XiaomiEngineConfig.hook(xposed, m, chain -> {
                if (!chain.getArgs().isEmpty()) {
                    Object[] patched = chain.getArgs().toArray();
                    patched[0] = resolveDarkMode(mgrCls) ? 2 : 1;
                    return chain.proceed(patched);
                }
                return chain.proceed();
            });
        }

        for (Method m : XiaomiEngineConfig.findMethodsByName(mgrCls, "createPhraseFollowThemeContext")) {
            XiaomiEngineConfig.hook(xposed, m, chain -> {
                syncPhraseThemeFollow(mgrCls, resolveDarkMode(mgrCls));
                return chain.proceed();
            });
        }

        String[] popupOpeners = {"clickBottomIconSetting", "clickSwitchIme", "showClipBoard"};
        for (String opener : popupOpeners) {
            for (Method m : XiaomiEngineConfig.findMethodsByName(mgrCls, opener)) {
                XiaomiEngineConfig.hook(xposed, m, chain -> {
                    syncPhraseThemeFollow(mgrCls, resolveDarkMode(mgrCls));
                    return chain.proceed();
                });
            }
        }

        if (clipPopupCls != null) {
            for (Method m : XiaomiEngineConfig.findMethodsByName(clipPopupCls, "initPopupWindow")) {
                XiaomiEngineConfig.hook(xposed, m, chain -> {
                    Object res = chain.proceed();
                    onPopupShown(chain.getThisObject(), cl);
                    return res;
                });
            }
            for (Method m : XiaomiEngineConfig.findMethodsByName(clipPopupCls, "setPhraseBackgroundDarkTheme")) {
                XiaomiEngineConfig.hook(xposed, m, chain -> {
                    Object res;
                    if (!chain.getArgs().isEmpty()) {
                        Object[] patched = chain.getArgs().toArray();
                        patched[0] = resolveDarkMode(mgrCls) ? 2 : 1;
                        res = chain.proceed(patched);
                    } else {
                        res = chain.proceed();
                    }
                    if (XiaomiGlassHelper.isGlassModeOn()) {
                        View surface = extractPopupSurface(chain.getThisObject());
                        if (surface != null) {
                            XiaomiGlassHelper.applyClipboardPopupGlass(
                                    chain.getThisObject(), surface, isActiveDarkMode(surface.getContext()), cl);
                        }
                    } else {
                        applySheetTint(chain.getThisObject());
                    }
                    return res;
                });
            }
            for (Method m : XiaomiEngineConfig.findMethodsByName(clipPopupCls, "dismiss")) {
                XiaomiEngineConfig.hook(xposed, m, chain -> {
                    Object res = chain.proceed();
                    XiaomiGlassHelper.restoreKeyboardForPopup(chain.getThisObject());
                    XiaomiEngineConfig.setOpaquePopupCoveringBar(false);
                    syncBarAppearance(cl);
                    return res;
                });
            }
        }

        if (switchPopupCls != null) {
            for (Method m : XiaomiEngineConfig.findMethodsByName(switchPopupCls, "initPopupWindow")) {
                XiaomiEngineConfig.hook(xposed, m, chain -> {
                    Object res = chain.proceed();
                    styleSwitchPopup(chain.getThisObject());
                    return res;
                });
            }
            for (Method m : XiaomiEngineConfig.findMethodsByName(switchPopupCls, "dismiss")) {
                XiaomiEngineConfig.hook(xposed, m, chain -> {
                    Object res = chain.proceed();
                    XiaomiGlassHelper.restoreKeyboardForPopup(chain.getThisObject());
                    XiaomiEngineConfig.setOpaquePopupCoveringBar(false);
                    syncBarAppearance(cl);
                    return res;
                });
            }
        }
    }

    private static boolean isArgbColor(int value) {
        return (value >>> 24) >= 0x80;
    }

    private static boolean isMismatchedBarColor(int color, boolean dark) {
        if (XiaomiEngineConfig.isDarkColor(color) != dark) {
            return true;
        }
        return (XiaomiEngineConfig.isGlassActive() || XiaomiEngineConfig.isGlassTheme())
                && XiaomiEngineConfig.isVividColor(color);
    }

    private static void onPopupShown(Object popup, ClassLoader cl) {
        boolean glassOn = XiaomiGlassHelper.isGlassModeOn();
        XiaomiEngineConfig.setOpaquePopupCoveringBar(!glassOn);
        syncBarAppearance(cl);
        if (glassOn) {
            XiaomiGlassHelper.hideKeyboardForPopup(popup, cl);
            View surface = extractPopupSurface(popup);
            if (surface != null) {
                XiaomiGlassHelper.applyClipboardPopupGlass(
                        popup, surface, isActiveDarkMode(surface.getContext()), cl);
            }
        } else {
            applySheetTint(popup);
        }
    }

    private static void syncBarAppearance(ClassLoader cl) {
        if (sInSyncBar || cl == null) return;
        Class<?> mgrCls = XiaomiEngineConfig.findClass("com.miui.inputmethod.InputMethodBottomManager", cl);
        if (mgrCls == null) return;
        sInSyncBar = true;
        try {
            if (XiaomiEngineConfig.shouldKeepBarTransparent()) {
                applyTransparentGlassBarColors(cl);
                return;
            }
            boolean dark = resolveDarkMode(mgrCls);
            int color = XiaomiEngineConfig.getEffectiveThemeColor(resolveContext(mgrCls)) | 0xFF000000;
            int unpressed = dark ? ICON_DARK_UNPRESSED : ICON_LIGHT_UNPRESSED;
            int pressed = dark ? ICON_DARK_PRESSED : ICON_LIGHT_PRESSED;
            Object bottom = XiaomiEngineConfig.getStaticField(mgrCls, "sBottomView");
            if (bottom instanceof RelativeLayout rl && rl.isAttachedToWindow()) {
                rl.post(() -> {
                    if (!rl.isAttachedToWindow() || XiaomiEngineConfig.shouldKeepBarTransparent()) return;
                    XiaomiEngineConfig.callStaticMethod(mgrCls, "setBottomColor", true, color, unpressed, pressed);
                });
            }
        } finally {
            sInSyncBar = false;
        }
    }

    private static void applyTransparentGlassBarColors(ClassLoader cl) {
        Class<?> mgrCls = XiaomiEngineConfig.findClass("com.miui.inputmethod.InputMethodBottomManager", cl);
        if (mgrCls == null) return;
        boolean dark = resolveDarkMode(mgrCls);
        int targetUnpressed = dark ? ICON_DARK_UNPRESSED : ICON_LIGHT_UNPRESSED;
        int targetPressed = dark ? ICON_DARK_PRESSED : ICON_LIGHT_PRESSED;

        Object bottomObj = XiaomiEngineConfig.getStaticField(mgrCls, "sBottomView");
        if (bottomObj instanceof RelativeLayout rl) {
            Drawable existing = rl.getBackground();
            // Never clear CompactBar's MiGlassBarMarker / GlassLayer / PanelColor drawables;
            // only clear stock plain ColorDrawable instances painted by HyperOS pixel sampling.
            if (existing != null && existing.getClass() == ColorDrawable.class) {
                rl.setBackground(null);
            }
        }

        int themeColor = dark ? XiaomiEngineConfig.THEME_DARK_COLOR : XiaomiEngineConfig.THEME_LIGHT_COLOR;
        XiaomiEngineConfig.setStaticInt(mgrCls, "currentBottomViewColor", Color.TRANSPARENT);
        XiaomiEngineConfig.setStaticInt(mgrCls, "sDefBottomViewColor", Color.TRANSPARENT);
        XiaomiEngineConfig.setStaticInt(mgrCls, "sPhrasePanelBottomViewColorBackup", themeColor);
        XiaomiEngineConfig.setStaticInt(mgrCls, "sDefIconColorUnpressed", targetUnpressed);
        XiaomiEngineConfig.setStaticInt(mgrCls, "sDefIconColorPressed", targetPressed);

        applyAuthoritativeIcons(cl, mgrCls, dark);
        syncPhraseThemeFollow(mgrCls, dark);
    }

    private static void applyAuthoritativeIcons(ClassLoader cl, Class<?> mgrCls, boolean dark) {
        if (mgrCls == null) return;
        int targetUnpressed = dark ? ICON_DARK_UNPRESSED : ICON_LIGHT_UNPRESSED;
        int targetPressed = dark ? ICON_DARK_PRESSED : ICON_LIGHT_PRESSED;
        Object statesObj = XiaomiEngineConfig.getStaticField(mgrCls, "sBottomIconStates");
        int[][] states = statesObj instanceof int[][] s && s.length == 2 ? s : DEFAULT_ICON_STATES;
        ColorStateList tint = new ColorStateList(states, new int[]{targetUnpressed, targetPressed});
        Object leftBtn = XiaomiEngineConfig.getStaticField(mgrCls, "sLeftButton");
        Object rightBtn = XiaomiEngineConfig.getStaticField(mgrCls, "sRightButton");
        if (leftBtn instanceof ImageView lv) lv.setBackgroundTintList(tint);
        if (rightBtn instanceof ImageView rv) rv.setBackgroundTintList(tint);
    }

    private static void syncPhraseThemeFollow(Class<?> mgrCls, boolean dark) {
        if (mgrCls == null) return;
        // HyperOS InputMethodBottomManager: 2 = UI_MODE_NIGHT_YES (dark), 1 = UI_MODE_NIGHT_NO (light)
        int follow = dark ? 2 : 1;
        XiaomiEngineConfig.setStaticInt(mgrCls, "miuiPhraseFollowType", follow);
    }

    private static Context resolveContext(Class<?> mgrCls) {
        InputMethodService ims = XiaomiSlotActions.currentIms();
        if (ims != null) return ims;
        Object ctxObj = mgrCls != null ? XiaomiEngineConfig.getStaticField(mgrCls, "mContext") : null;
        return ctxObj instanceof Context c ? c : null;
    }

    static boolean isActiveDarkMode(Context fallbackContext) {
        Boolean detected = XiaomiHyperMaterial.getDetectedDarkMode();
        if (detected != null) {
            return detected;
        }
        if (XiaomiEngineConfig.hasExplicitNightMode()) {
            return XiaomiEngineConfig.isNightMode();
        }
        InputMethodService ims = XiaomiSlotActions.currentIms();
        if (ims != null) {
            return XiaomiEngineConfig.isNightMode(ims);
        }
        return XiaomiEngineConfig.isNightMode(fallbackContext);
    }

    private static boolean resolveDarkMode(Class<?> mgrCls) {
        Object bottomObj = mgrCls != null ? XiaomiEngineConfig.getStaticField(mgrCls, "sBottomView") : null;
        Boolean detected = bottomObj instanceof View bv
                ? XiaomiHyperMaterial.getDetectedDarkMode(bv)
                : XiaomiHyperMaterial.getDetectedDarkMode();
        if (detected != null) {
            return detected;
        }
        if (XiaomiEngineConfig.hasExplicitNightMode()) {
            return XiaomiEngineConfig.isNightMode();
        }
        InputMethodService ims = XiaomiSlotActions.currentIms();
        if (ims != null) {
            return XiaomiEngineConfig.isNightMode(ims);
        }
        Object ctxObj = mgrCls != null ? XiaomiEngineConfig.getStaticField(mgrCls, "mContext") : null;
        if (ctxObj instanceof Context ctx) {
            return XiaomiEngineConfig.isNightMode(ctx);
        }
        return XiaomiEngineConfig.isNightMode(null);
    }

    // ---- Popup Sheet Tinting & Glass Styling ----

    private static int effectiveThemeColor(Context ctx) {
        return XiaomiEngineConfig.getEffectiveThemeColor(ctx);
    }

    private static void applySheetTint(Object popup) {
        if (popup == null) return;
        try {
            View surface = extractPopupSurface(popup);
            if (surface == null) return;

            applySheetTintNow(surface);

            if (surface.getTag(TAG_SHEET_HOOKED) == null) {
                surface.setTag(TAG_SHEET_HOOKED, Boolean.TRUE);
                surface.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
                    if ((r - l) != (or - ol) || (b - t) != (ob - ot)) {
                        applySheetTintNow(v);
                    }
                });
                surface.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                    @Override
                    public void onViewAttachedToWindow(View v) {
                        v.post(() -> applySheetTintNow(v));
                    }

                    @Override
                    public void onViewDetachedFromWindow(View v) { }
                });
            }
        } catch (Throwable ignored) { }
    }

    private static void applySheetTintNow(View surface) {
        if (surface == null) return;
        int color = effectiveThemeColor(surface.getContext()) | 0xFF000000;
        boolean translucent = XiaomiEngineConfig.isBarGlass() && XiaomiEngineConfig.isGlassActive();
        int sheetBg = translucent ? ((color & 0x00FFFFFF) | 0xDE000000) : color;

        ColorStateList existingTint = surface.getBackgroundTintList();
        if (existingTint == null || existingTint.getDefaultColor() != sheetBg) {
            surface.setBackgroundTintList(ColorStateList.valueOf(sheetBg));
        }
        Object prevTag = surface.getTag(TAG_SHEET_LAST_COLOR);
        int cardColor = computeCardColor(color);
        if (!(prevTag instanceof Integer prev) || prev != cardColor) {
            surface.setTag(TAG_SHEET_LAST_COLOR, cardColor);
        }
        tintSheetCards(surface, cardColor, 0);
    }

    private static void styleSwitchPopup(Object popup) {
        if (!(popup instanceof PopupWindow pw)) return;
        View content = pw.getContentView();
        if (content == null) return;
        try {
            boolean dark = isActiveDarkMode(content.getContext());
            if (XiaomiGlassHelper.isGlassModeOn()) {
                XiaomiGlassHelper.applyFloatingPopupGlass(pw, content, dark, 22.0f);
            } else {
                int base = effectiveThemeColor(content.getContext()) | 0xFF000000;
                content.setBackgroundTintList(ColorStateList.valueOf(base));
            }
        } catch (Throwable ignored) { }
    }

    private static View extractPopupSurface(Object popup) {
        Object inside = XiaomiEngineConfig.getObjectField(popup, "insideView");
        if (inside instanceof View v) return v;
        if (popup instanceof PopupWindow pw) return pw.getContentView();
        return null;
    }

    private static int computeCardColor(int panelColor) {
        float mix = XiaomiEngineConfig.isDarkColor(panelColor) ? 0.12f : 0.55f;
        int r = (panelColor >> 16) & 255;
        int g = (panelColor >> 8) & 255;
        int b = panelColor & 255;
        int nr = r + Math.round((255 - r) * mix);
        int ng = g + Math.round((255 - g) * mix);
        int nb = b + Math.round((255 - b) * mix);
        return 0xFF000000 | (nr << 16) | (ng << 8) | nb;
    }

    private static void tintSheetCards(View view, int cardColor, int depth) {
        if (view == null || depth > 12) return;
        String entryName;
        if (view.getBackground() != null && view.getId() > 0
                && (entryName = viewEntryName(view)) != null
                && entryName.endsWith("item_layout")) {
            applyCardDrawable(view, cardColor);
        }
        if (view instanceof ViewGroup vg) {
            for (int i = 0; i < vg.getChildCount(); i++) {
                tintSheetCards(vg.getChildAt(i), cardColor, depth + 1);
            }
        }
    }

    private static void applyCardDrawable(View view, int cardColor) {
        Object tag = view.getTag(TAG_CARD_CACHED);
        Drawable currentBg = view.getBackground();
        if (tag instanceof Object[] cached && cached[0] == currentBg) {
            GradientDrawable gd = (GradientDrawable) cached[1];
            if ((int) cached[2] != cardColor) {
                gd.setColor(cardColor);
                cached[2] = cardColor;
            }
            return;
        }
        float radius = extractCornerRadius(currentBg, view);
        GradientDrawable fill = new GradientDrawable();
        fill.setCornerRadius(radius);
        fill.setColor(cardColor);
        GradientDrawable mask = new GradientDrawable();
        mask.setCornerRadius(radius);
        mask.setColor(Color.WHITE);
        RippleDrawable ripple = new RippleDrawable(
                ColorStateList.valueOf(XiaomiEngineConfig.isDarkColor(cardColor) ? 0x34FFFFFF : 0x1F000000),
                fill, mask);
        view.setBackgroundTintList(null);
        view.setBackground(ripple);
        view.setTag(TAG_CARD_CACHED, new Object[]{ripple, fill, cardColor});
    }

    private static float extractCornerRadius(Drawable d, View view) {
        if (d != null) {
            try {
                Drawable cur = d.getCurrent();
                if (cur instanceof GradientDrawable gd) {
                    float r = gd.getCornerRadius();
                    if (r > 0.0f) return r;
                    float[] radii = gd.getCornerRadii();
                    if (radii != null && radii.length > 0 && radii[0] > 0.0f) {
                        return radii[0];
                    }
                }
            } catch (Throwable ignored) { }
        }
        return view.getResources().getDisplayMetrics().density * 16.0f;
    }

    private static String viewEntryName(View view) {
        int id = view.getId();
        if (id <= 0) return null;
        Resources res = view.getResources();
        if (res == null) return null;
        ConcurrentHashMap<Integer, String> map;
        synchronized (VIEW_ID_NAMES) {
            map = VIEW_ID_NAMES.computeIfAbsent(res, k -> new ConcurrentHashMap<>());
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

    // ---- Support & Utility Helpers ----

    private static void ensureUtilInitialized(Class<?> utilCls, Context ctx) {
        if (utilCls == null || ctx == null) return;
        Object titles = XiaomiEngineConfig.getStaticField(utilCls, "sFunctionTitleList");
        if (!(titles instanceof List<?> list) || list.isEmpty()) {
            try {
                XiaomiEngineConfig.callStaticMethod(utilCls, "initBottomFunctionRes", ctx);
            } catch (Throwable ignored) { }
        }
        Object values = XiaomiEngineConfig.getStaticField(utilCls, "sBottomValueList");
        if (values instanceof List<?> vList && !vList.contains("kashi_undo")) {
            XiaomiSlotActions.extendFunctionList(ctx);
        }
    }

    private static ListView findFirstListView(View v) {
        if (v instanceof ListView lv) return lv;
        if (v instanceof ViewGroup vg) {
            for (int i = 0; i < vg.getChildCount(); i++) {
                ListView found = findFirstListView(vg.getChildAt(i));
                if (found != null) return found;
            }
        }
        return null;
    }

    private static synchronized boolean isHyperOsBarAvailable(Context ctx) {
        if (sHyperOsAvailable != null) return sHyperOsAvailable;
        XiaomiEngineConfig.ensureHiddenApi();
        boolean available = false;
        try {
            Class<?> injector = Class.forName(INJECTOR_CLASS);
            boolean hasMethod = false;
            for (Method m : injector.getDeclaredMethods()) {
                if ("addMiuiBottomView".equals(m.getName())) {
                    hasMethod = true;
                    break;
                }
            }
            if (hasMethod && ctx != null) {
                Method getApkPath = XiaomiEngineConfig.findMethod(
                        Class.forName(MODULES_CLASS), "getApkPath", Context.class, String.class);
                if (getApkPath != null && getApkPath.invoke(null, ctx, PHRASE_PKG) != null) {
                    available = true;
                }
            }
        } catch (Throwable ignored) { }
        if (ctx != null) {
            sHyperOsAvailable = available;
        }
        return available;
    }

    private static boolean isPhrasePackageInstalled() {
        Boolean cached = sPhraseInstalled;
        if (cached != null) return cached;
        XiaomiEngineConfig.ensureHiddenApi();
        try {
            Object app = Class.forName("android.app.ActivityThread").getMethod("currentApplication").invoke(null);
            if (app instanceof Context ctx) {
                boolean installed;
                try {
                    ctx.getPackageManager().getPackageInfo(PHRASE_PKG, 0);
                    installed = true;
                } catch (Throwable ignored) {
                    installed = false;
                }
                sPhraseInstalled = installed;
                return installed;
            }
        } catch (Throwable ignored) { }
        return false;
    }
}
