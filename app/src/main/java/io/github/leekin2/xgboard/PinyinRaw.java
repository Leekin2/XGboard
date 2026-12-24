package io.github.leekin2.xgboard;

import java.util.Locale;

/**
 * Pure-Java key classification, raw-letter tracking, and rewrite guards shared by the
 * Pinyin digit/?123 and globe-switch features (JVM-testable, no Android imports).
 */
public final class PinyinRaw {

    // Ignored re-reported / picker events
    static final int KEYCODE_IME_COMMIT_TEXT = -10216;
    static final int KEYCODE_SHOW_SYSTEM_IME_PICKER = -10022;

    // Language / IME switch keys
    static final int KEYCODE_SWITCH_LANGUAGE = -10000;
    static final int KEYCODE_SWITCH_TO_NEXT_LANGUAGE = -10011;
    static final int KEYCODE_SWITCH_TO_NEXT_LANG_OR_IME = -10197;
    /** Matches android.view.KeyEvent.KEYCODE_LANGUAGE_SWITCH. */
    static final int KEYCODE_LANGUAGE_SWITCH = 204;

    // Swipe typing and handwriting (no per-letter key events)
    static final int KEYCODE_GESTURE = -10028;
    static final int KEYCODE_GESTURE_FINISH = -10029;
    static final int KEYCODE_HANDWRITING_RESULT = -10023;
    static final int KEYCODE_HANDWRITING_START = -10034;
    static final int KEYCODE_HANDWRITING_FINISH = -10035;

    // Delete and navigation / composition-breaking keys
    static final int KEYCODE_DEL = 67;
    static final int KEYCODE_SPACE = 62;
    static final int KEYCODE_ENTER = 66;
    static final int KEYCODE_NUMPAD_ENTER = 160;
    static final int KEYCODE_FORWARD_DEL = 112;
    static final int KEYCODE_DPAD_UP = 19;
    static final int KEYCODE_DPAD_DOWN = 20;
    static final int KEYCODE_DPAD_LEFT = 21;
    static final int KEYCODE_DPAD_RIGHT = 22;
    static final int KEYCODE_CANDIDATE_SELECT = -10002;
    static final int KEYCODE_READING_TEXT_SELECT = -10003;
    static final int KEYCODE_CLEAR_ALL = -10020;
    static final int KEYCODE_UNDO = -10045;
    static final int KEYCODE_UNDO_MULTI_DELETION = -10137;
    static final int KEYCODE_SCRUB_DELETE_START = -10050;
    static final int KEYCODE_SCRUB_DELETE = -10051;
    static final int KEYCODE_SCRUB_DELETE_FINISH = -10052;
    static final int KEYCODE_SCRUB_DELETE_RESTORE = -10063;
    static final int KEYCODE_DELETE_PREV = -10133;
    static final int KEYCODE_DELETE_NEXT = -10134;
    static final int KEYCODE_DELETE_START = -10135;
    static final int KEYCODE_DELETE_FINISH = -10136;
    static final int KEYCODE_SCRUB_MOVE_START = -10053;
    static final int KEYCODE_SCRUB_MOVE = -10054;
    static final int KEYCODE_SCRUB_MOVE_FINISH = -10061;

    // Keyboard panel switch keys
    static final int KEYCODE_SWITCH_KEYBOARD = -10004;
    static final int KEYCODE_SWITCH_TO_NON_PRIME = -10030;
    static final int KEYCODE_SWITCH_KEYBOARD_WITH_PAYLOAD = -10104;
    static final int KEYCODE_SWITCH_KEYBOARD_AND_CLOSE_EXT = -10117;
    static final int KEYCODE_DEACTIVATE_SUPP_KEYBOARD = -10160;
    static final int KEYCODE_SWITCH_KEYBOARD_WITH_INPUT = -10210;

    // Direct text-commit keys
    static final int KEYCODE_TEXT_COMMIT = -10009;
    static final int KEYCODE_TEXT_EMOJI = -10027;
    static final int KEYCODE_TEXT_INLINE = -10071;

    // Android KeyEvent digit and letter ranges
    static final int KEYCODE_0 = 7;
    static final int KEYCODE_9 = 16;
    static final int KEYCODE_A = 29;
    static final int KEYCODE_Z = 54;

