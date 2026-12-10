package io.github.leekin2.xgboard;

import android.content.Context;
import android.content.ContextWrapper;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.res.Resources;
import android.inputmethodservice.InputMethodService;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import java.io.File;
import java.lang.reflect.Array;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Gboard extras ported from jasonwu1994/Gboard-patches (GPL-3.0) to runtime hooks:
 * hidden feature flags, swipe down to dismiss, Shift + Backspace forward delete.
 * Every lookup is done by shape or by stable strings, never by obfuscated names, and every
 * failure leaves Gboard stock.
 */
final class GboardExtras {
    private final XGboardModule module;
    private final SharedPreferences prefs;

    GboardExtras(XGboardModule module, SharedPreferences prefs) {
        this.module = module;
        this.prefs = prefs;
    }

    private boolean on(String key) {
        try { return prefs != null && prefs.getBoolean(key, false); } catch (Throwable t) { return false; }
    }

    void install(ClassLoader loader, ApplicationInfo app) {
        Map<String, Object> flags = new HashMap<>();
        if (on(Prefs.GRAMMAR)) flags.put("enable_grammar_checker", Boolean.TRUE);
        if (on(Prefs.INLINE)) flags.put("enable_inline_suggestions_on_client_side", Boolean.TRUE);
        if (on(Prefs.KEY_SHAPE)) flags.put("more_pill_keys", Boolean.TRUE);
        if (on(Prefs.TRACKPAD)) {
            flags.put("free_cursor", Boolean.TRUE);
            flags.put("free_cursor_lock_mode", Boolean.TRUE);
        }
        if (on(Prefs.CLOSE_SUGGESTIONS)) flags.put("enable_close_proactive_suggestions_access_point", Boolean.TRUE);
        if (on(Prefs.BT_MIC)) flags.put("enable_use_bluetooth_setting", Boolean.TRUE);
        if (on(Prefs.HAPTICS)) flags.put("vibration_effect_min_sdk", 30L);
        if (!flags.isEmpty()) {
            try {
                hookFlags(loader, app, flags);
            } catch (Throwable failure) {
                module.error("hidden flags unavailable", failure);
            }
        }
        if (on(Prefs.TRACKPAD)) {
            try {
                hookScrubPreference();
            } catch (Throwable failure) {
                module.error("trackpad preference unavailable", failure);
            }
        }
        try {
            hookBottomPadding(loader);
            hookPaddingRefresh(loader);
        } catch (Throwable failure) {
            module.error("bottom padding unavailable", failure);
        }
        if (on(Prefs.SWIPE_DISMISS)) {
            try {
                hookSwipeDismiss(loader);
                module.info("swipe dismiss ready");
            } catch (Throwable failure) {
                module.error("swipe dismiss unavailable", failure);
            }
        }
        if (on(Prefs.SHIFT_DELETE)) {
            try {
                hookShiftDelete(loader);
                module.info("shift delete ready");
            } catch (Throwable failure) {
                module.error("shift delete unavailable", failure);
            }
        }
    }

    // ---------------------------------------------------------------- hidden flags

    private void hookFlags(ClassLoader loader, ApplicationInfo app, Map<String, Object> overrides) throws Exception {
        Method getter = flagGetter(loader, app);
        Field name = null;
        for (Field f : getter.getDeclaringClass().getDeclaredFields()) {
            if (Modifier.isStatic(f.getModifiers()) || f.getType() != String.class) continue;
            if (name != null) throw new IllegalStateException("flag name field is ambiguous");
            name = f;
        }
        if (name == null) throw new IllegalStateException("flag name field missing");
        name.setAccessible(true);
        Field nameField = name;
        module.hook(getter, chain -> {
            Object result = chain.proceed();
            if (!(result instanceof Boolean) && !(result instanceof Long)) return result;
            Object key = nameField.get(chain.getThisObject());
            Object forced = key == null ? null : overrides.get(key);
            if (forced == null) return result;
            if (forced instanceof Boolean) return Boolean.FALSE.equals(result) ? forced : result;
            // Haptics: Gboard keeps intensity control off by asking for an impossible SDK (1024).
            return Long.valueOf(1024L).equals(result) ? forced : result;
        });
        module.info("hidden flags ready: " + overrides.keySet() + " via "
                + getter.getDeclaringClass().getName() + "." + getter.getName());
    }

