package io.github.leekin2.xgboard;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;
import android.widget.TextView;
import java.io.File;
import java.lang.ref.WeakReference;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Adds cancel and pause/resume controls to Gboard's Rambler voice bar (both the header toolbar
 * and the minimized bar). Targets are resolved via DexKit by stable strings and structural shape,
 * cached per Gboard APK, and all UI mutations run on the main thread.
 */
final class VoiceBar {
    private static final String EXTERNAL_PAUSE_CLASS =
            "dev.abotmaker.ramblerenhancements.RamblerPauseButton";
    private static final String WIDGET_SOFT_KEYBOARD_VIEW =
            "com.google.android.libraries.inputmethod.companionwidget.widget.WidgetSoftKeyboardView";
    private static final String HEADER_TAG = ".keyboard-header-area";
    private static final String KEY_POWER = "key_pos_header_power_key";
    private static final String KEY_MENU = "key_pos_header_access_points_menu";
    private static final String CACHE_REL_PATH = "files/xgboard_voice_bar";

    private static final long PAUSE_SAFETY_MS = 1500L;
    private static final long RESUME_DELAY_MS = 150L;
    private static final long RESUME_TIMEOUT_MS = 8000L;

    private static final Set<String> REQUIRED_STATES = Set.of(
            "IDLING", "WAITING", "LISTENING", "PROCESSING",
            "RETRYING", "POST_SESSION_NOTICE", "ERROR");

    interface BridgeOpener {
        Object open() throws Exception;
    }

    private enum BarState {
        IDLING, WAITING, LISTENING, PROCESSING, RETRYING, POST_SESSION_NOTICE, ERROR
    }

    private static final class BarTarget {
        final Class<?> barClass;
        final Field rootField;
        final Field cancelField;
        final Field stateField;
        final BarState[] stateByOrdinal;
        final Field[] viewFields;
        final List<Method> lifecycleMethods;

        BarTarget(Class<?> barClass, Field rootField, Field cancelField, Field stateField,
                BarState[] stateByOrdinal, Field[] viewFields, List<Method> lifecycleMethods) {
            this.barClass = barClass;
            this.rootField = rootField;
            this.cancelField = cancelField;
            this.stateField = stateField;
            this.stateByOrdinal = stateByOrdinal;
            this.viewFields = viewFields;
            this.lifecycleMethods = lifecycleMethods;
        }
    }

    private static final class ResolvedTarget {
        final BarTarget bar;
        final Class<?> extClass;
        final Method toggleMethod;

        ResolvedTarget(BarTarget bar, Class<?> extClass, Method toggleMethod) {
            this.bar = bar;
            this.extClass = extClass;
            this.toggleMethod = toggleMethod;
        }
    }

    private final XGboardModule module;
    private final Predicate<String> on;
    private final boolean minimizeAtStart;
    private final BarTouch barTouch;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private volatile ResolvedTarget target;
    private volatile WeakReference<Object> extensionRef = new WeakReference<>(null);
    private volatile Runnable onListening;

    // Coalesced sync queue (guarded by pendingLock)
    private final Object pendingLock = new Object();
    private final List<WeakReference<Object>> pendingBars = new ArrayList<>(4);
    private boolean syncScheduled;

    // Main-thread UI state (all View/bar references are weak so nothing leaks across sessions)
    private WeakReference<Object> activeBar = new WeakReference<>(null);
    private WeakReference<ViewGroup> activeRoot = new WeakReference<>(null);
    private BarState activeState;
    private WeakReference<View> rawKeyA = new WeakReference<>(null);
    private WeakReference<View> rawKeyB = new WeakReference<>(null);
    private String rawKeyAName;
    private String rawKeyBName;
    private WeakReference<BarIcon> cancelButtonRef = new WeakReference<>(null);
    private WeakReference<BarIcon> pauseButtonRef = new WeakReference<>(null);
    private boolean cancelHasLastPos;
    private float cancelLastX;
    private float cancelLastY;

    // Pre-draw & attach listeners on activeRoot
    private WeakReference<ViewGroup> preDrawRoot = new WeakReference<>(null);
    private WeakReference<ViewGroup> attachRoot = new WeakReference<>(null);

    // Paused bar state (main thread)
    private WeakReference<PausedBarLayout> pausedBarRef = new WeakReference<>(null);
    private WeakReference<ViewGroup> pausedRootRef = new WeakReference<>(null);
    private WeakReference<Object> pausedOwnerRef = new WeakReference<>(null);
    private BarState pausedLastState;
    private boolean leftListeningSincePause;
    private boolean resumePending;
    private boolean resumeTriggerScheduled;

    // Reusable buffers to avoid allocations during pre-draw
    private final float[] tmpPlace = new float[2];
    private final View[] tmpKeys = new View[2];

    private final Runnable syncRunnable = this::drainPendingSyncs;
    private final Runnable pauseSafetyRunnable = this::onPauseSafetyTimeout;
    private final Runnable resumeTriggerRunnable = this::onResumeTrigger;
    private final Runnable resumeTimeoutRunnable = this::onResumeTimeout;

    private final ViewTreeObserver.OnPreDrawListener preDrawListener = () -> {
        try {
            updateFloatingPositions();
        } catch (Throwable ignored) { }
        return true;
    };

    private final View.OnAttachStateChangeListener rootAttachListener =
            new View.OnAttachStateChangeListener() {
                @Override
                public void onViewAttachedToWindow(View v) { }

                @Override
                public void onViewDetachedFromWindow(View v) {
                    try {
                        if (v == pausedRootRef.get()) {
                            PausedBarLayout bar = pausedBarRef.get();
                            clearPausedBar(false);
                            if (bar != null) mainHandler.post(() -> removeButton(bar));
                        }
                        if (v == activeRoot.get() || v == preDrawRoot.get()) {
                            BarIcon c = cancelButtonRef.get();
                            BarIcon p = pauseButtonRef.get();
                            clearFloatingButtons(false);
                            if (c != null) mainHandler.post(() -> removeButton(c));
                            if (p != null) mainHandler.post(() -> removeButton(p));
                            if (v == activeRoot.get()) {
                                activeRoot = new WeakReference<>(null);
                                activeBar = new WeakReference<>(null);
                            }
                        }
                        if (v == attachRoot.get()) {
                            v.removeOnAttachStateChangeListener(this);
                            attachRoot = new WeakReference<>(null);
                        }
                    } catch (Throwable ignored) { }
                }
            };

    VoiceBar(XGboardModule module, Predicate<String> on, boolean minimizeAtStart, BarTouch barTouch) {
        this.module = module;
        this.on = on;
        this.minimizeAtStart = minimizeAtStart;
        this.barTouch = barTouch;
    }

    void setOnListening(Runnable r) {
        this.onListening = r;
    }