    static final long DEDUP_WINDOW_MS = 500L;

    enum Key {
        LETTER,
        SEPARATOR,
        DELETE,
        DIGIT,
        DIGIT_PANEL,
        LANGUAGE,
        BREAK,
        UNKNOWN,
        NONE
    }

    private PinyinRaw() {
    }

    /** Classifies a single Gboard key entry; check order avoids KeyEvent/ASCII code collisions. */
    static Key keyOf(int code, Object payload, String action, boolean hardware) {
        if (code == KEYCODE_IME_COMMIT_TEXT || code == KEYCODE_SHOW_SYSTEM_IME_PICKER) {
            return Key.NONE;
        }
        if (code == KEYCODE_SWITCH_LANGUAGE
                || code == KEYCODE_SWITCH_TO_NEXT_LANGUAGE
                || code == KEYCODE_SWITCH_TO_NEXT_LANG_OR_IME
                || code == KEYCODE_LANGUAGE_SWITCH) {
            return Key.LANGUAGE;
        }
        if (code == KEYCODE_GESTURE
                || code == KEYCODE_GESTURE_FINISH
                || code == KEYCODE_HANDWRITING_START
                || code == KEYCODE_HANDWRITING_FINISH
                || code == KEYCODE_HANDWRITING_RESULT) {
            return Key.UNKNOWN;
        }
        boolean isPress = "PRESS".equals(action);
        if (code == KEYCODE_DEL) {
            if (hardware) {
                return Key.BREAK;
            }
            if (isPress || (action != null && (action.contains("REPEAT") || action.contains("LONG")))) {
                return Key.DELETE;
            }
            return Key.NONE;
        }
        if (isBreakCode(code)) {
            return Key.BREAK;
        }
        if (isDigitPanelSwitch(code, payload)) {
            return Key.DIGIT_PANEL;
        }
        if (payload instanceof CharSequence cs && cs.length() == 1) {
            char ch = cs.charAt(0);
            if (isDigit(ch)) {
                return hardware ? Key.BREAK : Key.DIGIT;
            }
            if (isSeparator(ch)) {
                if (hardware) return Key.UNKNOWN;
                return isPress ? Key.SEPARATOR : Key.NONE;
            }
            if (isAsciiLetter(ch)) {
                if (hardware) return Key.UNKNOWN;
                if (isPress) return Key.LETTER;
                if ("DOWN".equals(action) || "UP".equals(action) || "ON_FOCUS".equals(action)) {
                    return Key.NONE;
                }
                return Key.UNKNOWN;
            }
            if (Character.isLetter(ch)) {
                return Key.UNKNOWN;
            }
            return Key.BREAK;
        }
        if ((code == KEYCODE_TEXT_COMMIT || code == KEYCODE_TEXT_EMOJI || code == KEYCODE_TEXT_INLINE)
                && payload != null) {
            return Key.BREAK;
        }
        if (payload == null && isPress && !hardware) {
            if (code >= KEYCODE_A && code <= KEYCODE_Z) {
                return Key.LETTER;
            }
            if (code >= KEYCODE_0 && code <= KEYCODE_9) {
                return Key.DIGIT;
            }
        }
        return Key.NONE;
    }

    /** Extracts the ASCII letter from a LETTER key entry; never interprets a key code as ASCII. */
    static char letterOf(int code, Object payload) {
        if (payload instanceof CharSequence cs && cs.length() == 1) {
            char ch = cs.charAt(0);
            return isAsciiLetter(ch) ? ch : 0;
        }
        if (payload == null && code >= KEYCODE_A && code <= KEYCODE_Z) {
            return (char) ('a' + (code - KEYCODE_A));
        }
        return 0;
    }

