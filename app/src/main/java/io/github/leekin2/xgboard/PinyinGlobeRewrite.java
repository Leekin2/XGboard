package io.github.leekin2.xgboard;

/**
 * Pure-Java decision helpers for committing raw Pinyin letters on globe / language / IME switch
 * (JVM-testable with zero Android dependencies).
 */
public final class PinyinGlobeRewrite {

    static final int KEYCODE_SWITCH_LANGUAGE = -10000;
    static final int KEYCODE_SWITCH_TO_NEXT_LANGUAGE = -10011;
    static final int KEYCODE_SHOW_SYSTEM_IME_PICKER = -10022;
    static final int KEYCODE_SWITCH_TO_NEXT_LANG_OR_IME = -10197;
    static final int KEYCODE_IME_COMMIT_TEXT = -10216;
    /** Matches android.view.KeyEvent.KEYCODE_LANGUAGE_SWITCH. */
    static final int KEYCODE_LANGUAGE_SWITCH = 204;
    /** Matches android.view.KeyEvent.KEYCODE_A..KEYCODE_Z. */
    static final int KEYCODE_A = 29;
    static final int KEYCODE_Z = 54;

    static final long DEDUP_WINDOW_MS = 500L;

    private PinyinGlobeRewrite() {
    }

    /** Keycodes ignored by raw-letter tracking (re-reported commit events and IME picker popup). */
    static boolean isIgnoredKeycode(int code) {
        return code == KEYCODE_IME_COMMIT_TEXT || code == KEYCODE_SHOW_SYSTEM_IME_PICKER;
    }

    static boolean isLanguageSwitch(int code) {
        return code == KEYCODE_SWITCH_LANGUAGE
                || code == KEYCODE_SWITCH_TO_NEXT_LANGUAGE
                || code == KEYCODE_SWITCH_TO_NEXT_LANG_OR_IME
                || code == KEYCODE_LANGUAGE_SWITCH;
    }

    static char extractAsciiLetterFromCode(int code) {
        if (code >= KEYCODE_A && code <= KEYCODE_Z) {
            return (char) ('a' + (code - KEYCODE_A));
        }
        if ((code >= 'a' && code <= 'z') || (code >= 'A' && code <= 'Z')) {
            return (char) code;
        }
        return 0;
    }

    static boolean isCjkIdeographs(String s) {
        if (s == null || s.isEmpty()) return false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (!((c >= '\u4E00' && c <= '\u9FFF') || (c >= '\u3400' && c <= '\u4DBF'))) {
                return false;
            }
        }
        return true;
    }

    /** True when composing text is pure ASCII letters with at least one Pinyin syllable separator. */
    static boolean isPinyinWithSeparator(String s) {
        if (s == null || s.isEmpty()) return false;
        boolean hasLetter = false;
        boolean hasSep = false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')) {
                hasLetter = true;
            } else if (c == '\'' || c == 'ʼ' || c == '’') {
                hasSep = true;
            } else {
                return false;
            }
        }
        return hasLetter && hasSep;
    }

    /** Strips Pinyin syllable separators from pure ASCII+separator composing text, else null. */
    static String stripPinyinSeparators(String s) {
        if (s == null || s.isEmpty()) return null;
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')) {
                sb.append(c);
            } else if (c != '\'' && c != 'ʼ' && c != '’') {
                return null;
            }
        }
        return sb.length() == 0 ? null : sb.toString();
    }

    /** True when an Android InputMethodSubtype language tag / locale identifies Chinese (zh*). */
    static boolean isChineseLanguageTag(String tag) {
        if (tag == null || tag.length() < 2) return false;
        char c0 = tag.charAt(0);
        char c1 = tag.charAt(1);
        if ((c0 != 'z' && c0 != 'Z') || (c1 != 'h' && c1 != 'H')) return false;
        return tag.length() == 2 || tag.charAt(2) == '-' || tag.charAt(2) == '_';
    }

    /**
     * Guards globe-switch commits so they only run during an active Pinyin composition, never for
     * English, Turkish, or other Latin keyboards.
     */
    static boolean isActivePinyinComposition(
            boolean cjkComposing,
            boolean pinyinSepComposing,
            boolean nonPinyinComposing,
            boolean chineseSubtype,
            String raw) {
        if (raw == null || raw.isEmpty()) return false;
        if (cjkComposing || pinyinSepComposing) return true;
        return chineseSubtype && !nonPinyinComposing;
    }

    static boolean isCommitFresh(long committedAtMs, long nowMs) {
        return committedAtMs != 0L && nowMs >= committedAtMs && nowMs - committedAtMs <= DEDUP_WINDOW_MS;
    }

    /** Returns true when a trailing CJK candidate commit from Gboard should be suppressed. */
    static boolean shouldSuppressTrailingCjk(String commitText, long committedAtMs, long nowMs) {
        return isCommitFresh(committedAtMs, nowMs) && isCjkIdeographs(commitText);
    }

    /**
     * Tracks raw ASCII letters typed in the current composition. If a long pause (>10s), overflow
     * (>32 letters), or non-ASCII character makes the buffer incomplete, it stays invalidated
     * until {@link #clear()} so callers skip committing instead of emitting partial letters.
     */
    static final class RawLetterBuffer {
        static final long PAUSE_LIMIT_MS = 10_000L;
        static final int MAX_LEN = 32;

        private final StringBuilder buf = new StringBuilder();
        private long updatedAtMs;
        private boolean incomplete;

        synchronized void append(char c, long nowMs) {
            if (incomplete) {
                updatedAtMs = nowMs;
                return;
            }
            if (buf.length() > 0 && nowMs - updatedAtMs > PAUSE_LIMIT_MS) {
                buf.setLength(0);
                incomplete = true;
                updatedAtMs = nowMs;
                return;
            }
            if (buf.length() >= MAX_LEN) {
                buf.setLength(0);
                incomplete = true;
                updatedAtMs = nowMs;
                return;
            }
            buf.append(c);
            updatedAtMs = nowMs;
        }

        synchronized void pop(long nowMs) {
            if (incomplete) {
                updatedAtMs = nowMs;
                return;
            }
            if (buf.length() > 0 && nowMs - updatedAtMs > PAUSE_LIMIT_MS) {
                buf.setLength(0);
                incomplete = true;
                updatedAtMs = nowMs;
                return;
            }
            if (buf.length() > 0) {
                buf.setLength(buf.length() - 1);
                updatedAtMs = nowMs;
            }
        }

        synchronized void invalidate() {
            buf.setLength(0);
            incomplete = true;
        }

        synchronized String snapshot(long nowMs) {
            if (incomplete || buf.length() == 0) {
                return null;
            }
            if (nowMs - updatedAtMs > PAUSE_LIMIT_MS) {
                buf.setLength(0);
                incomplete = true;
                return null;
            }
            return buf.toString();
        }

        synchronized void clear() {
            buf.setLength(0);
            incomplete = false;
            updatedAtMs = 0L;
        }
    }
}
