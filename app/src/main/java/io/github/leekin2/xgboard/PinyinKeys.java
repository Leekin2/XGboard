package io.github.leekin2.xgboard;

import android.content.Context;
import android.inputmethodservice.InputMethodService;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputMethodManager;
import android.view.inputmethod.InputMethodSubtype;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Shared Android runtime state and hooks for keeping raw Pinyin letters across digit/?123
 * input and globe/language switches. Logs carry lengths and states only, never typed text.
 */
final class PinyinKeys {
    private static final long DIGIT_WINDOW_MS = 1000L;
    private static final long GLOBE_WINDOW_MS = 1000L;
    /** Calls that hand over to another language or keyboard app, old and new. */
    private static final Set<String> SWITCH_CALLS = Set.of(
            "switchInputMethod", "switchToNextInputMethod", "switchToPreviousInputMethod",
            "switchToLastInputMethod", "setInputMethod", "setInputMethodAndSubtype");
    /** Gboard's own text boxes: emoji search, translate, clipboard entry. */
    private static final String INNER_BOX = "com.google.android.libraries.inputmethod.widgets.EditTextOnKeyboard";

    private final XGboardModule module;
    private final Predicate<String> on;
    private final Supplier<InputMethodService> activeIme;
    private final Object lock = new Object();
    private final PinyinRaw.Letters letters = new PinyinRaw.Letters();

    // Composing state of the active field (guarded by lock)
    private String composingRaw;
    private boolean cjkComposing;
    private boolean otherComposing;

    // Digit/?123 trigger state (guarded by lock)
    private long digitAt;
    private String digitRaw;

    // Letters at a globe press, until the language really changes (guarded by lock)
    private long globeAt;
    private String globeRaw;

    // Trailing CJK deduplication after a globe commit (guarded by lock)
    private long globeCommittedAt;

    private final ThreadLocal<Boolean> own = ThreadLocal.withInitial(() -> Boolean.FALSE);
    private volatile Method funnelCommitText;
    private final Set<View> innerBoxes = Collections.newSetFromMap(new WeakHashMap<>());
    private volatile boolean disabled;

    PinyinKeys(XGboardModule module, Predicate<String> on, Supplier<InputMethodService> activeIme) {
        this.module = module;
        this.on = on;
        this.activeIme = activeIme;
    }

    boolean isDisabled() {
        return disabled;
    }

    void disable(Throwable failure) {
        disabled = true;
        clearAll();
        module.error("pinyin keys disabled", failure);
    }

    boolean key(int code, Object payload, String action, boolean hardware, InputMethodService ime) {
        if (disabled) {
            return false;
        }
        if (typingInInnerBox()) {
            clearAll();
            return true;
        }
        PinyinRaw.Key kind = PinyinRaw.keyOf(code, payload, action, hardware);
        if (kind == PinyinRaw.Key.NONE) {
            return false;
        }
        long now = SystemClock.uptimeMillis();
        if (kind != PinyinRaw.Key.LANGUAGE) {
            synchronized (lock) {
                forgetGlobeLocked();
            }
        }
        switch (kind) {
            case LETTER: {
                char ch = PinyinRaw.letterOf(code, payload);
                if (ch == 0) {
                    return false;
                }
                synchronized (lock) {
                    letters.letter(ch);
                    forgetDigitLocked();
                }
                return true;
            }
            case SEPARATOR:
                synchronized (lock) {
                    letters.separator();
                    forgetDigitLocked();
                }
                return true;
            case DELETE:
                synchronized (lock) {
                    letters.delete(now);
                    forgetDigitLocked();
                }
                return true;
            case UNKNOWN:
                synchronized (lock) {
                    letters.unknown();
                    forgetDigitLocked();
                }
                return true;
            case BREAK:
                synchronized (lock) {
                    letters.breakHere(now);
                    forgetDigitLocked();
                }
                return true;
            case DIGIT:
            case DIGIT_PANEL:
                synchronized (lock) {
                    digitAt = now;
                    String r = letters.raw();
                    if (r != null) {
                        digitRaw = r;
                    }
                    letters.breakHere(now);
                }
                return true;
            case LANGUAGE: {
                // Only remembered here: Gboard ignores a globe press that comes right after a
                // letter, and the word stays open. The letters are written in commitOnSwitch.
                boolean keep = on.test(Prefs.PINYIN_GLOBE_RAW);
                boolean chinese = keep && isChineseSubtype(ime);
                synchronized (lock) {
                    globeRaw = keep ? openLettersLocked(chinese) : null;
                    globeAt = now;
                    forgetDigitLocked();
                }
                return true;
            }
            default:
                return false;
        }
    }