    private static boolean isBreakCode(int code) {
        if (code >= KEYCODE_DPAD_UP && code <= KEYCODE_DPAD_RIGHT) {
            return true;
        }
        switch (code) {
            case KEYCODE_SPACE:
            case KEYCODE_ENTER:
            case KEYCODE_NUMPAD_ENTER:
            case KEYCODE_FORWARD_DEL:
            case KEYCODE_CANDIDATE_SELECT:
            case KEYCODE_READING_TEXT_SELECT:
            case KEYCODE_CLEAR_ALL:
            case KEYCODE_UNDO:
            case KEYCODE_UNDO_MULTI_DELETION:
            case KEYCODE_SCRUB_DELETE_START:
            case KEYCODE_SCRUB_DELETE:
            case KEYCODE_SCRUB_DELETE_FINISH:
            case KEYCODE_SCRUB_DELETE_RESTORE:
            case KEYCODE_DELETE_PREV:
            case KEYCODE_DELETE_NEXT:
            case KEYCODE_DELETE_START:
            case KEYCODE_DELETE_FINISH:
            case KEYCODE_SCRUB_MOVE_START:
            case KEYCODE_SCRUB_MOVE:
            case KEYCODE_SCRUB_MOVE_FINISH:
                return true;
            default:
                return false;
        }
    }

    private static boolean isDigitPanelSwitch(int code, Object payload) {
        if (code != KEYCODE_SWITCH_KEYBOARD
                && code != KEYCODE_SWITCH_TO_NON_PRIME
                && code != KEYCODE_SWITCH_KEYBOARD_WITH_PAYLOAD
                && code != KEYCODE_SWITCH_KEYBOARD_AND_CLOSE_EXT
                && code != KEYCODE_DEACTIVATE_SUPP_KEYBOARD
                && code != KEYCODE_SWITCH_KEYBOARD_WITH_INPUT) {
            return false;
        }
        if (payload == null) {
            return false;
        }
        String target = payload.toString().toLowerCase(Locale.ROOT);
        return target.contains("digit") || target.contains("symbol") || target.contains("number");
    }

    private static boolean isAsciiLetter(char c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z');
    }

    private static boolean isSeparator(char c) {
        return c == '\'' || c == '\u02BC' || c == '\u2019';
    }

    /**
     * Tracks raw Pinyin letters and syllable separators typed in the current composition.
     * Separators are stored so Delete removes them as their own step, and stripped by {@link #raw()}.
     */
    static final class Letters {
        static final int MAX_LEN = 128;
        static final long WRITTEN_GRACE_MS = 500L;

        private final StringBuilder typed = new StringBuilder();
        // The hooks can start in the middle of a word, so nothing is known before the first clear or write.
        private boolean unknown = true;
        private long breakAt = -1L;

        synchronized void letter(char c) {
            typed.append(c);
            if (typed.length() > MAX_LEN) {
                unknown();
            }
        }

        synchronized void separator() {
            int n = typed.length();
            // Like Gboard: no separator without a letter before it, and never two in a row.
            if (n > 0 && typed.charAt(n - 1) != '\'') {
                typed.append('\'');
                if (n >= MAX_LEN) {
                    unknown();
                }
            }
        }

        synchronized void delete(long now) {
            if (typed.length() > 0) {
                typed.setLength(typed.length() - 1);
            }
            if (typed.length() == 0) {
                breakAt = now;
            }
        }

        synchronized void unknown() {
            typed.setLength(0);
            unknown = true;
        }

        synchronized void breakHere(long now) {
            if (typed.length() > 0) {
                unknown = true;
            }
            typed.setLength(0);
            breakAt = now;
        }

        /** Gboard wrote to the field without saying which text (finish, delete, key event). */
        synchronized void written(long now) {
            if (breakAt >= 0L && now >= breakAt && now - breakAt <= WRITTEN_GRACE_MS) {
                // The write of a key that ended the composition. Letters typed while it was still
                // on its way belong to the next composition and stay.
                unknown = false;
            } else if (typed.length() > 0) {
                // A write on Gboard's own account: the composition may still be open.
                unknown();
            }
        }

        /** Gboard wrote this text to the field. */
        synchronized void written(String text, long now) {
            int n = text == null ? 0 : text.length();
            if (!unknown && n > 0 && n <= typed.length()
                    && text.equalsIgnoreCase(typed.substring(0, n))) {
                // The letters went straight into the field (password box, English mode).
                typed.delete(0, n);
                return;
            }
            written(now);
        }

        synchronized void clear() {
            typed.setLength(0);
            unknown = false;
            breakAt = -1L;
        }

        synchronized String raw() {
            if (unknown || typed.length() == 0) {
                return null;
            }
            StringBuilder out = new StringBuilder(typed.length());
            for (int i = 0; i < typed.length(); i++) {
                char c = typed.charAt(i);
                if (c != '\'') {
                    out.append(c);
                }
            }
            return out.length() == 0 ? null : out.toString();
        }
    }