    /**
     * The flag value getter: no arguments, returns Object, throws "Invalid flag: ". Cached per APK in
     * device-protected storage (Gboard can start before unlock); a failed search is cached too, so a
     * Gboard update that breaks it does not rescan the whole APK on every start. Only the main
     * process searches; other processes use the cache.
     */
    private Method flagGetter(ClassLoader loader, ApplicationInfo app) throws Exception {
        File apk = new File(app.sourceDir);
        String stamp = apk.length() + ":" + apk.lastModified() + ":" + BuildConfig.VERSION_NAME;
        String dir = app.deviceProtectedDataDir != null ? app.deviceProtectedDataDir : app.dataDir;
        File cache = new File(dir, "files/xgboard_flag_getter");
        try {
            String[] saved = new String(Files.readAllBytes(cache.toPath()), StandardCharsets.UTF_8).split("\n");
            if (saved.length >= 2 && saved[0].equals(stamp) && saved[1].equals("FAIL")) {
                throw new IllegalStateException("flag getter search failed earlier for this Gboard version");
            }
            if (saved.length == 3 && saved[0].equals(stamp)) {
                Method m = loader.loadClass(saved[1]).getDeclaredMethod(saved[2]);
                if (m.getReturnType() == Object.class) return m;
            }
        } catch (IllegalStateException known) {
            throw known;
        } catch (Throwable ignored) {
            // Search again below.
        }
        String process = android.app.Application.getProcessName();
        if (process != null && !process.equals(app.processName != null ? app.processName : app.packageName)) {
            throw new IllegalStateException("no cached flag getter in " + process);
        }
        Method found;
        try {
            found = searchFlagGetter(loader, app.sourceDir);
        } catch (Throwable failure) {
            // Only a real "not found / ambiguous" answer is cached; a passing error is retried next start.
            String message = String.valueOf(failure.getMessage());
            if (failure instanceof IllegalStateException && message.startsWith("flag ")) {
                save(cache, stamp + "\nFAIL\n" + failure);
            }
            throw failure instanceof Exception e ? e : new IllegalStateException(failure);
        }
        save(cache, stamp + "\n" + found.getDeclaringClass().getName() + "\n" + found.getName());
        return found;
    }