    /** Runs right before Gboard hands over to another language or keyboard app. */
    private void commitOnSwitch(InputMethodService ime) {
        if (disabled) {
            return;
        }
        if (typingInInnerBox()) {
            clearAll();
            return;
        }
        boolean keep = on.test(Prefs.PINYIN_GLOBE_RAW);
        boolean chinese = keep && isChineseSubtype(ime);
        InputConnection ic = keep && ime != null ? ime.getCurrentInputConnection() : null;
        long now = SystemClock.uptimeMillis();
        String raw = null;
        synchronized (lock) {
            if (ic != null) {
                raw = isGlobeFreshLocked(now) ? globeRaw : openLettersLocked(chinese);
            }
            letters.clear();
            clearComposingLocked();
            forgetDigitLocked();
            forgetGlobeLocked();
            if (raw != null) {
                globeCommittedAt = now;
            }
        }
        if (raw == null) {
            return;
        }
        own.set(Boolean.TRUE);
        try {
            ic.commitText(raw, 1);
            module.info("pinyin globe commit: " + raw.length() + " raw");
        } catch (Throwable failure) {
            synchronized (lock) {
                if (globeCommittedAt == now) {
                    globeCommittedAt = 0L;
                }
            }
            module.error("pinyin globe commit failed", failure);
        } finally {
            own.set(Boolean.FALSE);
        }
    }

    /** The letters of the Pinyin word that is still open, or null when there is none. */
    private String openLettersLocked(boolean chineseSubtype) {
        String raw = composingRaw != null ? composingRaw : letters.raw();
        return PinyinRaw.isActivePinyinComposition(cjkComposing, otherComposing, chineseSubtype, raw)
                ? raw : null;
    }

    /**
     * Letters typed into Gboard's own boxes do not belong to the app. Without this, a word typed
     * in the emoji search would land in the chat when the globe key is pressed.
     */
    void hookInnerBoxes(ClassLoader loader) throws Exception {
        for (Constructor<?> constructor : loader.loadClass(INNER_BOX).getDeclaredConstructors()) {
            module.hook(constructor, chain -> {
                Object result = chain.proceed();
                if (chain.getThisObject() instanceof View box) {
                    synchronized (innerBoxes) {
                        innerBoxes.add(box);
                    }
                }
                return result;
            });
        }
    }

    private boolean typingInInnerBox() {
        synchronized (innerBoxes) {
            for (View box : innerBoxes) {
                if (box.isAttachedToWindow() && box.isShown()) {
                    return true;
                }
            }
        }
        return false;
    }

    void hookLanguageSwitch() {
        int hooked = 0;
        for (Class<?> c : new Class<?>[] {InputMethodService.class, InputMethodManager.class}) {
            for (Method m : c.getDeclaredMethods()) {
                if (!SWITCH_CALLS.contains(m.getName())) {
                    continue;
                }
                module.hook(m, chain -> {
                    commitOnSwitch(chain.getThisObject() instanceof InputMethodService ims
                            ? ims : activeIme.get());
                    return chain.proceed();
                });
                hooked++;
            }
        }
        module.info("pinyin language switch hooks ready: " + hooked);
    }

    void hookFunnel(ClassLoader loader) throws Exception {
        Class<?> funnel = null;
        for (String name : new String[] {
                "android.inputmethodservice.RemoteInputConnection",
                "com.android.internal.view.IInputContext$Stub$Proxy" }) {
            try {
                funnel = Class.forName(name, false, loader);
                break;
            } catch (Throwable ignored) { }
        }
        if (funnel == null) {
            throw new IllegalStateException("commit funnel not found");
        }
        int hooked = 0;
        for (Method m : funnel.getDeclaredMethods()) {
            int mods = m.getModifiers();
            if (Modifier.isStatic(mods) || Modifier.isAbstract(mods) || m.isSynthetic() || m.isBridge()) {
                continue;
            }
            String n = m.getName();
            Class<?>[] p = m.getParameterTypes();
            if ("commitText".equals(n) && p.length == 2
                    && CharSequence.class.isAssignableFrom(p[0]) && p[1] == int.class) {
                m.setAccessible(true);
                funnelCommitText = m;
            }
            if ("commitText".equals(n) && p.length >= 1 && CharSequence.class.isAssignableFrom(p[0])) {
                hookCommitText(m);
                hooked++;
            } else if ("setComposingText".equals(n) && p.length >= 1
                    && CharSequence.class.isAssignableFrom(p[0])) {
                hookSetComposingText(m);
                hooked++;
            } else if ("finishComposingText".equals(n) && p.length == 0) {
                hookFinishComposingText(m);
                hooked++;
            } else if ("sendKeyEvent".equals(n) && p.length == 1 && p[0] == KeyEvent.class) {
                hookSendKeyEvent(m);
                hooked++;
            } else if ("deleteSurroundingText".equals(n)
                    || "deleteSurroundingTextInCodePoints".equals(n)
                    || "setComposingRegion".equals(n)
                    || "replaceText".equals(n)) {
                hookWriteReset(m);
                hooked++;
            }
        }
        if (hooked == 0) {
            throw new IllegalStateException("commit funnel methods missing");
        }
        module.info("pinyin commit funnel ready: " + funnel.getSimpleName());
    }