    /**
     * Rewrites a CJK candidate commit (plus optional trailing digits) back to the raw Pinyin
     * letters plus those digits, or returns null when any guard fails.
     */
    public static String rewrite(String commitText, String raw) {
        if (commitText == null || commitText.isEmpty()) {
            return null;
        }
        if (raw == null || raw.isEmpty()) {
            return null;
        }
        if (commitText.equals(raw)) {
            return null;
        }
        if (!isLatinLetters(raw)) {
            return null;
        }
        int cut = commitText.length();
        while (cut > 0 && isDigit(commitText.charAt(cut - 1))) {
            cut--;
        }
        String head = commitText.substring(0, cut);
        if (head.isEmpty() || head.equalsIgnoreCase(raw)) {
            return null;
        }
        if (!isCjkIdeographs(head)) {
            return null;
        }
        // Every CJK character takes at least one Pinyin letter; shorter raw means a partial buffer.
        if (raw.length() < head.length()) {
            return null;
        }
        return raw + commitText.substring(cut);
    }

    /** Half-width 0-9 and full-width ０-９ (full-width mode digits trigger the same rewrite). */
    static boolean isDigit(char c) {
        return (c >= '0' && c <= '9') || (c >= '\uFF10' && c <= '\uFF19');
    }

    static boolean isLatinLetters(String s) {
        if (s == null || s.isEmpty()) {
            return false;
        }
        for (int i = 0; i < s.length(); i++) {
            if (!isAsciiLetter(s.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    /** CJK Unified Ideographs (incl. Extension A) only — punctuation/letter/digit faces excluded. */
    static boolean isCjkIdeographs(String s) {
        if (s == null || s.isEmpty()) {
            return false;
        }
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
        if (s == null || s.isEmpty()) {
            return false;
        }
        boolean hasLetter = false;
        boolean hasSep = false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (isAsciiLetter(c)) {
                hasLetter = true;
            } else if (isSeparator(c)) {
                hasSep = true;
            } else {
                return false;
            }
        }
        return hasLetter && hasSep;
    }

    /** Strips Pinyin syllable separators from pure ASCII+separator composing text, else null. */
    static String stripPinyinSeparators(String s) {
        if (s == null || s.isEmpty()) {
            return null;
        }
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (isAsciiLetter(c)) {
                sb.append(c);
            } else if (!isSeparator(c)) {
                return null;
            }
        }
        return sb.length() == 0 ? null : sb.toString();
    }

    /** True when an Android InputMethodSubtype language tag / locale identifies Chinese (zh*). */
    static boolean isChineseLanguageTag(String tag) {
        if (tag == null || tag.length() < 2) {
            return false;
        }
        char c0 = tag.charAt(0);
        char c1 = tag.charAt(1);
        if ((c0 != 'z' && c0 != 'Z') || (c1 != 'h' && c1 != 'H')) {
            return false;
        }
        return tag.length() == 2 || tag.charAt(2) == '-' || tag.charAt(2) == '_';
    }

    /**
     * Guards globe-switch commits so they only run during an active Pinyin composition, never for
     * English, Turkish, or other Latin keyboards. Their words can carry an apostrophe as well
     * ("it's", "l'eau"), so only the language tells such a word from Pinyin syllables.
     */
    static boolean isActivePinyinComposition(
            boolean cjkComposing,
            boolean nonPinyinComposing,
            boolean chineseSubtype,
            String raw) {
        if (raw == null || raw.isEmpty()) {
            return false;
        }
        return cjkComposing || (chineseSubtype && !nonPinyinComposing);
    }

    static boolean isCommitFresh(long committedAtMs, long nowMs) {
        return committedAtMs != 0L && nowMs >= committedAtMs && nowMs - committedAtMs <= DEDUP_WINDOW_MS;
    }

    /** Returns true when a trailing CJK candidate commit from Gboard should be suppressed. */
    static boolean shouldSuppressTrailingCjk(String commitText, long committedAtMs, long nowMs) {
        return isCommitFresh(committedAtMs, nowMs) && isCjkIdeographs(commitText);
    }
}