    boolean install(ClassLoader loader, ApplicationInfo app, String stamp,
            BridgeOpener opener, Supplier<Class<?>> bridgeType) throws Exception {
        if (loader == null || app == null) return false;
        try {
            loader.loadClass(EXTERNAL_PAUSE_CLASS);
            module.info("voice bar buttons already present");
            return false;
        } catch (ClassNotFoundException ignored) {
        } catch (Throwable ignored) { }

        ResolvedTarget resolved = resolveTarget(loader, app, stamp, opener, bridgeType);
        if (resolved == null) return false;

        boolean hasPause = resolved.extClass != null && resolved.toggleMethod != null;
        if (!minimizeAtStart && !hasPause) {
            module.info("voice bar pause toggle unavailable");
            return false;
        }

        this.target = resolved;

        for (Method m : resolved.bar.lifecycleMethods) {
            module.hook(m, chain -> {
                Object result = chain.proceed();
                Object self = chain.getThisObject();
                if (self != null) {
                    try {
                        scheduleSync(self);
                    } catch (Throwable ignored) { }
                }
                return result;
            });
        }
        if (hasPause) {
            for (Constructor<?> c : resolved.extClass.getDeclaredConstructors()) {
                module.hook(c, chain -> {
                    Object result = chain.proceed();
                    Object self = chain.getThisObject();
                    if (self != null) {
                        extensionRef = new WeakReference<>(self);
                    }
                    return result;
                });
            }
        }
        module.info("voice bar ready" + (hasPause ? "" : " (cancel only)"));
        return true;
    }

    void onWindowShown() {
        runOnMain(() -> {
            ViewGroup pRoot = pausedRootRef.get();
            if (pausedBarRef.get() != null && (pRoot == null || !pRoot.isAttachedToWindow())) {
                clearPausedBar();
            }
            Object bar = activeBar.get();
            if (bar != null && pausedBarRef.get() == null) {
                sync(bar);
            }
        });
    }

    void onStartInput(boolean restarting) {
        if (restarting) return;
        runOnMain(this::clearPausedBar);
    }

    void onWindowHidden() {
        runOnMain(() -> {
            clearPausedBar();
            clearFloatingButtons();
            activeBar = new WeakReference<>(null);
            activeRoot = new WeakReference<>(null);
        });
    }