    private void hookCommitText(Method m) {
        module.hook(m, chain -> {
            if (disabled || Boolean.TRUE.equals(own.get())) {
                return chain.proceed();
            }
            long now = SystemClock.uptimeMillis();
            Object arg0 = chain.getArg(0);
            String text = arg0 instanceof CharSequence cs ? cs.toString() : null;
            boolean globeOn = on.test(Prefs.PINYIN_GLOBE_RAW);
            boolean digitOn = on.test(Prefs.PINYIN_DIGIT_RAW);

            boolean suppress = false;
            boolean globe = false;
            String rewritten = null;
            int rawLen = 0;
            synchronized (lock) {
                if (text != null && globeOn
                        && PinyinRaw.shouldSuppressTrailingCjk(text, globeCommittedAt, now)) {
                    globeCommittedAt = 0L;
                    suppress = true;
                } else {
                    String raw = null;
                    if (isGlobeFreshLocked(now)) {
                        raw = globeRaw;
                        globe = true;
                    } else if (digitOn && isDigitFreshLocked(now)) {
                        raw = composingRaw != null ? composingRaw : digitRaw;
                    }
                    if (text != null && raw != null) {
                        rewritten = PinyinRaw.rewrite(text, raw);
                        if (rewritten != null) {
                            rawLen = raw.length();
                            if (globe) {
                                globeCommittedAt = now;
                            }
                        }
                    }
                    letters.written(text, now);
                    clearComposingLocked();
                    forgetDigitLocked();
                    if (text == null || !text.isEmpty()) {
                        forgetGlobeLocked();
                    }
                }
            }
            if (suppress) {
                module.info("pinyin globe dedup cjk: " + text.length());
                return Boolean.TRUE;
            }
            if (rewritten != null) {
                Object[] args = chain.getArgs().toArray();
                args[0] = rewritten;
                module.info("pinyin " + (globe ? "globe" : "digit") + " rewrite: " + rawLen + " raw + "
                        + (rewritten.length() - rawLen) + " digits");
                return chain.proceed(args);
            }
            return chain.proceed();
        });
    }

    private void hookSetComposingText(Method m) {
        module.hook(m, chain -> {
            if (disabled || Boolean.TRUE.equals(own.get())) {
                return chain.proceed();
            }
            long now = SystemClock.uptimeMillis();
            Object arg0 = chain.getArg(0);
            String text = arg0 instanceof CharSequence cs ? cs.toString() : null;
            boolean digitOn = on.test(Prefs.PINYIN_DIGIT_RAW);

            String rewritten = null;
            int rawLen = 0;
            synchronized (lock) {
                if (text != null && digitOn && isDigitFreshLocked(now)) {
                    String raw = composingRaw != null ? composingRaw : digitRaw;
                    if (raw != null) {
                        rewritten = PinyinRaw.rewrite(text, raw);
                        if (rewritten != null) {
                            rawLen = raw.length();
                            letters.written(now);
                            clearComposingLocked();
                            forgetDigitLocked();
                        }
                    }
                }
                if (rewritten == null) {
                    if (text == null || text.isEmpty()) {
                        letters.written(now);
                        clearComposingLocked();
                    } else {
                        String prevRaw = composingRaw;
                        String stripped = PinyinRaw.stripPinyinSeparators(text);
                        boolean cjk = PinyinRaw.isCjkIdeographs(text);
                        String typed = letters.raw();
                        boolean sep = PinyinRaw.isPinyinWithSeparator(text)
                                && stripped != null
                                && typed != null
                                && stripped.equalsIgnoreCase(typed);
                        composingRaw = stripped;
                        cjkComposing = cjk;
                        otherComposing = !cjk && !sep;
                        if (composingRaw != null && !composingRaw.equals(prevRaw)) {
                            forgetDigitLocked();
                        }
                    }
                }
            }
            if (rewritten != null) {
                Object[] args = chain.getArgs().toArray();
                args[0] = rewritten;
                module.info("pinyin digit rewrite: " + rawLen + " raw + "
                        + (rewritten.length() - rawLen) + " digits");
                return chain.proceed(args);
            }
            return chain.proceed();
        });
    }

