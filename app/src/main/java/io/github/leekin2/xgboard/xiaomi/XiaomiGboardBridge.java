package io.github.leekin2.xgboard.xiaomi;

import android.app.Dialog;
import android.content.Context;
import android.inputmethodservice.InputMethodService;
import android.os.Parcelable;
import android.os.SystemClock;
import android.util.Log;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.inputmethod.EditorInfo;
import android.widget.TextView;
import java.lang.ref.WeakReference;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Future;

/**
 * Pure-Java reflection bridge for Gboard internal key events, extensions (Translate),
 * native language switching, and undo/redo stack inspection.
 */
final class XiaomiGboardBridge {
    static final String GBOARD_PKG = "com.google.android.inputmethod.latin";
    static final String TRANSLATE_EXT = "com.google.android.apps.inputmethod.libs.translate.ITranslateUiExtension";
    static final int KEYCODE_DICTATE = 319;
    static final int KEYCODE_EMOJI_PICKER = 317;
    static final int KEYCODE_LANGUAGE_SWITCH = 204;

    private static final int GBOARD_SWITCH_LANGUAGE = -10011;
    private static final int GBOARD_UNDO = -10045;
    private static final int GBOARD_OPEN_EXTENSION = -10058;
    private static final int GBOARD_CLOSE_EXTENSION = -10060;
    private static final int GBOARD_REDO = -10147;
    private static final String MODULE_MANAGER = "com.google.android.libraries.inputmethod.module.ModuleManager";

    private static final Object LOCK = new Object();

    private static WeakReference<InputMethodService> sLastIms = new WeakReference<>(null);
    private static ClassLoader sEventLoader;
    private static long sEventRetryMs;
    private static Method sSink;
    private static Method sFactory;
    private static Constructor<?> sKeyData;
    private static WeakReference<Object> sManager = new WeakReference<>(null);
    private static Field sWrapperClass;
    private static final List<Field> sSlots = new ArrayList<>();
    private static final Set<Field> sStale = new HashSet<>();

    private static ClassLoader sUndoLoader;
    private static WeakReference<Object> sUndoInfo = new WeakReference<>(null);
    private static long sUndoRetry;
    private static Class<?> sUndoImpl;
    private static Field sUndoStackF;
    private static Field sUndoTask;
    private static Method sUndoObj;
    private static Field sUndoList;
    private static Field sUndoIdx;

    private XiaomiGboardBridge() { }

    static boolean isGboard(InputMethodService ims) {
        return ims != null && GBOARD_PKG.equals(ims.getPackageName());
    }

    private static void syncImsInstance(InputMethodService ims) {
        if (ims == null) return;
        synchronized (LOCK) {
            InputMethodService prev = sLastIms.get();
            if (prev != ims) {
                sLastIms = new WeakReference<>(ims);
                // Clear instance-scoped references so recreated LatinIME instances never use dead managers.
                sManager = new WeakReference<>(null);
                sWrapperClass = null;
                sSlots.clear();
                sStale.clear();
                sUndoInfo = new WeakReference<>(null);
                sUndoRetry = 0L;
            }
        }
    }

