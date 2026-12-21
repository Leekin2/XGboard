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
    /** Matches android.view.KeyEvent.KEYCODE_LANGUAGE_SWITCH. */
    static final int KEYCODE_LANGUAGE_SWITCH = 204;
    /** Matches android.view.KeyEvent.KEYCODE_A..KEYCODE_Z. */
    static final int KEYCODE_A = 29;
    static final int KEYCODE_Z = 54;

    static final long DEDUP_WINDOW_MS = 500L;

    private PinyinGlobeRewrite() {
    }

    static boolean isLanguageSwitch(int code) {
        return code == KEYCODE_SWITCH_LANGUAGE
                || code == KEYCODE_SWITCH_TO_NEXT_LANGUAGE
                || code == KEYCODE_SHOW_SYSTEM_IME_PICKER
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

    static boolean isCommitFresh(long committedAtMs, long nowMs) {
        return committedAtMs != 0L && nowMs >= committedAtMs && nowMs - committedAtMs <= DEDUP_WINDOW_MS;
    }

    /** Returns true when a trailing CJK candidate commit from Gboard should be suppressed. */
    static boolean shouldSuppressTrailingCjk(String commitText, long committedAtMs, long nowMs) {
        return isCommitFresh(committedAtMs, nowMs) && isCjkIdeographs(commitText);
    }
}