    private void hookFinishComposingText(Method m) {
        module.hook(m, chain -> {
            if (disabled || Boolean.TRUE.equals(own.get())) {
                return chain.proceed();
            }
            long now = SystemClock.uptimeMillis();
            Method cm = funnelCommitText;
            boolean digitOn = on.test(Prefs.PINYIN_DIGIT_RAW);
            boolean globe = false;
            String finishRaw = null;
            synchronized (lock) {
                if (cm != null && cjkComposing) {
                    if (isGlobeFreshLocked(now)) {
                        finishRaw = globeRaw;
                        globe = true;
                        globeCommittedAt = now;
                    } else if (digitOn && isDigitFreshLocked(now)) {
                        finishRaw = composingRaw != null ? composingRaw : digitRaw;
                    }
                }
                if (cjkComposing || composingRaw != null) {
                    // The word was open in the field and is finished now: nothing left to write.
                    forgetGlobeLocked();
                }
                letters.written(now);
                clearComposingLocked();
                if (finishRaw != null) {
                    forgetDigitLocked();
                }
            }
            if (finishRaw != null) {
                module.info("pinyin " + (globe ? "globe" : "digit") + " finish rewrite: "
                        + finishRaw.length() + " raw");
                own.set(Boolean.TRUE);
                try {
                    return cm.invoke(chain.getThisObject(), finishRaw, 1);
                } finally {
                    own.set(Boolean.FALSE);
                }
            }
            return chain.proceed();
        });
    }

    private void hookSendKeyEvent(Method m) {
        module.hook(m, chain -> {
            // Gboard also passes on Shift, which types the syllable separator and writes nothing.
            if (!disabled && !Boolean.TRUE.equals(own.get())
                    && chain.getArg(0) instanceof KeyEvent e
                    && e.getAction() == KeyEvent.ACTION_DOWN
                    && !KeyEvent.isModifierKey(e.getKeyCode())) {
                int ch = e.getUnicodeChar();
                String text = ch > 0 && ch <= Character.MAX_VALUE ? String.valueOf((char) ch) : null;
                long now = SystemClock.uptimeMillis();
                synchronized (lock) {
                    letters.written(text, now);
                    clearComposingLocked();
                }
            }
            return chain.proceed();
        });
    }

    private void hookWriteReset(Method m) {
        module.hook(m, chain -> {
            if (!disabled && !Boolean.TRUE.equals(own.get())) {
                long now = SystemClock.uptimeMillis();
                synchronized (lock) {
                    letters.written(now);
                    clearComposingLocked();
                }
            }
            return chain.proceed();
        });
    }

    void onStartInput(boolean restarting) {
        long now = SystemClock.uptimeMillis();
        synchronized (lock) {
            if (restarting) {
                letters.breakHere(now);
            } else {
                letters.clear();
                globeCommittedAt = 0L;
            }
            clearComposingLocked();
            forgetDigitLocked();
            forgetGlobeLocked();
        }
    }

    void onWindowHidden() {
        clearAll();
    }

    private void clearAll() {
        synchronized (lock) {
            letters.clear();
            clearComposingLocked();
            forgetDigitLocked();
            forgetGlobeLocked();
            globeCommittedAt = 0L;
        }
    }

    private void clearComposingLocked() {
        composingRaw = null;
        cjkComposing = false;
        otherComposing = false;
    }

    private void forgetDigitLocked() {
        digitAt = 0L;
        digitRaw = null;
    }

    private boolean isDigitFreshLocked(long now) {
        return digitAt != 0L && now >= digitAt && now - digitAt <= DIGIT_WINDOW_MS;
    }

    private void forgetGlobeLocked() {
        globeAt = 0L;
        globeRaw = null;
    }

    private boolean isGlobeFreshLocked(long now) {
        return globeRaw != null && now >= globeAt && now - globeAt <= GLOBE_WINDOW_MS;
    }

    @SuppressWarnings("deprecation")
    private static boolean isChineseSubtype(InputMethodService ime) {
        if (ime == null) {
            return false;
        }
        try {
            InputMethodManager imm =
                    (InputMethodManager) ime.getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm == null) {
                return false;
            }
            InputMethodSubtype sub = imm.getCurrentInputMethodSubtype();
            if (sub == null) {
                return false;
            }
            String tag = sub.getLanguageTag();
            if (tag == null || tag.isEmpty()) {
                tag = sub.getLocale();
            }
            return PinyinRaw.isChineseLanguageTag(tag);
        } catch (Throwable ignored) {
            return false;
        }
    }
}