    static boolean sendImeKey(InputMethodService ims, int keyCode) {
        if (ims == null) return false;
        try {
            long now = SystemClock.uptimeMillis();
            KeyEvent down = new KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0, 0, -1, 0, 0, 257);
            KeyEvent up = new KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0, 0, -1, 0, 0, 257);
            return ims.onKeyDown(keyCode, down) | ims.onKeyUp(keyCode, up);
        } catch (Throwable t) {
            Log.w(XiaomiEngineConfig.TAG, "sendImeKey " + keyCode, t);
            return false;
        }
    }

    static boolean switchLanguage(InputMethodService ims) {
        if (!isGboard(ims)) return false;
        syncImsInstance(ims);
        return findEventPath(ims) && sendCode(ims, GBOARD_SWITCH_LANGUAGE, null);
    }

    /**
     * Reads Gboard's spacebar signature (combining contentDescription and inner language label)
     * for lightweight verification of whether {@code -10011} switched languages.
     */
    static String readSpacebarLanguageSignature(InputMethodService ims) {
        if (!isGboard(ims)) return null;
        try {
            Dialog dlg = ims.getWindow();
            Window win = dlg != null ? dlg.getWindow() : null;
            View decor = win != null ? win.getDecorView() : null;
            if (decor == null) return null;
            View root = decor.findViewById(android.R.id.inputArea);
            if (root == null) root = decor;
            return findSpaceKeyDescription(root, 0);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static boolean isSpaceKeyView(View view) {
        Object tag = view.getTag();
        if (tag != null) {
            String ts = tag.toString();
            if (!ts.contains("backspace")
                    && (ts.contains(".space_bar") || ts.contains(".for-space-bar")
                    || ts.contains(".for-space-key") || ts.contains("key_pos_space"))) {
                return true;
            }
        }
        int id = view.getId();
        if (id != View.NO_ID && id != 0) {
            try {
                String entry = view.getResources().getResourceEntryName(id);
                if (entry != null && !entry.contains("backspace")
                        && (entry.equals("key_pos_space") || entry.endsWith("_space") || entry.equals("space"))) {
                    return true;
                }
            } catch (Throwable ignored) { }
        }
        return false;
    }

    private static String findSpaceLabelText(View view, int depth) {
        if (view == null || depth > 6 || view.getVisibility() != View.VISIBLE) return null;
        if (view instanceof TextView tv) {
            Object tag = tv.getTag();
            boolean isSpaceLabel = tag != null && tag.toString().contains(".label.for-space-key");
            CharSequence txt = tv.getText();
            if (txt != null && txt.length() > 0 && (isSpaceLabel || depth > 0)) {
                return txt.toString();
            }
        }
        if (view instanceof ViewGroup vg) {
            String fallback = null;
            for (int i = 0; i < vg.getChildCount(); i++) {
                View child = vg.getChildAt(i);
                if (child == null || child.getVisibility() != View.VISIBLE) continue;
                if (child instanceof TextView tv) {
                    Object tag = tv.getTag();
                    CharSequence txt = tv.getText();
                    if (txt != null && txt.length() > 0) {
                        if (tag != null && tag.toString().contains(".label.for-space-key")) {
                            return txt.toString();
                        }
                        if (fallback == null) fallback = txt.toString();
                    }
                } else if (child instanceof ViewGroup) {
                    String found = findSpaceLabelText(child, depth + 1);
                    if (found != null) return found;
                }
            }
            return fallback;
        }
        return null;
    }

    private static String findSpaceKeyDescription(View view, int depth) {
        if (view == null || depth > 22 || view.getVisibility() != View.VISIBLE || !view.isShown()) return null;
        if (isSpaceKeyView(view)) {
            CharSequence desc = view.getContentDescription();
            String descStr = desc != null && desc.length() > 0 ? desc.toString() : "";
            String labelStr = findSpaceLabelText(view, 0);
            if (labelStr == null) labelStr = "";
            if (!descStr.isEmpty() && !labelStr.isEmpty()) {
                return descStr + "|" + labelStr;
            }
            if (!labelStr.isEmpty()) return labelStr;
            if (!descStr.isEmpty()) return descStr;
        }
        if (view instanceof ViewGroup vg) {
            for (int i = 0; i < vg.getChildCount(); i++) {
                String found = findSpaceKeyDescription(vg.getChildAt(i), depth + 1);
                if (found != null) return found;
            }
        }
        return null;
    }

    static boolean canOpenExtension(InputMethodService ims, String extClass) {
        if (!isGboard(ims)) return false;
        syncImsInstance(ims);
        return extensionClass(ims, extClass) != null && findEventPath(ims);
    }

    static boolean openExtension(InputMethodService ims, String extClass) {
        syncImsInstance(ims);
        return sendExtensionEvent(ims, extClass, GBOARD_OPEN_EXTENSION);
    }

    static boolean toggleExtension(InputMethodService ims, String extClass) {
        try {
            syncImsInstance(ims);
            Class<?> cls = extensionClass(ims, extClass);
            if (cls == null || !findEventPath(ims)) return false;
            List<Field> held = slotsHolding(ims, cls);
            if (held.isEmpty()) {
                return sendExtensionEvent(ims, extClass, GBOARD_OPEN_EXTENSION);
            }
            if (!sendExtensionEvent(ims, extClass, GBOARD_CLOSE_EXTENSION)) {
                return false;
            }
            boolean closedAny = false;
            List<Field> stillHeld = new ArrayList<>();
            for (Field f : held) {
                if (holds(f, cls)) {
                    stillHeld.add(f);
                } else {
                    closedAny = true;
                }
            }
            if (closedAny && !stillHeld.isEmpty()) {
                synchronized (LOCK) {
                    sStale.addAll(stillHeld);
                }
            }
            return closedAny || sendExtensionEvent(ims, extClass, GBOARD_OPEN_EXTENSION);
        } catch (Throwable t) {
            Log.w(XiaomiEngineConfig.TAG, "toggleExtension " + extClass, t);
            return sendExtensionEvent(ims, extClass, GBOARD_OPEN_EXTENSION);
        }
    }

    static int undoState(InputMethodService ims, boolean redo) {
        try {
            syncImsInstance(ims);
            Object stack = undoStack(ims);
            if (stack == null) return -1;
            Field idxF;
            Field listF;
            synchronized (LOCK) {
                idxF = sUndoIdx;
                listF = sUndoList;
            }
            if (idxF == null || listF == null) return -1;
            Integer idx = (Integer) idxF.get(stack);
            Object listObj = listF.get(stack);
            if (idx != null && listObj instanceof List<?> list) {
                int size = list.size();
                if (idx >= 0 && idx < size) {
                    if (redo) {
                        if (idx + 1 < size) return 1;
                    } else if (idx >= 1) {
                        return 1;
                    }
                }
            }
            return 0;
        } catch (Throwable ignored) {
            return -1;
        }
    }

    static boolean undo(InputMethodService ims, boolean redo) {
        syncImsInstance(ims);
        if (undoState(ims, redo) < 0 || !findEventPath(ims)) return false;
        return sendCode(ims, redo ? GBOARD_REDO : GBOARD_UNDO, null);
    }

    private static Object undoStack(InputMethodService ims) throws Exception {
        if (!isGboard(ims)) return null;
        ClassLoader cl = ims.getClass().getClassLoader();
        Object info;
        Field taskF;
        Method objM;
        Class<?> implCls;
        Field stackF;
        synchronized (LOCK) {
            if (sUndoLoader != cl) {
                sUndoLoader = cl;
                sUndoInfo = new WeakReference<>(null);
                sUndoRetry = 0L;
            }
            info = sUndoInfo.get();
            if (info == null) {
                long now = SystemClock.uptimeMillis();
                if (now < sUndoRetry) return null;
                sUndoRetry = now + 5000L;
                if (!findUndoLocked(ims, cl)) return null;
                info = sUndoInfo.get();
            }
            taskF = sUndoTask;
            objM = sUndoObj;
            implCls = sUndoImpl;
            stackF = sUndoStackF;
        }
        if (info == null || taskF == null || objM == null || implCls == null || stackF == null) {
            return null;
        }
        try {
            Object task = taskF.get(info);
            if (task == null) return null;
            if (task instanceof Future<?> f) {
                if (f.isCancelled()) {
                    synchronized (LOCK) {
                        sUndoInfo = new WeakReference<>(null);
                        sUndoRetry = 0L;
                    }
                    return null;
                }
                if (!f.isDone()) return null;
            }
            Object moduleObj = objM.invoke(info);
            return implCls.isInstance(moduleObj) ? stackF.get(moduleObj) : null;
        } catch (Throwable t) {
            synchronized (LOCK) {
                sUndoInfo = new WeakReference<>(null);
                sUndoRetry = 0L;
            }
            return null;
        }
    }

    private static boolean findUndoLocked(InputMethodService ims, ClassLoader cl) throws Exception {
        Class<?> mmCls = Class.forName(MODULE_MANAGER, false, cl);
        Class<?> infoCls = Class.forName(MODULE_MANAGER + "$ModuleInfo", false, cl);
        Object mm = mmCls.getMethod("getInstance", Context.class).invoke(null, ims);
        if (mm == null) return false;

        Field taskF = infoCls.getDeclaredField("createModuleFutureTask");
        Method getObj = infoCls.getDeclaredMethod("getModuleObject");
        taskF.setAccessible(true);
        getObj.setAccessible(true);

        Field initInfoF = null;
        try {
            initInfoF = Class.forName(MODULE_MANAGER + "$ModuleInitListener", false, cl).getDeclaredField("moduleInfo");
            initInfoF.setAccessible(true);
        } catch (Throwable ignored) { }

        for (Field f : mmCls.getDeclaredFields()) {
            if (Modifier.isStatic(f.getModifiers())) continue;
            f.setAccessible(true);
            Object mapObj = f.get(mm);
            if (!(mapObj instanceof Map<?, ?> map)) continue;
            Object[] entries;
            try {
                entries = map.values().toArray();
            } catch (Throwable ignored) {
                continue;
            }
            for (Object rawEntry : entries) {
                try {
                    Object entry = rawEntry;
                    if (!infoCls.isInstance(entry) && initInfoF != null && initInfoF.getDeclaringClass().isInstance(entry)) {
                        entry = initInfoF.get(entry);
                    }
                    if (!infoCls.isInstance(entry)) continue;
                    Object task = taskF.get(entry);
                    if (!(task instanceof Future<?> fut) || !fut.isDone() || fut.isCancelled()) continue;
                    Object mod = getObj.invoke(entry);
                    if (mod == null) continue;
                    for (Field mf : mod.getClass().getDeclaredFields()) {
                        if (!Modifier.isStatic(mf.getModifiers()) && isUndoStackLocked(mf.getType())) {
                            mf.setAccessible(true);
                            sUndoImpl = mod.getClass();
                            sUndoStackF = mf;
                            sUndoTask = taskF;
                            sUndoObj = getObj;
                            sUndoInfo = new WeakReference<>(entry);
                            return true;
                        }
                    }
                } catch (Throwable ignored) { }
            }
        }
        return false;
    }

    private static boolean isUndoStackLocked(Class<?> cls) {
        if (cls.isPrimitive() || cls.isInterface()
                || cls.getName().startsWith("java.")
                || cls.getName().startsWith("android.")) {
            return false;
        }
        Field listF = null;
        Field idxF = null;
        boolean hasEditorInfo = false;
        for (Field f : cls.getDeclaredFields()) {
            if (Modifier.isStatic(f.getModifiers())) continue;
            Class<?> t = f.getType();
            if (t == Integer.class) {
                if (idxF != null) return false;
                idxF = f;
            } else if (t == EditorInfo.class) {
                hasEditorInfo = true;
            } else if (List.class.isAssignableFrom(t)) {
                if (listF != null) return false;
                listF = f;
            }
        }
        if (listF != null && idxF != null && hasEditorInfo) {
            listF.setAccessible(true);
            idxF.setAccessible(true);
            sUndoList = listF;
            sUndoIdx = idxF;
            return true;
        }
        return false;
    }

    private static boolean sendCode(InputMethodService ims, int code, Object data) {
        Constructor<?> keyDataCtor;
        Method factoryM;
        Method sinkM;
        synchronized (LOCK) {
            keyDataCtor = sKeyData;
            factoryM = sFactory;
            sinkM = sSink;
        }
        try {
            if (keyDataCtor == null || factoryM == null || sinkM == null) return false;
            Object keyData = keyDataCtor.newInstance(code, null, data, Integer.MAX_VALUE);
            Object event = factoryM.invoke(null, keyData);
            if (event == null) return false;
            sinkM.invoke(ims, event);
            return true;
        } catch (Throwable t) {
            Log.w(XiaomiEngineConfig.TAG, "sendCode " + code, t);
            // Allow rediscovery on next invocation in case Gboard updated or wrong sink was bound.
            synchronized (LOCK) {
                sSink = null;
                sFactory = null;
                sKeyData = null;
                sEventRetryMs = 0L;
            }
            return false;
        }
    }

    private static boolean sendExtensionEvent(InputMethodService ims, String extClass, int code) {
        Class<?> cls = extensionClass(ims, extClass);
        return cls != null && findEventPath(ims) && sendCode(ims, code, cls);
    }

    private static List<Field> slotsHolding(InputMethodService ims, Class<?> cls) throws Exception {
        List<Field> held = new ArrayList<>();
        if (findManager(ims)) {
            List<Field> snapshot;
            synchronized (LOCK) {
                snapshot = new ArrayList<>(sSlots.size());
                for (Field f : sSlots) {
                    if (!sStale.contains(f)) {
                        snapshot.add(f);
                    }
                }
            }
            for (Field f : snapshot) {
                if (holds(f, cls)) {
                    held.add(f);
                }
            }
        }
        return held;
    }

    private static boolean holds(Field field, Class<?> cls) throws Exception {
        Object mgr;
        Field wrapperF;
        synchronized (LOCK) {
            mgr = sManager.get();
            wrapperF = sWrapperClass;
        }
        if (mgr == null || wrapperF == null) return false;
        Object wrapper = field.get(mgr);
        return wrapper != null && wrapperF.get(wrapper) == cls;
    }

    private static boolean findManager(InputMethodService ims) throws Exception {
        syncImsInstance(ims);
        synchronized (LOCK) {
            if (sManager.get() != null) return true;
        }
        for (Class<?> c = ims.getClass(); c != null && c != InputMethodService.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (f.getType().isPrimitive() || Modifier.isStatic(f.getModifiers())) continue;
                f.setAccessible(true);
                Object candidate = f.get(ims);
                if (candidate == null || !hasFieldOfType(candidate.getClass(), MODULE_MANAGER)) continue;

                Map<Class<?>, List<Field>> grouped = new HashMap<>();
                for (Field sf : candidate.getClass().getDeclaredFields()) {
                    Class<?> st = sf.getType();
                    if (!Modifier.isStatic(sf.getModifiers()) && !st.isPrimitive()
                            && hasFieldOfType(st, MODULE_MANAGER) && singleClassField(st) != null) {
                        grouped.computeIfAbsent(st, k -> new ArrayList<>()).add(sf);
                    }
                }
                for (Map.Entry<Class<?>, List<Field>> entry : grouped.entrySet()) {
                    if (entry.getValue().size() >= 2) {
                        Field wrapperClassF = singleClassField(entry.getKey());
                        if (wrapperClassF == null) return false;
                        wrapperClassF.setAccessible(true);
                        for (Field sf : entry.getValue()) {
                            sf.setAccessible(true);
                        }
                        synchronized (LOCK) {
                            sManager = new WeakReference<>(candidate);
                            sWrapperClass = wrapperClassF;
                            sSlots.clear();
                            sStale.clear();
                            sSlots.addAll(entry.getValue());
                        }
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static boolean hasFieldOfType(Class<?> cls, String typeName) {
        if (cls.getName().startsWith("android.") || cls.getName().startsWith("java.")) return false;
        for (Field f : cls.getDeclaredFields()) {
            if (typeName.equals(f.getType().getName())) return true;
        }
        return false;
    }

    private static Field singleClassField(Class<?> cls) {
        Field found = null;
        for (Field f : cls.getDeclaredFields()) {
            if (f.getType() == Class.class && !Modifier.isStatic(f.getModifiers())) {
                if (found != null) return null;
                found = f;
            }
        }
        return found;
    }

    private static Class<?> extensionClass(InputMethodService ims, String name) {
        try {
            return Class.forName(name, false, ims.getClass().getClassLoader());
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static boolean findEventPath(InputMethodService ims) {
        if (ims == null) return false;
        syncImsInstance(ims);
        synchronized (LOCK) {
            ClassLoader cl = ims.getClass().getClassLoader();
            if (sEventLoader != cl) {
                sEventLoader = cl;
                sEventRetryMs = 0L;
                sFactory = null;
                sSink = null;
                sKeyData = null;
                sManager = new WeakReference<>(null);
                sWrapperClass = null;
                sSlots.clear();
                sStale.clear();
            }
            if (sSink != null && sFactory != null && sKeyData != null) return true;
            long now = SystemClock.uptimeMillis();
            if (now < sEventRetryMs) return false;
            sEventRetryMs = now + 3000L;
            try {
                for (Class<?> c = ims.getClass(); c != null && c != InputMethodService.class; c = c.getSuperclass()) {
                    for (Method m : c.getDeclaredMethods()) {
                        if (m.isSynthetic() || m.isBridge()
                                || m.getReturnType() != void.class
                                || !Modifier.isPublic(m.getModifiers())
                                || Modifier.isStatic(m.getModifiers())) {
                            continue;
                        }
                        Class<?>[] pt = m.getParameterTypes();
                        if (pt.length == 1 && !pt[0].isPrimitive() && !pt[0].isInterface()
                                && !pt[0].getName().startsWith("android.")
                                && !pt[0].getName().startsWith("java.")
                                && matchesEventClassLocked(pt[0])) {
                            m.setAccessible(true);
                            sSink = m;
                            sEventRetryMs = 0L;
                            return true;
                        }
                    }
                }
            } catch (Throwable t) {
                Log.w(XiaomiEngineConfig.TAG, "findEventPath", t);
            }
            return false;
        }
    }

    private static boolean matchesEventClassLocked(Class<?> eventCls) {
        for (Method m : eventCls.getDeclaredMethods()) {
            if (m.isSynthetic() || m.isBridge()
                    || !Modifier.isStatic(m.getModifiers())
                    || m.getReturnType() != eventCls) {
                continue;
            }
            Class<?>[] pt = m.getParameterTypes();
            if (pt.length != 1 || !Parcelable.class.isAssignableFrom(pt[0])) continue;
            for (Constructor<?> ctor : pt[0].getDeclaredConstructors()) {
                Class<?>[] ct = ctor.getParameterTypes();
                if (ct.length == 4 && ct[0] == int.class && ct[1].isEnum()
                        && ct[2] == Object.class && ct[3] == int.class) {
                    m.setAccessible(true);
                    ctor.setAccessible(true);
                    sFactory = m;
                    sKeyData = ctor;
                    return true;
                }
            }
        }
        return false;
    }
}