    private void runOnMain(Runnable action) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            try {
                action.run();
            } catch (Throwable ignored) { }
        } else {
            mainHandler.post(() -> {
                try {
                    action.run();
                } catch (Throwable ignored) { }
            });
        }
    }

    // ---------------------------------------------------------------- target resolution & cache

    private ResolvedTarget resolveTarget(ClassLoader loader, ApplicationInfo app, String stamp,
            BridgeOpener opener, Supplier<Class<?>> bridgeType) throws Exception {
        String dir = app.deviceProtectedDataDir != null ? app.deviceProtectedDataDir : app.dataDir;
        File cache = new File(dir, CACHE_REL_PATH);
        try {
            String[] saved = new String(Files.readAllBytes(cache.toPath()), StandardCharsets.UTF_8)
                    .split("\n", -1);
            if (saved.length >= 2 && saved[0].equals(stamp) && saved[1].equals("FAIL")) {
                throw new IllegalStateException(
                        "voice bar search failed earlier for this Gboard version");
            }
            if (saved.length == 4 && saved[0].equals(stamp)) {
                BarTarget barTarget = inspectBarClass(loader.loadClass(saved[1]));
                Class<?> extClass = null;
                Method toggle = null;
                if (!"-".equals(saved[2]) || !"-".equals(saved[3])) {
                    if ("-".equals(saved[2]) || "-".equals(saved[3])) {
                        throw new IllegalStateException("incomplete cached pause target");
                    }
                    extClass = loader.loadClass(saved[2]);
                    toggle = extClass.getDeclaredMethod(saved[3]);
                    if (!isToggleSignature(toggle)) {
                        throw new IllegalStateException("cached toggle signature mismatch");
                    }
                    toggle.setAccessible(true);
                }
                return new ResolvedTarget(barTarget, extClass, toggle);
            }
        } catch (IllegalStateException known) {
            if (String.valueOf(known.getMessage()).contains("failed earlier")) throw known;
        } catch (Throwable ignored) {
            // Re-search below on any cache mismatch.
        }

        String process = android.app.Application.getProcessName();
        if (process != null && !process.equals(app.processName != null ? app.processName : app.packageName)) {
            return null;
        }

        BarTarget barTarget;
        try {
            barTarget = searchBarTarget(loader, opener, bridgeType);
        } catch (Throwable failure) {
            String msg = String.valueOf(failure.getMessage());
            if (failure instanceof IllegalStateException && msg.startsWith("voice bar ")) {
                saveCache(cache, stamp + "\nFAIL\n" + failure);
            }
            throw failure instanceof Exception e ? e : new IllegalStateException(failure);
        }

        Class<?> extClass = null;
        Method toggle = null;
        boolean pauseSearchThrew = false;
        try {
            List<Class<?>> extHits = findClassesUsingStrings(loader, opener, bridgeType,
                    Arrays.asList("Aborting Jetson session.",
                            "Extension is not activated, skipping onVoiceText"));
            if (extHits.size() == 1) {
                Class<?> candidateExt = extHits.get(0);
                Method candidateToggle = searchToggleMethod(loader, opener, bridgeType, candidateExt);
                if (candidateToggle != null) {
                    candidateToggle.setAccessible(true);
                    extClass = candidateExt;
                    toggle = candidateToggle;
                }
            }
        } catch (Throwable ignored) {
            // Do not cache a transient exception so pause can be found on the next start.
            pauseSearchThrew = true;
        }

        if (!pauseSearchThrew) {
            saveCache(cache, stamp + "\n"
                    + barTarget.barClass.getName() + "\n"
                    + (extClass != null ? extClass.getName() : "-") + "\n"
                    + (toggle != null ? toggle.getName() : "-"));
        }
        return new ResolvedTarget(barTarget, extClass, toggle);
    }

    private static BarTarget searchBarTarget(ClassLoader loader, BridgeOpener opener,
            Supplier<Class<?>> bridgeType) throws Exception {
        List<Class<?>> hits = findClassesUsingStrings(loader, opener, bridgeType,
                Arrays.asList("push_to_ramble", "ramble_close"));
        if (hits.isEmpty()) {
            throw new IllegalStateException("voice bar base class not found");
        }
        if (hits.size() > 1) {
            throw new IllegalStateException("voice bar base class ambiguous: " + hits.size());
        }
        return inspectBarClass(hits.get(0));
    }

    private static BarTarget inspectBarClass(Class<?> barClass) {
        if (!Modifier.isAbstract(barClass.getModifiers())) {
            throw new IllegalStateException("voice bar base class is not abstract");
        }
        Class<?>[] ifaces = barClass.getInterfaces();
        if (ifaces.length != 1) {
            throw new IllegalStateException("voice bar interface count: " + ifaces.length);
        }
        Method[] ifaceMethods = ifaces[0].getMethods();
        List<Method> lifecycle = new ArrayList<>();
        for (Method m : barClass.getDeclaredMethods()) {
            int mod = m.getModifiers();
            if (Modifier.isStatic(mod) || Modifier.isAbstract(mod)
                    || m.isSynthetic() || m.isBridge()) {
                continue;
            }
            if (implementsInterfaceMethod(barClass, m, ifaceMethods)) {
                lifecycle.add(m);
            }
        }
        if (lifecycle.isEmpty()) {
            throw new IllegalStateException("voice bar lifecycle methods missing");
        }

        Class<?> stateEnum = null;
        for (Method m : barClass.getDeclaredMethods()) {
            if (m.isSynthetic() || m.isBridge()) continue;
            if (m.getReturnType() != void.class || m.getParameterCount() != 3) continue;
            Class<?>[] pt = m.getParameterTypes();
            if (!pt[0].isEnum() || pt[1] != View.class || pt[2] != View.class) continue;
            if (!hasRequiredStateNames(pt[0])) continue;
            if (stateEnum != null && stateEnum != pt[0]) {
                throw new IllegalStateException("voice bar state enum ambiguous");
            }
            stateEnum = pt[0];
        }
        if (stateEnum == null) {
            throw new IllegalStateException("voice bar state enum not found");
        }
        BarState[] stateByOrdinal = mapStateEnum(stateEnum);

        Field rootField = null;
        Field cancelField = null;
        Field stateField = null;
        List<Field> viewFields = new ArrayList<>();
        for (Field f : barClass.getDeclaredFields()) {
            if (Modifier.isStatic(f.getModifiers())) continue;
            Class<?> type = f.getType();
            if (type == ViewGroup.class) {
                if (rootField != null) {
                    throw new IllegalStateException("voice bar root field ambiguous");
                }
                rootField = f;
            } else if (type == Runnable.class) {
                if (cancelField != null) {
                    throw new IllegalStateException("voice bar cancel field ambiguous");
                }
                cancelField = f;
            } else if (type == stateEnum) {
                if (stateField != null) {
                    throw new IllegalStateException("voice bar state field ambiguous");
                }
                stateField = f;
            } else if (type == View.class) {
                viewFields.add(f);
            }
        }
        if (rootField == null) throw new IllegalStateException("voice bar root field missing");
        if (cancelField == null) throw new IllegalStateException("voice bar cancel field missing");
        if (stateField == null) throw new IllegalStateException("voice bar state field missing");
        if (viewFields.size() < 2) throw new IllegalStateException("voice bar key fields missing");

        rootField.setAccessible(true);
        cancelField.setAccessible(true);
        stateField.setAccessible(true);
        for (Field f : viewFields) {
            f.setAccessible(true);
        }
        return new BarTarget(barClass, rootField, cancelField, stateField, stateByOrdinal,
                viewFields.toArray(new Field[0]), lifecycle);
    }

    private static boolean implementsInterfaceMethod(Class<?> barClass, Method candidate,
            Method[] ifaceMethods) {
        Class<?>[] candParams = candidate.getParameterTypes();
        for (Method im : ifaceMethods) {
            if (im.getDeclaringClass() == Object.class) continue;
            if (!im.getName().equals(candidate.getName())) continue;
            Class<?>[] imParams = im.getParameterTypes();
            if (Arrays.equals(imParams, candParams)) return true;
            if (imParams.length == candParams.length && hasMatchingBridge(barClass, im, candParams)) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasMatchingBridge(Class<?> barClass, Method ifaceMethod,
            Class<?>[] candParams) {
        Class<?>[] imParams = ifaceMethod.getParameterTypes();
        for (int i = 0; i < imParams.length; i++) {
            if (!imParams[i].isAssignableFrom(candParams[i])) return false;
        }
        for (Method m : barClass.getDeclaredMethods()) {
            if (m.isBridge() && m.getName().equals(ifaceMethod.getName())
                    && Arrays.equals(m.getParameterTypes(), imParams)) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasRequiredStateNames(Class<?> enumType) {
        Object[] constants = enumType.getEnumConstants();
        if (constants == null || constants.length < REQUIRED_STATES.size()) return false;
        Set<String> names = new HashSet<>(constants.length);
        for (Object c : constants) {
            names.add(((Enum<?>) c).name());
        }
        return names.containsAll(REQUIRED_STATES);
    }

    private static BarState[] mapStateEnum(Class<?> enumType) {
        Object[] constants = enumType.getEnumConstants();
        BarState[] map = new BarState[constants.length];
        for (Object c : constants) {
            Enum<?> e = (Enum<?>) c;
            try {
                map[e.ordinal()] = BarState.valueOf(e.name());
            } catch (IllegalArgumentException ignored) {
                map[e.ordinal()] = null;
            }
        }
        return map;
    }

    private static boolean isToggleSignature(Method m) {
        return !Modifier.isStatic(m.getModifiers())
                && !m.isSynthetic()
                && !m.isBridge()
                && m.getParameterCount() == 0
                && m.getReturnType() == boolean.class;
    }

    private static Method searchToggleMethod(ClassLoader loader, BridgeOpener opener,
            Supplier<Class<?>> bridgeType, Class<?> extClass) throws Exception {
        Object bridge = opener.open();
        Class<?> bt = bridgeType.get();
        Class<?> matcherType = Class.forName("org.luckypray.dexkit.query.matchers.MethodMatcher");
        Object matcher = matcherType.getMethod("create").invoke(null);
        matcher = matcherType.getMethod("usingStrings", java.util.Collection.class)
                .invoke(matcher, Collections.singletonList("maybeShowOnboardingOrEduAndProceed"));
        matcher = matcherType.getMethod("returnType", String.class).invoke(matcher, "boolean");
        Class<?> findType = Class.forName("org.luckypray.dexkit.query.FindMethod");
        Object find = findType.getMethod("create").invoke(null);
        find = findType.getMethod("matcher", matcherType).invoke(find, matcher);
        List<?> results = (List<?>) bt.getMethod("findMethod", findType).invoke(bridge, find);
        Method found = null;
        for (Object data : results) {
            Method m;
            try {
                m = (Method) data.getClass().getMethod("getMethodInstance", ClassLoader.class)
                        .invoke(data, loader);
            } catch (Throwable ignored) {
                continue;
            }
            if (m.getDeclaringClass() != extClass || !isToggleSignature(m)) continue;
            if (m.equals(found)) continue;
            if (found != null) return null;
            found = m;
        }
        return found;
    }

    private static List<Class<?>> findClassesUsingStrings(ClassLoader loader, BridgeOpener opener,
            Supplier<Class<?>> bridgeType, List<String> strings) throws Exception {
        Object bridge = opener.open();
        Class<?> bt = bridgeType.get();
        Class<?> matcherType = Class.forName("org.luckypray.dexkit.query.matchers.ClassMatcher");
        Object matcher = matcherType.getMethod("create").invoke(null);
        matcher = matcherType.getMethod("usingStrings", java.util.Collection.class)
                .invoke(matcher, strings);
        Class<?> findType = Class.forName("org.luckypray.dexkit.query.FindClass");
        Object find = findType.getMethod("create").invoke(null);
        find = findType.getMethod("matcher", matcherType).invoke(find, matcher);
        List<?> results = (List<?>) bt.getMethod("findClass", findType).invoke(bridge, find);
        List<Class<?>> out = new ArrayList<>(results.size());
        for (Object data : results) {
            out.add((Class<?>) data.getClass().getMethod("getInstance", ClassLoader.class)
                    .invoke(data, loader));
        }
        return out;
    }

    private static void saveCache(File cache, String text) {
        try {
            File parent = cache.getParentFile();
            if (parent != null) parent.mkdirs();
            File temp = new File(parent, cache.getName() + "." + android.os.Process.myPid() + ".tmp");
            Files.write(temp.toPath(), text.getBytes(StandardCharsets.UTF_8));
            if (!temp.renameTo(cache)) temp.delete();
        } catch (Throwable ignored) {
            // Cache is optional.
        }
    }

    // ---------------------------------------------------------------- sync & lifecycle

    private void scheduleSync(Object bar) {
        synchronized (pendingLock) {
            boolean present = false;
            for (int i = pendingBars.size() - 1; i >= 0; i--) {
                Object existing = pendingBars.get(i).get();
                if (existing == null) {
                    pendingBars.remove(i);
                } else if (existing == bar) {
                    present = true;
                }
            }
            if (!present) {
                pendingBars.add(new WeakReference<>(bar));
            }
            if (!syncScheduled) {
                syncScheduled = true;
                mainHandler.post(syncRunnable);
            }
        }
    }

    private void drainPendingSyncs() {
        List<Object> batch;
        synchronized (pendingLock) {
            syncScheduled = false;
            if (pendingBars.isEmpty()) return;
            batch = new ArrayList<>(pendingBars.size());
            for (int i = 0; i < pendingBars.size(); i++) {
                Object b = pendingBars.get(i).get();
                if (b != null) batch.add(b);
            }
            pendingBars.clear();
        }
        // Process bars whose root became null first so a simultaneous switch from header to small
        // bar (or back) tears down the old host before mounting on the new one.
        for (int pass = 0; pass < 2; pass++) {
            boolean wantNull = (pass == 0);
            for (int i = 0; i < batch.size(); i++) {
                Object bar = batch.get(i);
                try {
                    boolean isNull = readRoot(bar) == null;
                    if (isNull == wantNull) {
                        sync(bar);
                    }
                } catch (Throwable ignored) { }
            }
        }
    }

    private void sync(Object bar) {
        if (bar == null || target == null) return;
        ViewGroup root = readRoot(bar);
        BarState state = readState(bar);

        PausedBarLayout paused = pausedBarRef.get();
        ViewGroup pausedRoot = pausedRootRef.get();
        if (paused != null) {
            if (pausedRoot == null || !pausedRoot.isAttachedToWindow()
                    || paused.getParent() != pausedRoot) {
                clearPausedBar();
            } else {
                boolean dismissed = handlePausedSync(bar, root, state, pausedRoot);
                if (!dismissed) {
                    return;
                }
            }
        }

        ViewGroup curRoot = activeRoot.get();
        if (root == null) {
            if (bar == activeBar.get() || curRoot == null || !curRoot.isAttachedToWindow()) {
                clearFloatingButtons();
                activeBar = new WeakReference<>(null);
                activeRoot = new WeakReference<>(null);
                activeState = null;
            }
            return;
        }
        if (!isSupportedRoot(root)) {
            if (bar == activeBar.get()) {
                clearFloatingButtons();
                activeBar = new WeakReference<>(null);
                activeRoot = new WeakReference<>(null);
                activeState = null;
            }
            return;
        }

        if (state == BarState.WAITING || state == BarState.LISTENING) {
            Runnable listener = onListening;
            if (listener != null) {
                try {
                    listener.run();
                } catch (Throwable ignored) { }
            }
        }

        if (curRoot != null && curRoot != root) {
            clearFloatingButtons();
        }
        activeBar = new WeakReference<>(bar);
        activeRoot = new WeakReference<>(root);
        activeState = state;

        boolean wantCancel = minimizeAtStart
                && on.test(Prefs.RAMBLER_MINIMIZE)
                && isCancelState(state);
        boolean wantPause = target.toggleMethod != null
                && on.test(Prefs.RAMBLER_PAUSE)
                && state != null
                && (state == BarState.WAITING || state == BarState.LISTENING);

        if (!wantCancel && !wantPause) {
            clearFloatingButtons();
            return;
        }

        captureSoftKeys(bar);
        if (root.getChildCount() == 0) {
            // Wait until Gboard's own child 0 is present so our views sit after child 0.
            return;
        }

        attachRootListeners(root, true);

        syncCancelButton(root, wantCancel);
        syncPauseButton(root, wantPause);
        BarIcon cBtn = cancelButtonRef.get();
        if (cBtn != null) cBtn.refreshIfUnresolved();
        BarIcon pBtn = pauseButtonRef.get();
        if (pBtn != null) pBtn.refreshIfUnresolved();
        updateFloatingPositions();
    }

    /**
     * Updates or dismisses the paused bar on a lifecycle callback.
     * Returns true when the paused bar was dismissed so the caller can resume normal sync.
     */
    private boolean handlePausedSync(Object bar, ViewGroup root, BarState state,
            ViewGroup pausedRoot) {
        if (root != null && root != pausedRoot) {
            // Bar moved between header and minimized bar; end the paused bar cleanly.
            clearPausedBar();
            return true;
        }
        Object owner = pausedOwnerRef.get();
        if (owner != null && bar != owner && root != pausedRoot) {
            // Ignore inactive sibling bar updates so they cannot spoof state transitions.
            return false;
        }
        if (state != null) {
            pausedLastState = state;
            if (state != BarState.WAITING && state != BarState.LISTENING) {
                leftListeningSincePause = true;
                mainHandler.removeCallbacks(pauseSafetyRunnable);
            }
            if (state == BarState.ERROR || state == BarState.RETRYING
                    || state == BarState.POST_SESSION_NOTICE) {
                clearPausedBar();
                return true;
            }
            if (leftListeningSincePause
                    && (state == BarState.WAITING || state == BarState.LISTENING)) {
                clearPausedBar();
                return true;
            }
            if (resumePending && state == BarState.IDLING && !resumeTriggerScheduled) {
                resumeTriggerScheduled = true;
                mainHandler.postDelayed(resumeTriggerRunnable, RESUME_DELAY_MS);
            }
        }
        return false;
    }

    private static boolean isSupportedRoot(ViewGroup root) {
        if (root == null) return false;
        String cls = root.getClass().getName();
        if (WIDGET_SOFT_KEYBOARD_VIEW.equals(cls)) return true;
        return HEADER_TAG.equals(root.getTag()) && cls.endsWith("SoftKeyboardView");
    }

    private static boolean isCancelState(BarState state) {
        return state == BarState.WAITING
                || state == BarState.LISTENING
                || state == BarState.PROCESSING
                || state == BarState.RETRYING;
    }

    private ViewGroup readRoot(Object bar) {
        try {
            Object v = target.bar.rootField.get(bar);
            return v instanceof ViewGroup vg ? vg : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private Runnable readCancel(Object bar) {
        try {
            Object v = target.bar.cancelField.get(bar);
            return v instanceof Runnable r ? r : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private BarState readState(Object bar) {
        try {
            Object v = target.bar.stateField.get(bar);
            if (v instanceof Enum<?> e) {
                int ord = e.ordinal();
                BarState[] map = target.bar.stateByOrdinal;
                if (ord >= 0 && ord < map.length) return map[ord];
            }
        } catch (Throwable ignored) { }
        return null;
    }

    private void captureSoftKeys(Object bar) {
        View first = null;
        View second = null;
        for (Field f : target.bar.viewFields) {
            try {
                Object val = f.get(bar);
                if (val instanceof View v && v.getClass().getName().endsWith("SoftKeyView")) {
                    if (first == null) {
                        first = v;
                    } else if (v != first && second == null) {
                        second = v;
                    }
                }
            } catch (Throwable ignored) { }
        }
        if (first != rawKeyA.get() || second != rawKeyB.get()) {
            rawKeyA = new WeakReference<>(first);
            rawKeyB = new WeakReference<>(second);
            rawKeyAName = resolveResEntryName(first);
            rawKeyBName = resolveResEntryName(second);
        }
    }

    private static String resolveResEntryName(View v) {
        if (v == null) return null;
        int id = v.getId();
        if (id == View.NO_ID || id == 0) return null;
        try {
            return v.getResources().getResourceEntryName(id);
        } catch (Throwable ignored) {
            return null;
        }
    }

    /**
     * Splits the two captured voice-bar SoftKeyViews into out[0] (start/menu key) and
     * out[1] (end/check/power key). Uses resource entry names in the header bar and falls back
     * to position + layout direction in the small bar.
     */
    private void resolveSoftKeys(ViewGroup root, int rootW, View[] out) {
        out[0] = null;
        out[1] = null;
        View a = rawKeyA.get();
        View b = rawKeyB.get();
        boolean aIsPower = KEY_POWER.equals(rawKeyAName);
        boolean bIsPower = KEY_POWER.equals(rawKeyBName);
        boolean aIsMenu = KEY_MENU.equals(rawKeyAName);
        boolean bIsMenu = KEY_MENU.equals(rawKeyBName);

        if (aIsPower || bIsPower || aIsMenu || bIsMenu) {
            if (aIsPower) out[1] = a;
            else if (bIsPower) out[1] = b;
            if (aIsMenu) out[0] = a;
            else if (bIsMenu) out[0] = b;
            if (out[0] == null && a != null && a != out[1]) out[0] = a;
            else if (out[0] == null && b != null && b != out[1]) out[0] = b;
            if (out[1] == null && a != null && a != out[0]) out[1] = a;
            else if (out[1] == null && b != null && b != out[0]) out[1] = b;
            return;
        }

        boolean rtl = root.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        if (a != null && b != null) {
            if ((a.getWidth() > 0 || b.getWidth() > 0) && BarOverlay.placeIn(root, a, tmpPlace)) {
                float ax = tmpPlace[0];
                float bx = BarOverlay.placeIn(root, b, tmpPlace) ? tmpPlace[0] : ax;
                if (ax != bx) {
                    if ((!rtl && ax < bx) || (rtl && ax > bx)) {
                        out[0] = a;
                        out[1] = b;
                    } else {
                        out[0] = b;
                        out[1] = a;
                    }
                }
            }
        } else {
            View single = a != null ? a : b;
            if (single != null && single.getWidth() > 0
                    && BarOverlay.placeIn(root, single, tmpPlace)) {
                float cx = tmpPlace[0] + single.getWidth() * 0.5f;
                boolean inLeftHalf = cx < rootW * 0.5f;
                boolean isStart = rtl ? !inLeftHalf : inLeftHalf;
                if (isStart) {
                    out[0] = single;
                } else {
                    out[1] = single;
                }
            }
        }
    }

    // ---------------------------------------------------------------- floating buttons

    private void syncCancelButton(ViewGroup root, boolean want) {
        BarIcon btn = cancelButtonRef.get();
        if (!want) {
            barTouch.remove(btn);
            removeButton(btn);
            cancelButtonRef = new WeakReference<>(null);
            cancelHasLastPos = false;
            return;
        }
        if (btn == null || btn.getParent() != root) {
            barTouch.remove(btn);
            removeButton(btn);
            btn = BarIcon.createIconButton(root.getContext(), BarIcon.Symbol.CANCEL, "Cancel");
            btn.setVisibility(View.INVISIBLE);
            btn.setOnClickListener(this::onCancelClicked);
            root.addView(btn, makeButtonLayoutParams(root.getContext()));
            barTouch.add(btn);
            cancelButtonRef = new WeakReference<>(btn);
        }
    }

    private void syncPauseButton(ViewGroup root, boolean want) {
        BarIcon btn = pauseButtonRef.get();
        if (!want) {
            barTouch.remove(btn);
            removeButton(btn);
            pauseButtonRef = new WeakReference<>(null);
            return;
        }
        if (btn == null || btn.getParent() != root) {
            barTouch.remove(btn);
            removeButton(btn);
            btn = BarIcon.createIconButton(root.getContext(), BarIcon.Symbol.PAUSE, "Pause");
            btn.setVisibility(View.INVISIBLE);
            btn.setOnClickListener(this::onPauseClicked);
            root.addView(btn, makeButtonLayoutParams(root.getContext()));
            barTouch.add(btn);
            pauseButtonRef = new WeakReference<>(btn);
        }
    }

    private static FrameLayout.LayoutParams makeButtonLayoutParams(Context ctx) {
        int size = BarIcon.dp(ctx, 44f);
        return new FrameLayout.LayoutParams(size, size, Gravity.TOP | Gravity.LEFT);
    }

    private void clearFloatingButtons() {
        clearFloatingButtons(true);
    }

    private void clearFloatingButtons(boolean removeFromParent) {
        BarIcon c = cancelButtonRef.get();
        BarIcon p = pauseButtonRef.get();
        cancelButtonRef = new WeakReference<>(null);
        pauseButtonRef = new WeakReference<>(null);
        barTouch.remove(c);
        barTouch.remove(p);
        if (removeFromParent) {
            removeButton(c);
            removeButton(p);
        }
        rawKeyA = new WeakReference<>(null);
        rawKeyB = new WeakReference<>(null);
        rawKeyAName = null;
        rawKeyBName = null;
        cancelHasLastPos = false;
        detachPreDrawListener();
        if (pausedBarRef.get() == null) {
            detachRootAttachListener();
        }
    }

    private static void removeButton(View v) {
        if (v == null) return;
        ViewParent p = v.getParent();
        if (p instanceof ViewGroup vg) {
            vg.removeView(v);
        }
    }

    private void attachRootListeners(ViewGroup root, boolean withPreDraw) {
        if (withPreDraw) {
            ViewGroup curPre = preDrawRoot.get();
            if (curPre != root) {
                detachPreDrawListener();
                ViewTreeObserver vto = root.getViewTreeObserver();
                if (vto != null && vto.isAlive()) {
                    vto.addOnPreDrawListener(preDrawListener);
                    preDrawRoot = new WeakReference<>(root);
                }
            }
        }
        ViewGroup curAttach = attachRoot.get();
        if (curAttach != root) {
            detachRootAttachListener();
            root.addOnAttachStateChangeListener(rootAttachListener);
            attachRoot = new WeakReference<>(root);
        }
    }

    private void detachPreDrawListener() {
        ViewGroup r = preDrawRoot.get();
        if (r != null) {
            try {
                ViewTreeObserver vto = r.getViewTreeObserver();
                if (vto != null && vto.isAlive()) {
                    vto.removeOnPreDrawListener(preDrawListener);
                }
            } catch (Throwable ignored) { }
        }
        preDrawRoot = new WeakReference<>(null);
    }

    private void detachRootAttachListener() {
        ViewGroup r = attachRoot.get();
        if (r != null) {
            try {
                r.removeOnAttachStateChangeListener(rootAttachListener);
            } catch (Throwable ignored) { }
        }
        attachRoot = new WeakReference<>(null);
    }

    /**
     * Keeps floating buttons aligned with their anchor keys. Allocates nothing and makes no layout
     * requests in the steady state.
     */
    private void updateFloatingPositions() {
        BarIcon cancelBtn = cancelButtonRef.get();
        BarIcon pauseBtn = pauseButtonRef.get();
        if (cancelBtn == null && pauseBtn == null) return;

        ViewGroup root = activeRoot.get();
        if (root == null || !root.isAttachedToWindow()) {
            clearFloatingButtons();
            return;
        }
        int rootW = root.getWidth();
        int rootH = root.getHeight();
        if (rootW <= 0 || rootH <= 0) {
            setInvisible(cancelBtn);
            setInvisible(pauseBtn);
            return;
        }

        resolveSoftKeys(root, rootW, tmpKeys);
        View leftKey = tmpKeys[0];
        View rightKey = tmpKeys[1];

        if (cancelBtn != null) {
            positionCancelButton(cancelBtn, root, rootW, rootH, leftKey, rightKey);
        }
        if (pauseBtn != null) {
            positionPauseButton(pauseBtn, root, rootW, rootH, rightKey, leftKey, cancelBtn);
        }
    }

    private void positionCancelButton(BarIcon btn, ViewGroup root, int rootW, int rootH,
            View leftKey, View rightKey) {
        int btnW = effectiveWidth(btn);
        int btnH = effectiveHeight(btn);
        float keyAlpha = effectiveAlpha(leftKey, root);
        boolean keyUsable = leftKey != null
                && leftKey.isAttachedToWindow()
                && leftKey.isShown()
                && keyAlpha > 0.05f
                && leftKey.getWidth() > 0
                && leftKey.getHeight() > 0
                && BarOverlay.placeIn(root, leftKey, tmpPlace);

        if (keyUsable) {
            btn.bindAnchor(leftKey);
            btn.checkAnchorTintChanged();
            float keyLeft = tmpPlace[0];
            float keyTop = tmpPlace[1];
            float keyW = leftKey.getWidth();
            float keyH = leftKey.getHeight();
            float keyCx = keyLeft + keyW * 0.5f;
            float keyCy = keyTop + keyH * 0.5f;

            float tx = keyCx < rootW * 0.5f ? (keyLeft + keyW) : (keyLeft - btnW);
            float ty = clampY(keyCy - btnH * 0.5f, rootH, btnH);

            if (!hasRoom(tx, btnW, rootW, rightKey, root)) {
                setInvisible(btn);
                return;
            }
            cancelHasLastPos = true;
            cancelLastX = tx;
            cancelLastY = ty;
            // In PROCESSING the small bar fades both keys; keep cancel at full alpha so it stays usable.
            float targetAlpha = activeState == BarState.PROCESSING ? 1f : keyAlpha;
            applyButtonTransform(btn, tx, ty, targetAlpha);
            return;
        }

        if (activeState == BarState.PROCESSING
                && cancelHasLastPos
                && cancelLastX >= -1f
                && cancelLastX + btnW <= rootW + 1f) {
            applyButtonTransform(btn, cancelLastX, clampY(cancelLastY, rootH, btnH), 1f);
            return;
        }
        setInvisible(btn);
    }

    private void positionPauseButton(BarIcon btn, ViewGroup root, int rootW, int rootH,
            View rightKey, View leftKey, BarIcon cancelBtn) {
        int btnW = effectiveWidth(btn);
        int btnH = effectiveHeight(btn);
        float keyAlpha = effectiveAlpha(rightKey, root);
        boolean keyUsable = rightKey != null
                && rightKey.isAttachedToWindow()
                && rightKey.isShown()
                && keyAlpha > 0.05f
                && rightKey.getWidth() > 0
                && rightKey.getHeight() > 0
                && BarOverlay.placeIn(root, rightKey, tmpPlace);

        if (!keyUsable) {
            setInvisible(btn);
            return;
        }
        btn.bindAnchor(rightKey);
        btn.checkAnchorTintChanged();
        float keyLeft = tmpPlace[0];
        float keyTop = tmpPlace[1];
        float keyW = rightKey.getWidth();
        float keyH = rightKey.getHeight();
        float keyCx = keyLeft + keyW * 0.5f;
        float keyCy = keyTop + keyH * 0.5f;

        float tx = keyCx < rootW * 0.5f ? (keyLeft + keyW) : (keyLeft - btnW);
        float ty = clampY(keyCy - btnH * 0.5f, rootH, btnH);

        if (!hasRoom(tx, btnW, rootW, leftKey, root)) {
            setInvisible(btn);
            return;
        }
        if (cancelBtn != null && cancelBtn.getVisibility() == View.VISIBLE) {
            float cx = cancelBtn.getX();
            int cw = effectiveWidth(cancelBtn);
            if (tx < cx + cw - 1f && tx + btnW > cx + 1f) {
                setInvisible(btn);
                return;
            }
        }
        applyButtonTransform(btn, tx, ty, keyAlpha);
    }

    private boolean hasRoom(float tx, int btnW, int rootW, View oppositeKey, ViewGroup root) {
        if (tx < -1f || tx + btnW > rootW + 1f) return false;
        if (oppositeKey != null
                && oppositeKey.isAttachedToWindow()
                && oppositeKey.isShown()
                && effectiveAlpha(oppositeKey, root) > 0.05f
                && oppositeKey.getWidth() > 0
                && BarOverlay.placeIn(root, oppositeKey, tmpPlace)) {
            float otherLeft = tmpPlace[0];
            float otherRight = otherLeft + oppositeKey.getWidth();
            if (tx < otherRight - 1f && tx + btnW > otherLeft + 1f) {
                return false;
            }
        }
        return true;
    }

    private static float clampY(float ty, int rootH, int btnH) {
        if (btnH >= rootH) return (rootH - btnH) * 0.5f;
        if (ty < 0f) return 0f;
        float max = rootH - btnH;
        return Math.min(ty, max);
    }

    private static void applyButtonTransform(BarIcon btn, float tx, float ty, float alpha) {
        float wantX = tx - btn.getLeft();
        float wantY = ty - btn.getTop();
        if (Math.abs(btn.getTranslationX() - wantX) > 0.5f) {
            btn.setTranslationX(wantX);
        }
        if (Math.abs(btn.getTranslationY() - wantY) > 0.5f) {
            btn.setTranslationY(wantY);
        }
        if (Math.abs(btn.getAlpha() - alpha) > 0.005f) {
            btn.setAlpha(alpha);
        }
        if (btn.getVisibility() != View.VISIBLE) {
            btn.setVisibility(View.VISIBLE);
        }
    }

    private static void setInvisible(View v) {
        if (v != null && v.getVisibility() != View.INVISIBLE) {
            v.setVisibility(View.INVISIBLE);
        }
    }

    private static int effectiveWidth(View v) {
        int w = v.getWidth();
        if (w > 0) return w;
        ViewGroup.LayoutParams lp = v.getLayoutParams();
        return lp != null && lp.width > 0 ? lp.width : 0;
    }

    private static int effectiveHeight(View v) {
        int h = v.getHeight();
        if (h > 0) return h;
        ViewGroup.LayoutParams lp = v.getLayoutParams();
        return lp != null && lp.height > 0 ? lp.height : 0;
    }

    private static float effectiveAlpha(View v, ViewGroup stopAt) {
        if (v == null) return 0f;
        float alpha = 1f;
        View cur = v;
        for (int depth = 0; depth < 8 && cur != null && cur != stopAt; depth++) {
            alpha *= cur.getAlpha();
            if (alpha <= 0.05f) return alpha;
            ViewParent p = cur.getParent();
            cur = p instanceof View pv ? pv : null;
        }
        return alpha;
    }

    // ---------------------------------------------------------------- button actions & paused bar

    private void onCancelClicked(View button) {
        button.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
        Object bar = activeBar.get();
        Runnable cancel = bar != null ? readCancel(bar) : null;
        clearFloatingButtons();
        if (cancel != null) {
            try {
                cancel.run();
            } catch (Throwable ignored) { }
        }
    }

    private void onPauseClicked(View button) {
        button.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
        ViewGroup root = activeRoot.get();
        Object bar = activeBar.get();
        if (root == null || !root.isAttachedToWindow() || bar == null) return;
        int rootW = root.getWidth();
        int rootH = root.getHeight();
        if (rootW <= 0 || rootH <= 0) return;

        float pauseCx = button.getX() + effectiveWidth(button) * 0.5f;
        BarOverlay.Spot resumeSpot = BarOverlay.spotIn(root, pauseCx);

        resolveSoftKeys(root, rootW, tmpKeys);
        View rightKey = tmpKeys[1];
        float doneCx;
        if (rightKey != null && rightKey.getWidth() > 0
                && BarOverlay.placeIn(root, rightKey, tmpPlace)) {
            doneCx = tmpPlace[0] + rightKey.getWidth() * 0.5f;
        } else {
            int step = effectiveWidth(button);
            doneCx = resumeSpot.fromRight ? Math.min(rootW - step * 0.5f, pauseCx + step)
                    : Math.max(step * 0.5f, pauseCx - step);
        }
        BarOverlay.Spot doneSpot = BarOverlay.spotIn(root, doneCx);

        int color = button instanceof BarIcon ib
                ? ib.getIconColor()
                : BarIcon.resolveFallbackColor(root.getContext());

        if (!invokeToggle()) {
            // Toggle failed or refused: leave the real bar untouched.
            return;
        }

        mountPausedBar(root, bar, color, resumeSpot, doneSpot);
    }

    private boolean invokeToggle() {
        ResolvedTarget t = target;
        Object ext = extensionRef.get();
        if (t == null || t.toggleMethod == null || ext == null) return false;
        try {
            return Boolean.TRUE.equals(t.toggleMethod.invoke(ext));
        } catch (Throwable ignored) {
            return false;
        }
    }

    private void mountPausedBar(ViewGroup root, Object ownerBar, int color,
            BarOverlay.Spot resumeSpot, BarOverlay.Spot doneSpot) {
        clearFloatingButtons();
        clearPausedBar();
        if (root.getChildCount() == 0) return;

        attachRootListeners(root, false);

        PausedBarLayout bar = new PausedBarLayout(root.getContext(), color, resumeSpot, doneSpot,
                this::onResumeClicked, this::onDoneClicked);
        bar.setOnDetached(() -> {
            if (bar == pausedBarRef.get()) {
                clearPausedBar(false);
                mainHandler.post(() -> removeButton(bar));
            }
        });
        bar.mountIn(root);
        barTouch.add(bar);

        pausedBarRef = new WeakReference<>(bar);
        pausedRootRef = new WeakReference<>(root);
        pausedOwnerRef = new WeakReference<>(ownerBar);
        pausedLastState = readState(ownerBar);
        leftListeningSincePause = false;
        resumePending = false;
        resumeTriggerScheduled = false;

        mainHandler.removeCallbacks(pauseSafetyRunnable);
        mainHandler.postDelayed(pauseSafetyRunnable, PAUSE_SAFETY_MS);
    }

    private void clearPausedBar() {
        clearPausedBar(true);
    }

    private void clearPausedBar(boolean removeFromParent) {
        mainHandler.removeCallbacks(pauseSafetyRunnable);
        mainHandler.removeCallbacks(resumeTriggerRunnable);
        mainHandler.removeCallbacks(resumeTimeoutRunnable);
        resumePending = false;
        resumeTriggerScheduled = false;
        leftListeningSincePause = false;
        pausedLastState = null;

        PausedBarLayout bar = pausedBarRef.get();
        pausedBarRef = new WeakReference<>(null);
        pausedRootRef = new WeakReference<>(null);
        pausedOwnerRef = new WeakReference<>(null);

        barTouch.remove(bar);
        if (removeFromParent && bar != null) {
            ViewParent p = bar.getParent();
            if (p instanceof ViewGroup vg) {
                vg.removeView(bar);
            }
        }
        if (cancelButtonRef.get() == null && pauseButtonRef.get() == null) {
            detachRootAttachListener();
        }
    }

    private void onPauseSafetyTimeout() {
        if (pausedBarRef.get() == null) return;
        Object owner = pausedOwnerRef.get();
        BarState state = owner != null ? readState(owner) : pausedLastState;
        if (!leftListeningSincePause || state == BarState.WAITING || state == BarState.LISTENING) {
            clearPausedBar();
            if (owner != null) {
                sync(owner);
            }
        }
    }

    private void onResumeClicked(View button) {
        button.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
        PausedBarLayout bar = pausedBarRef.get();
        if (bar == null) return;
        Object owner = pausedOwnerRef.get();
        BarState state = owner != null ? readState(owner) : pausedLastState;

        if (!isBusyForResume(state)) {
            clearPausedBar();
            invokeToggle();
            return;
        }

        if (resumePending) return;
        resumePending = true;
        resumeTriggerScheduled = false;
        bar.setResumePendingVisual(true);
        mainHandler.removeCallbacks(resumeTimeoutRunnable);
        mainHandler.postDelayed(resumeTimeoutRunnable, RESUME_TIMEOUT_MS);
    }

    private void onResumeTrigger() {
        resumeTriggerScheduled = false;
        if (!resumePending || pausedBarRef.get() == null) return;
        Object owner = pausedOwnerRef.get();
        BarState state = owner != null ? readState(owner) : pausedLastState;
        if (isBusyForResume(state)) {
            return;
        }
        clearPausedBar();
        invokeToggle();
    }

    private void onResumeTimeout() {
        if (!resumePending) return;
        resumePending = false;
        resumeTriggerScheduled = false;
        mainHandler.removeCallbacks(resumeTriggerRunnable);
        PausedBarLayout bar = pausedBarRef.get();
        if (bar != null) {
            bar.setResumePendingVisual(false);
        }
    }

    private void onDoneClicked(View button) {
        button.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
        Object owner = pausedOwnerRef.get();
        clearPausedBar();
        // The last words may still be on their way: the bar below gets its × back.
        if (owner != null) sync(owner);
    }

    private static boolean isBusyForResume(BarState state) {
        return state == BarState.WAITING
                || state == BarState.LISTENING
                || state == BarState.PROCESSING
                || state == BarState.RETRYING;
    }

    // ---------------------------------------------------------------- paused overlay

    private static final class PausedBarLayout extends BarOverlay {
        private final Spot resumeSpot;
        private final Spot doneSpot;
        private final TextView label;
        private final BarIcon resumeButton;
        private final BarIcon doneButton;

        PausedBarLayout(Context context, int color, Spot resumeSpot, Spot doneSpot,
                OnClickListener onResume, OnClickListener onDone) {
            super(context);
            this.resumeSpot = resumeSpot;
            this.doneSpot = doneSpot;

            int maxSide = BarIcon.dp(context, 44f);

            label = new TextView(context);
            label.setText(BarIcon.label(context, "Paused"));
            label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
            label.setTextColor(color);
            label.setSingleLine(true);
            label.setEllipsize(TextUtils.TruncateAt.END);
            label.setGravity(Gravity.CENTER);
            label.setClickable(false);
            label.setFocusable(false);
            addView(label, new LayoutParams(
                    LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER));

            resumeButton = BarIcon.createIconButton(context, BarIcon.Symbol.RESUME, "Resume");
            resumeButton.setIconColor(color);
            resumeButton.setOnClickListener(onResume);
            addView(resumeButton, new LayoutParams(maxSide, maxSide, Gravity.TOP | Gravity.LEFT));

            doneButton = BarIcon.createIconButton(context, BarIcon.Symbol.DONE, "Done");
            doneButton.setIconColor(color);
            doneButton.setOnClickListener(onDone);
            addView(doneButton, new LayoutParams(maxSide, maxSide, Gravity.TOP | Gravity.LEFT));
        }

        void setResumePendingVisual(boolean pending) {
            resumeButton.setAlpha(pending ? 0.4f : 1f);
        }

        @Override
        protected void layoutOverlay(int barW, int barH) {
            if (barW <= 0 || barH <= 0) return;
            int side = iconSide(getContext(), barH);
            int resumeLeft = placeIcon(resumeButton, barW, barH, resumeSpot);
            int doneLeft = placeIcon(doneButton, barW, barH, doneSpot);
            layoutLabel(barW, resumeLeft, resumeLeft + side, doneLeft, doneLeft + side);
        }

        private void layoutLabel(int barW, int l1, int r1, int l2, int r2) {
            if (!(label.getLayoutParams() instanceof LayoutParams lp)) return;
            int firstL = Math.min(l1, l2);
            int firstR = l1 <= l2 ? r1 : r2;
            int secondL = Math.max(l1, l2);
            int secondR = l1 <= l2 ? r2 : r1;
            int gap = BarIcon.dp(getContext(), 8f);
            CharSequence text = label.getText();
            int textW = text == null ? 0
                    : (int) Math.ceil(label.getPaint().measureText(text, 0, text.length()));

            int centerLeft = (barW - textW) / 2;
            int centerRight = centerLeft + textW;
            boolean fitsWholeBar = centerLeft >= gap
                    && centerRight <= barW - gap
                    && (centerRight + gap <= firstL || centerLeft >= firstR + gap)
                    && (centerRight + gap <= secondL || centerLeft >= secondR + gap);

            int wantGravity;
            int wantWidth;
            int wantLeftMargin;
            if (fitsWholeBar) {
                wantGravity = Gravity.CENTER;
                wantWidth = LayoutParams.WRAP_CONTENT;
                wantLeftMargin = 0;
            } else {
                // Pick the widest horizontal interval clear of both icons by at least 8dp.
                int bestStart = gap;
                int bestWidth = Math.max(0, firstL - gap - gap);

                int midStart = firstR + gap;
                int midWidth = Math.max(0, secondL - gap - midStart);
                if (midWidth > bestWidth) {
                    bestStart = midStart;
                    bestWidth = midWidth;
                }

                int rightStart = secondR + gap;
                int rightWidth = Math.max(0, barW - gap - rightStart);
                if (rightWidth > bestWidth) {
                    bestStart = rightStart;
                    bestWidth = rightWidth;
                }

                wantGravity = Gravity.CENTER_VERTICAL | Gravity.LEFT;
                wantWidth = bestWidth;
                wantLeftMargin = bestStart;
            }

            if (lp.gravity != wantGravity || lp.width != wantWidth || lp.leftMargin != wantLeftMargin) {
                lp.gravity = wantGravity;
                lp.width = wantWidth;
                lp.leftMargin = wantLeftMargin;
                label.setLayoutParams(lp);
            }
        }
    }
}