    /** Writes through a temporary file and a rename, so a reader never sees half a cache. */
    private static void save(File cache, String text) {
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

    private static Method searchFlagGetter(ClassLoader loader, String apk) throws Exception {
        System.loadLibrary("dexkit");
        Class<?> bridgeType = Class.forName("org.luckypray.dexkit.DexKitBridge");
        Object companion = bridgeType.getField("Companion").get(null);
        Object bridge = companion.getClass().getMethod("create", String.class).invoke(companion, apk);
        if (bridge == null) throw new IllegalStateException("DexKit unavailable");
        try {
            Class<?> matcherType = Class.forName("org.luckypray.dexkit.query.matchers.MethodMatcher");
            Object matcher = matcherType.getMethod("create").invoke(null);
            matcher = matcherType.getMethod("usingStrings", java.util.Collection.class)
                    .invoke(matcher, Collections.singletonList("Invalid flag: "));
            matcher = matcherType.getMethod("returnType", String.class).invoke(matcher, "java.lang.Object");
            Class<?> findType = Class.forName("org.luckypray.dexkit.query.FindMethod");
            Object find = findType.getMethod("create").invoke(null);
            find = findType.getMethod("matcher", matcherType).invoke(find, matcher);
            List<?> results = (List<?>) bridgeType.getMethod("findMethod", findType).invoke(bridge, find);
            Method found = null;
            for (Object data : results) {
                Method m = (Method) data.getClass().getMethod("getMethodInstance", ClassLoader.class)
                        .invoke(data, loader);
                if (m.getParameterCount() != 0 || Modifier.isStatic(m.getModifiers())) continue;
                if (found != null && !found.getDeclaringClass().equals(m.getDeclaringClass())) {
                    throw new IllegalStateException("flag getter is ambiguous: " + found + ", " + m);
                }
                found = m;
            }
            if (found == null) throw new IllegalStateException("flag getter not found");
            return found;
        } finally {
            try { bridgeType.getMethod("close").invoke(bridge); } catch (Throwable ignored) { }
        }
    }

    /** Cursor trackpad also needs Gboard's "enable_scrub_move" preference. */
    private void hookScrubPreference() throws Exception {
        Class<?> impl = Class.forName("android.app.SharedPreferencesImpl");
        Method get = impl.getDeclaredMethod("getBoolean", String.class, boolean.class);
        module.hook(get, chain -> {
            Object result = chain.proceed();
            return "enable_scrub_move".equals(chain.getArg(0)) && Boolean.FALSE.equals(result) ? Boolean.TRUE : result;
        });
    }

    // ---------------------------------------------------------------- bottom padding

    private static final int BASE_PADDING = 0x7f0b5a01, LAST_PADDING = 0x7f0b5a02, WATCHED = 0x7f0b5a03;

    /** Raises the whole keyboard by the "bottom space" setting (dp), read again on every attach. */
    private void hookBottomPadding(ClassLoader loader) throws Exception {
        Class<?> view = loader.loadClass(INPUT_VIEW);
        for (java.lang.reflect.Constructor<?> c : view.getDeclaredConstructors()) {
            module.hook(c, chain -> {
                Object result = chain.proceed();
                // Chained constructors run this more than once for the same view.
                if (chain.getThisObject() instanceof View v && v.getTag(WATCHED) == null) {
                    v.setTag(WATCHED, Boolean.TRUE);
                    synchronized (inputViews) { inputViews.put(v, Boolean.TRUE); }
                    v.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                        @Override public void onViewAttachedToWindow(View view) { pad(view); }
                        @Override public void onViewDetachedFromWindow(View view) { }
                    });
                }
                return result;
            });
        }
    }

    private final Map<View, Boolean> inputViews = new WeakHashMap<>();

    /** Each time the keyboard shows, so a changed setting applies without restarting Gboard. */
    private void hookPaddingRefresh(ClassLoader loader) throws Exception {
        module.hook(imeMethod(loader, "onWindowShown"), chain -> {
            Object result = chain.proceed();
            java.util.List<View> views;
            synchronized (inputViews) { views = new java.util.ArrayList<>(inputViews.keySet()); }
            for (View v : views) if (v.isAttachedToWindow()) pad(v);
            return result;
        });
    }

    /** Gboard's own override (it may not call through to InputMethodService). */
    private static Method imeMethod(ClassLoader loader, String name) throws Exception {
        return loader.loadClass(XGboardModule.GBOARD_SERVICE).getMethod(name);
    }

    private void pad(View v) {
        int dp;
        try { dp = prefs == null ? 0 : prefs.getInt(Prefs.BOTTOM_PADDING, 0); } catch (Throwable t) { dp = 0; }
        Object last = v.getTag(LAST_PADDING);
        // Never used: leave Gboard's own padding alone.
        if (dp <= 0 && last == null) return;
        int current = v.getPaddingBottom();
        Object saved = v.getTag(BASE_PADDING);
        // If Gboard changed the padding since we last wrote it (rotation, insets, one-handed mode),
        // its new value is the base.
        int base = last instanceof Integer l && current == l && saved instanceof Integer i ? i : current;
        int px = Math.round(Math.max(0, Math.min(64, dp)) * v.getResources().getDisplayMetrics().density);
        v.setTag(BASE_PADDING, base);
        v.setTag(LAST_PADDING, base + px);
        if (current != base + px) {
            v.setPadding(v.getPaddingLeft(), v.getPaddingTop(), v.getPaddingRight(), base + px);
        }
    }

    // ---------------------------------------------------------------- swipe down to dismiss

    private static final String HOLDER =
            "com.google.android.libraries.inputmethod.keyboard.impl.KeyboardViewHolder";
    private final Map<View, Swipe> swipes = new WeakHashMap<>();
    private final ThreadLocal<Boolean> cancelling = ThreadLocal.withInitial(() -> false);
    private int headerId;

    private void hookSwipeDismiss(ClassLoader loader) throws Exception {
        Method dispatch = ownDispatch(loader.loadClass(HOLDER));
        module.hook(dispatch, chain -> {
            View holder = (View) chain.getThisObject();
            MotionEvent event = (MotionEvent) chain.getArg(0);
            if (onHeaderTouch(holder, event)) return true;
            return chain.proceed();
        });
    }

    private boolean onHeaderTouch(View holder, MotionEvent event) {
        if (holder == null || event == null || !isHeader(holder) || cancelling.get()) return false;
        Swipe swipe = swipes.get(holder);
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            if (swipe == null) swipes.put(holder, swipe = new Swipe());
            swipe.begin(holder.isShown() && inside(holder, event), event.getPointerId(0),
                    event.getRawX(), event.getRawY(), event.getDownTime());
            return false;
        }
        if (swipe == null) return false;
        if (action == MotionEvent.ACTION_POINTER_DOWN) {
            if (swipe.consumed) return true;
            swipe.reset();
            return false;
        }
        if (action == MotionEvent.ACTION_CANCEL || action == MotionEvent.ACTION_UP) {
            boolean consumed = swipe.consumed;
            swipe.reset();
            return consumed;
        }
        if (action != MotionEvent.ACTION_MOVE || swipe.pointer < 0) return swipe.consumed;
        if (!holder.isShown()) {
            swipe.reset();
            return false;
        }
        if (swipe.consumed) return true;
        int index = event.findPointerIndex(event.getPointerId(0));
        if (event.getPointerCount() != 1 || index < 0) {
            swipe.reset();
            return false;
        }
        float density = holder.getResources().getDisplayMetrics().density;
        float slop = ViewConfiguration.get(holder.getContext()).getScaledTouchSlop();
        if (!swipe.move(event.getPointerId(index), event.getRawX(), event.getRawY(), density, slop,
                event.getEventTime(), ViewConfiguration.getLongPressTimeout())) {
            return false;
        }
        MotionEvent cancel = MotionEvent.obtain(event);
        cancel.setAction(MotionEvent.ACTION_CANCEL);
        cancelling.set(true);
        try {
            holder.dispatchTouchEvent(cancel);
        } finally {
            cancelling.remove();
            cancel.recycle();
        }
        InputMethodService ime = service(holder.getContext());
        if (ime != null) ime.requestHideSelf(0);
        return true;
    }

    private boolean isHeader(View holder) {
        if (headerId != 0) return holder.getId() == headerId;
        if (holder.getId() == View.NO_ID) return false;
        try {
            if ("keyboard_header_view_holder".equals(holder.getResources().getResourceEntryName(holder.getId()))) {
                headerId = holder.getId();
                return true;
            }
        } catch (Resources.NotFoundException ignored) {
            // Not the header.
        }
        return false;
    }

    private static boolean inside(View v, MotionEvent e) {
        int[] at = new int[2];
        v.getLocationOnScreen(at);
        float x = e.getRawX(), y = e.getRawY();
        return v.getWidth() > 0 && v.getHeight() > 0 && x >= at[0] && x < at[0] + v.getWidth()
                && y >= at[1] && y < at[1] + v.getHeight();
    }

    private static InputMethodService service(Context context) {
        Context current = context;
        while (current instanceof ContextWrapper wrapper) {
            if (current instanceof InputMethodService ims) return ims;
            Context base = wrapper.getBaseContext();
            if (base == null || base == current) break;
            current = base;
        }
        return null;
    }

    /** Downward swipe on the toolbar: 48dp, mostly vertical, started within 300ms, done in 500ms. */
    private static final class Swipe {
        int pointer = -1;
        float downX, downY;
        long downTime;
        boolean leftSlop, consumed;

        void begin(boolean admitted, int id, float x, float y, long time) {
            reset();
            if (admitted && id >= 0) {
                pointer = id;
                downX = x;
                downY = y;
                downTime = time;
            }
        }

        boolean move(int id, float x, float y, float density, float slop, long time, long longPress) {
            if (id != pointer || consumed) return false;
            float dx = Math.abs(x - downX), dy = y - downY;
            slop = Math.max(slop, 0f);
            if (dy < -slop || (dx > slop && dx > dy)) {
                reset();
                return false;
            }
            if (time > 0 && downTime > 0 && time >= downTime) {
                long elapsed = time - downTime;
                long timeout = longPress > 0 ? Math.min(longPress, 300L) : 300L;
                if (elapsed > 500L) {
                    reset();
                    return false;
                }
                boolean still = dx <= slop && Math.abs(dy) <= slop;
                if (still || !leftSlop) {
                    if (elapsed >= timeout) {
                        reset();
                        return false;
                    }
                    if (!still) leftSlop = true;
                }
            }
            if (dy >= 48f * (density > 0 ? density : 1f) && dy >= dx * 1.2f) {
                consumed = true;
                return true;
            }
            return false;
        }

        void reset() {
            pointer = -1;
            downTime = 0;
            leftSlop = false;
            consumed = false;
        }
    }

    // ---------------------------------------------------------------- Shift + Backspace

    private static final String SOFT_KEY_DEF = "com.google.android.libraries.inputmethod.metadata.SoftKeyDef";
    private static final String INPUT_VIEW = "com.google.android.libraries.inputmethod.inputview.InputView";
    private static final int SHIFT_DOWN = -0x2730, SHIFT_UP = -0x2731;
    private volatile boolean shiftHeld;
    private EventShape shape;

    private void hookShiftDelete(ClassLoader loader) throws Exception {
        Method entry = null;
        for (Class<?> c = loader.loadClass("com.android.inputmethod.latin.LatinIME");
                c != null && c != InputMethodService.class; c = c.getSuperclass()) {
            for (Method m : c.getDeclaredMethods()) {
                if (m.getReturnType() != void.class || m.getParameterCount() != 1
                        || Modifier.isStatic(m.getModifiers()) || !isEvent(m.getParameterTypes()[0])) continue;
                if (entry != null) throw new IllegalStateException("input entry is ambiguous: " + entry + ", " + m);
                entry = m;
            }
        }
        if (entry == null) throw new IllegalStateException("input entry not found");
        shape = new EventShape(entry.getParameterTypes()[0]);
        module.hook(entry, chain -> {
            Object event = chain.getArg(0);
            Object mapped = remap(event);
            if (mapped == event) return chain.proceed();
            Object[] args = chain.getArgs().toArray();
            args[0] = mapped;
            return chain.proceed(args);
        });
        // A hidden keyboard cannot still have Shift held down.
        module.hook(imeMethod(loader, "onWindowHidden"), chain -> {
            shiftHeld = false;
            return chain.proceed();
        });
        Method touch = ownDispatch(loader.loadClass(INPUT_VIEW));
        module.hook(touch, chain -> {
            MotionEvent e = (MotionEvent) chain.getArg(0);
            if (shiftHeld && e != null && (e.getActionMasked() == MotionEvent.ACTION_DOWN
                    || e.getActionMasked() == MotionEvent.ACTION_CANCEL)) {
                shiftHeld = false;
            }
            return chain.proceed();
        });
    }

    /**
     * The view's own dispatchTouchEvent. If Gboard stops overriding it, getMethod would return
     * ViewGroup's, and hooking that would run for every touch of every view group in Gboard.
     */
    private static Method ownDispatch(Class<?> view) throws NoSuchMethodException {
        Method m = view.getMethod("dispatchTouchEvent", MotionEvent.class);
        if (m.getDeclaringClass().getName().startsWith("android.")) {
            throw new NoSuchMethodException(view.getName() + " no longer overrides dispatchTouchEvent");
        }
        return m;
    }

    private static boolean isEvent(Class<?> type) {
        boolean softKey = false, key = false;
        for (Field f : type.getDeclaredFields()) {
            if (Modifier.isStatic(f.getModifiers())) continue;
            if (f.getType().getName().equals(SOFT_KEY_DEF)) softKey = true;
            if (f.getType() == KeyEvent.class) key = true;
        }
        return softKey && key;
    }

    private Object remap(Object event) {
        EventShape s = shape;
        if (s == null || event == null || event.getClass() != s.type) return event;
        try {
            Object data = s.entries.get(event);
            if (data == null || Array.getLength(data) != 1) return event;
            Object entry = Array.get(data, 0);
            if (entry == null || s.hardware.get(event) != null || s.metadata.get(event) == null
                    || s.payload.get(entry) != null) return event;
            Object kind = s.action.get(event);
            if (!(kind instanceof Enum<?> action)) return event;
            int code = s.code.getInt(entry);
            String a = action.name();
            if (code == SHIFT_DOWN && "DOWN".equals(a)) shiftHeld = true;
            if (code == SHIFT_UP && "UP".equals(a)) shiftHeld = false;
            // PRESS deletes once; holding Delete repeats with a long-press / repeat action.
            boolean deletes = "PRESS".equals(a) || a.contains("REPEAT") || a.contains("LONG");
            if (!shiftHeld || code != KeyEvent.KEYCODE_DEL || !deletes) return event;
            Object replacement = s.entry.newInstance(KeyEvent.KEYCODE_FORWARD_DEL, s.intention.get(entry), null,
                    s.flags.getInt(entry));
            Object copy = s.copy.invoke(null, event);
            Object array = Array.newInstance(s.entryType, 1);
            Array.set(array, 0, replacement);
            s.entries.set(copy, array);
            return copy;
        } catch (Throwable failure) {
            shape = null;
            module.error("shift delete disabled", failure);
            return event;
        }
    }

    /** Gboard's key event, resolved by field and constructor shape (same rules as Gboard-patches). */
    private static final class EventShape {
        final Class<?> type, entryType;
        final Field action, entries, metadata, hardware, code, intention, payload, flags;
        final Constructor<?> entry;
        final Method copy;

        EventShape(Class<?> event) throws Exception {
            type = event;
            action = unique(event, f -> f.getType().isEnum() && names(f.getType()).containsAll(Set.of("DOWN", "UP", "PRESS")));
            entries = unique(event, f -> f.getType().isArray() && ctor(f.getType().getComponentType()) != null);
            entryType = entries.getType().getComponentType();
            entry = ctor(entryType);
            Class<?> intentionType = entry.getParameterTypes()[1];
            metadata = unique(event, f -> f.getType().getName().equals(SOFT_KEY_DEF));
            hardware = unique(event, f -> f.getType() == KeyEvent.class);
            intention = unique(entryType, f -> f.getType() == intentionType);
            payload = unique(entryType, f -> f.getType() == Object.class);
            Object probe = entry.newInstance(0x5a17, null, null, 0x2b3c);
            code = unique(entryType, f -> f.getType() == int.class && f.getInt(probe) == 0x5a17);
            flags = unique(entryType, f -> f.getType() == int.class && f.getInt(probe) == 0x2b3c);
            Method found = null;
            for (Method m : event.getDeclaredMethods()) {
                if (Modifier.isStatic(m.getModifiers()) && m.getReturnType() == event
                        && m.getParameterCount() == 1 && m.getParameterTypes()[0] == event) {
                    if (found != null) throw new IllegalStateException("event copy is ambiguous");
                    found = m;
                }
            }
            if (found == null) throw new IllegalStateException("event copy missing");
            found.setAccessible(true);
            copy = found;
        }

        private static Set<String> names(Class<?> enumType) {
            Set<String> out = new HashSet<>();
            for (Object c : enumType.getEnumConstants()) out.add(((Enum<?>) c).name());
            return out;
        }

        private static Constructor<?> ctor(Class<?> type) {
            Constructor<?> found = null;
            for (Constructor<?> c : type.getDeclaredConstructors()) {
                Class<?>[] p = c.getParameterTypes();
                if (p.length == 4 && p[0] == int.class && p[1].isEnum() && p[2] == Object.class && p[3] == int.class) {
                    if (found != null) return null;
                    found = c;
                }
            }
            if (found != null) found.setAccessible(true);
            return found;
        }

        private interface Shape {
            boolean matches(Field f) throws Exception;
        }

        private static Field unique(Class<?> owner, Shape shape) throws Exception {
            Field found = null;
            for (Field f : owner.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers())) continue;
                f.setAccessible(true);
                if (!shape.matches(f)) continue;
                if (found != null) throw new NoSuchFieldException("ambiguous field in " + owner.getName());
                found = f;
            }
            if (found == null) throw new NoSuchFieldException("field missing in " + owner.getName());
            return found;
        }
    }
}
