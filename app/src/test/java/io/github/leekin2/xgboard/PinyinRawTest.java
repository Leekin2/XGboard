package io.github.leekin2.xgboard;

/**
 * PinyinRaw regression tests: keyOf classification, letterOf extraction, Letters state machine,
 * digit rewrite guards, composing helpers, and globe trailing-CJK deduplication.
 * Plain main() runner (the project ships no test framework).
 */
public final class PinyinRawTest {

    private static int failures;

    private static void check(boolean cond, String msg) {
        if (!cond) {
            failures++;
            System.out.println("FAIL: " + msg);
        }
    }

    private static void eq(Object expected, Object actual, String msg) {
        boolean ok = expected == null ? actual == null : expected.equals(actual);
        if (!ok) {
            failures++;
            System.out.println("FAIL: " + msg + " expected=" + expected + " actual=" + actual);
        }
    }

    private static void eqChar(char expected, char actual, String msg) {
        if (expected != actual) {
            failures++;
            System.out.println("FAIL: " + msg + " expected=" + (int) expected + " actual=" + (int) actual);
        }
    }

    public static void main(String[] args) {
        testKeyOf();
        testLetterOf();
        testLetters();
        testRewrite();
        testHelpersAndGlobe();

        if (failures > 0) {
            System.out.println("PinyinRawTest: " + failures + " FAILURES");
            System.exit(1);
        }
        System.out.println("PinyinRawTest: ALL PASSED");
    }

    private static void testKeyOf() {
        // Ignored keycodes
        eq(PinyinRaw.Key.NONE, PinyinRaw.keyOf(-10216, "a", "PRESS", false), "IME_COMMIT_TEXT ignored");
        eq(PinyinRaw.Key.NONE, PinyinRaw.keyOf(-10022, null, "PRESS", false), "SHOW_SYSTEM_IME_PICKER ignored");

        // Language switch keycodes
        eq(PinyinRaw.Key.LANGUAGE, PinyinRaw.keyOf(-10000, null, "PRESS", false), "SWITCH_LANGUAGE");
        eq(PinyinRaw.Key.LANGUAGE, PinyinRaw.keyOf(-10011, null, "PRESS", false), "SWITCH_TO_NEXT_LANGUAGE");
        eq(PinyinRaw.Key.LANGUAGE, PinyinRaw.keyOf(-10197, null, "PRESS", false), "SWITCH_TO_NEXT_LANG_OR_IME");
        eq(PinyinRaw.Key.LANGUAGE, PinyinRaw.keyOf(204, null, "PRESS", false), "KEYCODE_LANGUAGE_SWITCH");

        // Swipe typing and handwriting -> UNKNOWN
        eq(PinyinRaw.Key.UNKNOWN, PinyinRaw.keyOf(-10028, null, "PRESS", false), "GESTURE");
        eq(PinyinRaw.Key.UNKNOWN, PinyinRaw.keyOf(-10029, null, "PRESS", false), "GESTURE_FINISH");
        eq(PinyinRaw.Key.UNKNOWN, PinyinRaw.keyOf(-10034, null, "PRESS", false), "HANDWRITING_START");
        eq(PinyinRaw.Key.UNKNOWN, PinyinRaw.keyOf(-10035, null, "PRESS", false), "HANDWRITING_FINISH");
        eq(PinyinRaw.Key.UNKNOWN, PinyinRaw.keyOf(-10023, null, "PRESS", false), "HANDWRITING_RESULT");

        // DEL (67)
        eq(PinyinRaw.Key.BREAK, PinyinRaw.keyOf(67, null, "PRESS", true), "hardware DEL is BREAK");
        eq(PinyinRaw.Key.DELETE, PinyinRaw.keyOf(67, null, "PRESS", false), "soft DEL PRESS");
        eq(PinyinRaw.Key.DELETE, PinyinRaw.keyOf(67, null, "LONG_PRESS_DATA", false), "soft DEL LONG");
        eq(PinyinRaw.Key.DELETE, PinyinRaw.keyOf(67, null, "KEY_REPEAT", false), "soft DEL REPEAT");
        eq(PinyinRaw.Key.NONE, PinyinRaw.keyOf(67, null, "DOWN", false), "soft DEL DOWN");
        eq(PinyinRaw.Key.NONE, PinyinRaw.keyOf(67, null, "UP", false), "soft DEL UP");

        // Break codes (including 112 FORWARD_DEL without payload)
        int[] breakCodes = {
                62, 66, 160, 112, 19, 20, 21, 22,
                -10002, -10003, -10020, -10045, -10137,
                -10050, -10051, -10052, -10063,
                -10133, -10134, -10135, -10136,
                -10053, -10054, -10061
        };
        for (int c : breakCodes) {
            eq(PinyinRaw.Key.BREAK, PinyinRaw.keyOf(c, null, "PRESS", false), "break code " + c);
        }
        // 112 without payload must be BREAK, never ASCII 'p'
        eq(PinyinRaw.Key.BREAK, PinyinRaw.keyOf(112, null, "PRESS", false), "112 FORWARD_DEL is BREAK not letter");

        // Digit panel switches
        int[] panelCodes = { -10004, -10030, -10104, -10117, -10160, -10210 };
        for (int c : panelCodes) {
            eq(PinyinRaw.Key.DIGIT_PANEL, PinyinRaw.keyOf(c, "digit", "PRESS", false), "panel digit " + c);
            eq(PinyinRaw.Key.DIGIT_PANEL, PinyinRaw.keyOf(c, "SYMBOL_PAGE", "PRESS", false), "panel symbol " + c);
            eq(PinyinRaw.Key.DIGIT_PANEL, PinyinRaw.keyOf(c, "number_row", "PRESS", false), "panel number " + c);
            eq(PinyinRaw.Key.NONE, PinyinRaw.keyOf(c, "prime", "PRESS", false), "panel prime " + c);
            eq(PinyinRaw.Key.NONE, PinyinRaw.keyOf(c, null, "PRESS", false), "panel null " + c);
        }

        // Single-char CharSequence payloads
        eq(PinyinRaw.Key.DIGIT, PinyinRaw.keyOf(0, "2", "PRESS", false), "payload half-width digit");
        eq(PinyinRaw.Key.DIGIT, PinyinRaw.keyOf(0, "２", "PRESS", false), "payload full-width digit");
        eq(PinyinRaw.Key.BREAK, PinyinRaw.keyOf(0, "2", "PRESS", true), "hardware payload digit is BREAK");

        eq(PinyinRaw.Key.SEPARATOR, PinyinRaw.keyOf(75, "'", "PRESS", false), "apostrophe separator PRESS");
        eq(PinyinRaw.Key.SEPARATOR, PinyinRaw.keyOf(75, "\u02BC", "PRESS", false), "U+02BC separator PRESS");
        eq(PinyinRaw.Key.SEPARATOR, PinyinRaw.keyOf(75, "\u2019", "PRESS", false), "U+2019 separator PRESS");
        eq(PinyinRaw.Key.NONE, PinyinRaw.keyOf(75, "'", "DOWN", false), "separator DOWN is NONE");
        eq(PinyinRaw.Key.UNKNOWN, PinyinRaw.keyOf(75, "'", "PRESS", true), "hardware separator is UNKNOWN");

        eq(PinyinRaw.Key.LETTER, PinyinRaw.keyOf(0, "a", "PRESS", false), "ASCII letter PRESS");
        eq(PinyinRaw.Key.LETTER, PinyinRaw.keyOf(0, "Z", "PRESS", false), "ASCII uppercase PRESS");
        eq(PinyinRaw.Key.NONE, PinyinRaw.keyOf(0, "a", "DOWN", false), "ASCII letter DOWN");
        eq(PinyinRaw.Key.NONE, PinyinRaw.keyOf(0, "a", "UP", false), "ASCII letter UP");
        eq(PinyinRaw.Key.NONE, PinyinRaw.keyOf(0, "a", "ON_FOCUS", false), "ASCII letter ON_FOCUS");
        eq(PinyinRaw.Key.UNKNOWN, PinyinRaw.keyOf(0, "a", "SLIDE_UP", false), "ASCII letter SLIDE_UP is UNKNOWN");
        eq(PinyinRaw.Key.UNKNOWN, PinyinRaw.keyOf(0, "a", "LONG_PRESS_DATA", false), "ASCII letter LONG is UNKNOWN");
        eq(PinyinRaw.Key.UNKNOWN, PinyinRaw.keyOf(0, "a", "PRESS", true), "hardware ASCII letter is UNKNOWN");

        eq(PinyinRaw.Key.UNKNOWN, PinyinRaw.keyOf(0, "ğ", "PRESS", false), "non-ASCII letter Turkish");
        eq(PinyinRaw.Key.UNKNOWN, PinyinRaw.keyOf(0, "中", "PRESS", false), "non-ASCII letter CJK");
        eq(PinyinRaw.Key.BREAK, PinyinRaw.keyOf(0, "。", "PRESS", false), "punctuation payload is BREAK");
        eq(PinyinRaw.Key.BREAK, PinyinRaw.keyOf(0, ",", "PRESS", false), "comma payload is BREAK");

        // Text keys with non-length-1 payload -> BREAK
        eq(PinyinRaw.Key.BREAK, PinyinRaw.keyOf(-10009, "hello", "PRESS", false), "TEXT_COMMIT multi-char");
        eq(PinyinRaw.Key.BREAK, PinyinRaw.keyOf(-10027, "\uD83D\uDE00", "PRESS", false), "TEXT_EMOJI surrogate pair");
        eq(PinyinRaw.Key.BREAK, PinyinRaw.keyOf(-10071, "...", "PRESS", false), "TEXT_INLINE multi-char");
        eq(PinyinRaw.Key.NONE, PinyinRaw.keyOf(-10009, null, "PRESS", false), "TEXT_COMMIT null payload");

        // Payload null, PRESS, not hardware: KeyEvent letter & digit ranges
        eq(PinyinRaw.Key.LETTER, PinyinRaw.keyOf(29, null, "PRESS", false), "KEYCODE_A");
        eq(PinyinRaw.Key.LETTER, PinyinRaw.keyOf(48, null, "PRESS", false), "KEYCODE_T");
        eq(PinyinRaw.Key.LETTER, PinyinRaw.keyOf(54, null, "PRESS", false), "KEYCODE_Z");
        eq(PinyinRaw.Key.DIGIT, PinyinRaw.keyOf(7, null, "PRESS", false), "KEYCODE_0");
        eq(PinyinRaw.Key.DIGIT, PinyinRaw.keyOf(16, null, "PRESS", false), "KEYCODE_9");
        eq(PinyinRaw.Key.NONE, PinyinRaw.keyOf(29, null, "PRESS", true), "hardware KEYCODE_A is NONE");
        eq(PinyinRaw.Key.NONE, PinyinRaw.keyOf(29, null, "DOWN", false), "KEYCODE_A DOWN is NONE");

        // KeyEvent codes 69 (MINUS = ASCII 'E') and 115 (CAPS_LOCK = ASCII 's') without payload -> NONE
        eq(PinyinRaw.Key.NONE, PinyinRaw.keyOf(69, null, "PRESS", false), "69 without payload is NONE");
        eq(PinyinRaw.Key.NONE, PinyinRaw.keyOf(115, null, "PRESS", false), "115 without payload is NONE");
        eq(PinyinRaw.Key.NONE, PinyinRaw.keyOf(0, null, "PRESS", false), "0 without payload is NONE");
    }

    private static void testLetterOf() {
        eqChar('x', PinyinRaw.letterOf(0, "x"), "payload lowercase");
        eqChar('X', PinyinRaw.letterOf(0, "X"), "payload uppercase");
        eqChar('a', PinyinRaw.letterOf(29, null), "KEYCODE_A");
        eqChar('t', PinyinRaw.letterOf(48, null), "KEYCODE_T");
        eqChar('z', PinyinRaw.letterOf(54, null), "KEYCODE_Z");
        // Never treat a keycode as ASCII
        eqChar((char) 0, PinyinRaw.letterOf('x', null), "ASCII lowercase code rejected");
        eqChar((char) 0, PinyinRaw.letterOf('X', null), "ASCII uppercase code rejected");
        eqChar((char) 0, PinyinRaw.letterOf(112, null), "FORWARD_DEL 112 rejected");
        eqChar((char) 0, PinyinRaw.letterOf(69, null), "code 69 rejected");
        eqChar((char) 0, PinyinRaw.letterOf(115, null), "code 115 rejected");
    }

    private static void testLetters() {
        PinyinRaw.Letters l = new PinyinRaw.Letters();

        // Hooks installed while a word is open: its first letters were never seen
        type(l, "i");
        eq(null, l.raw(), "nothing is known before the first clear or write");
        l.breakHere(1000L);
        l.written(1016L);
        type(l, "x");
        eq("x", l.raw(), "known after the first break key and its write");

        // Normal typing
        l.clear();
        type(l, "ceshi");
        eq("ceshi", l.raw(), "normal typing");

        // Separators and Delete: xi'an -> xian; xi'a minus 2 -> xi
        l.clear();
        l.separator(); // ignored when empty
        eq(null, l.raw(), "separator on empty stays null");
        type(l, "xi");
        l.separator();
        type(l, "an");
        eq("xian", l.raw(), "raw strips separators for xi'an");
        l.delete(100L); // removes 'n' -> xi'a
        eq("xia", l.raw(), "after 1st delete: xi'a");
        l.delete(110L); // removes 'a' -> xi'
        l.delete(120L); // removes '\'' -> xi
        eq("xi", l.raw(), "xi'a minus 2 deletes equals xi");
        l.separator();
        l.separator(); // Gboard ignores a second separator in a row
        l.delete(130L);
        l.delete(140L);
        eq("x", l.raw(), "xi'' minus 2 deletes equals x");

        // Partial candidate: ceshi, breakHere, ma -> raw null; then breakHere + written -> clean, x -> "x"
        l.clear();
        type(l, "ceshi");
        l.breakHere(1000L);
        type(l, "ma");
        eq(null, l.raw(), "partial candidate keeps raw null");
        l.breakHere(2000L);
        l.written(2016L);
        eq(null, l.raw(), "clean after breakHere + written");
        l.letter('x');
        eq("x", l.raw(), "next letter after partial candidate commit");

        // Swipe typing: ni, unknown -> null until written
        l.clear();
        type(l, "ni");
        l.unknown();
        eq(null, l.raw(), "swipe typing makes raw null");
        l.letter('a');
        eq(null, l.raw(), "letters while unknown still return null");
        l.written(3000L);
        l.letter('x');
        eq(null, l.raw(), "a write without a break key does not prove that the composition ended");
        l.breakHere(4000L);
        l.written(4016L);
        l.letter('x');
        eq("x", l.raw(), "tracking resumes after the next break key and its write");

        // Letter typed between the key and the async write (16ms later)
        l.clear();
        type(l, "nihao");
        l.breakHere(1000L);
        l.letter('x');
        l.written(1016L);
        eq("x", l.raw(), "letter typed during async write window preserved");

        // Boundary at 500ms still kept; late write (>500ms after break) clears
        l.clear();
        type(l, "nihao");
        l.breakHere(1000L);
        l.letter('x');
        l.written(1500L);
        eq("x", l.raw(), "write at exact 500ms boundary preserves letter");

        l.clear();
        type(l, "nihao");
        l.breakHere(1000L);
        l.letter('x');
        l.written(1501L);
        eq(null, l.raw(), "late write >500ms after break clears buffer");

        // Gboard writes on its own while the composition stays open: letters before it are unknown
        l.clear();
        type(l, "ceshi");
        l.written(9000L);
        type(l, "hao");
        eq(null, l.raw(), "write in the middle of a composition makes raw null");

        // Letters that go straight into the field (password box, English mode) are not kept
        l.clear();
        l.delete(1000L); // Delete with nothing typed also opens the write window
        l.letter('a');
        l.written("a", 1016L);
        eq(null, l.raw(), "directly written letter is not kept");
        type(l, "bc");
        l.written("b", 1100L);
        eq("c", l.raw(), "second fast letter still on its way");
        l.written("C", 1110L);
        eq(null, l.raw(), "case does not matter for direct letters");
        l.letter('x');
        eq("x", l.raw(), "tracking goes on after direct letters");

        // Same letters again right after Enter: the write belongs to the composition before
        l.clear();
        l.letter('x');
        l.breakHere(1000L);
        l.letter('x');
        l.written("x", 1015L);
        eq("x", l.raw(), "new x is kept when the old x is written");

        // No 10s pause limit: 11s pause keeps ceshi complete
        l.clear();
        type(l, "ce");
        // Simulate 11s gap without any break or write
        type(l, "shi");
        eq("ceshi", l.raw(), "11s pause keeps ceshi complete");

        // 36 letters kept complete; 128 kept complete; >128 -> null
        l.clear();
        StringBuilder sb36 = new StringBuilder();
        for (int i = 0; i < 36; i++) {
            char c = (char) ('a' + (i % 26));
            l.letter(c);
            sb36.append(c);
        }
        eq(sb36.toString(), l.raw(), "36 letters kept complete");

        l.clear();
        StringBuilder sb128 = new StringBuilder();
        for (int i = 0; i < 128; i++) {
            char c = (char) ('a' + (i % 26));
            l.letter(c);
            sb128.append(c);
        }
        eq(sb128.toString(), l.raw(), "128 letters kept complete");
        l.letter('z');
        eq(null, l.raw(), "more than 128 letters becomes unknown (null)");
        l.delete(5000L);
        eq(null, l.raw(), "delete after overflow stays unknown until written/clear");

        // clear() after field change resets everything
        l.clear();
        type(l, "ceshi");
        l.clear();
        eq(null, l.raw(), "clear resets buffer after field change");
        l.letter('a');
        eq("a", l.raw(), "normal typing after clear");
    }

    private static void testRewrite() {
        // Main request: pinyin composing + digit -> raw letters + digits
        eq("x2", PinyinRaw.rewrite("汉2", "x"), "single letter + single digit");
        eq("x256", PinyinRaw.rewrite("汉256", "x"), "single letter + multi-digit merge");
        eq("nihao2", PinyinRaw.rewrite("你好2", "nihao"), "whole word + digit");
        eq("xian2", PinyinRaw.rewrite("西安2", "xian"), "separators already stripped");
        eq("X2", PinyinRaw.rewrite("汉2", "X"), "uppercase raw preserved");
        eq("x２", PinyinRaw.rewrite("汉２", "x"), "full-width digit tail");

        // Split-commit path (engines committing candidate then digits separately)
        eq("x", PinyinRaw.rewrite("汉", "x"), "tail-less candidate commit");
        eq("nihao", PinyinRaw.rewrite("你好", "nihao"), "tail-less whole word commit");

        // Length guard: raw must have at least as many letters as the CJK head has chars
        eq(null, PinyinRaw.rewrite("测试吗", "ma"), "raw shorter than 3-char CJK head rejected");
        eq(null, PinyinRaw.rewrite("测试吗2", "ma"), "raw shorter than 3-char CJK head + digit rejected");
        eq("nh", PinyinRaw.rewrite("你好", "nh"), "2-letter raw for 2 CJK chars allowed");
        eq("nh2", PinyinRaw.rewrite("你好2", "nh"), "2-letter raw for 2 CJK chars + digit allowed");

        // Empty / pure-digit commits never rewrite
        eq(null, PinyinRaw.rewrite("", "x"), "empty commit");
        eq(null, PinyinRaw.rewrite("2", "x"), "pure digit commit");
        eq(null, PinyinRaw.rewrite("256", "x"), "pure multi-digit commit");

        // No composing / non-ASCII raw
        eq(null, PinyinRaw.rewrite("汉2", null), "no composing");
        eq(null, PinyinRaw.rewrite("汉2", ""), "empty composing");
        eq(null, PinyinRaw.rewrite("汉2", "你hao"), "composing with CJK");
        eq(null, PinyinRaw.rewrite("汉2", "x2"), "composing with digits");

        // Raw passthrough (English paths) untouched
        eq(null, PinyinRaw.rewrite("x2", "x"), "raw + digits untouched");
        eq(null, PinyinRaw.rewrite("X2", "x"), "case-variant raw untouched");
        eq(null, PinyinRaw.rewrite("x", "x"), "raw commit untouched");

        // Candidate face must be pure CJK
        eq(null, PinyinRaw.rewrite("iphone2", "iph"), "English candidate untouched");
        eq(null, PinyinRaw.rewrite("小米SU72", "xiaomi"), "mixed letter/digit face untouched");
        eq(null, PinyinRaw.rewrite("汉。2", "x"), "punctuation face untouched");
        eq(null, PinyinRaw.rewrite("。", "x"), "pure punctuation face untouched");
    }

    private static void testHelpersAndGlobe() {
        // Character helpers
        check(PinyinRaw.isDigit('0') && PinyinRaw.isDigit('9'), "half-width digits");
        check(PinyinRaw.isDigit('０') && PinyinRaw.isDigit('９'), "full-width digits");
        check(!PinyinRaw.isDigit('a') && !PinyinRaw.isDigit('。'), "non-digits");

        check(PinyinRaw.isLatinLetters("xian"), "lowercase letters");
        check(PinyinRaw.isLatinLetters("Xian"), "mixed-case letters");
        check(!PinyinRaw.isLatinLetters("xi'an"), "separator is not a letter");
        check(!PinyinRaw.isLatinLetters("x2"), "digit is not a letter");
        check(!PinyinRaw.isLatinLetters(""), "empty is not letters");
        check(!PinyinRaw.isLatinLetters(null), "null is not letters");

        check(PinyinRaw.isCjkIdeographs("测试"), "basic CJK ideographs");
        check(PinyinRaw.isCjkIdeographs("㐀䶿"), "CJK Extension A ideographs");
        check(!PinyinRaw.isCjkIdeographs(null), "null is not CJK");
        check(!PinyinRaw.isCjkIdeographs(""), "empty is not CJK");
        check(!PinyinRaw.isCjkIdeographs("ceshi"), "ASCII letters excluded");
        check(!PinyinRaw.isCjkIdeographs("测试2"), "mixed digit excluded");
        check(!PinyinRaw.isCjkIdeographs("测试。"), "punctuation excluded");
        check(!PinyinRaw.isCjkIdeographs("测试a"), "mixed letter excluded");

        // Pinyin separator and language tag helpers
        check(PinyinRaw.isPinyinWithSeparator("ce'shi"), "pinyin with apostrophe");
        check(PinyinRaw.isPinyinWithSeparator("xi’an"), "pinyin with smart apostrophe");
        check(PinyinRaw.isPinyinWithSeparator("xiʼan"), "pinyin with modifier letter apostrophe");
        check(!PinyinRaw.isPinyinWithSeparator("Hello"), "plain Latin has no separator");
        check(!PinyinRaw.isPinyinWithSeparator("ağaç"), "Turkish is not pinyin");
        eq("ceshi", PinyinRaw.stripPinyinSeparators("ce'shi"), "strip separators");
        eq("xian", PinyinRaw.stripPinyinSeparators("xi’an"), "strip smart apostrophe");
        eq(null, PinyinRaw.stripPinyinSeparators("'"), "only separator returns null");

        check(PinyinRaw.isChineseLanguageTag("zh"), "zh tag");
        check(PinyinRaw.isChineseLanguageTag("zh-CN"), "zh-CN tag");
        check(PinyinRaw.isChineseLanguageTag("zh_CN"), "zh_CN locale");
        check(PinyinRaw.isChineseLanguageTag("zh-Hans-CN"), "zh-Hans-CN tag");
        check(!PinyinRaw.isChineseLanguageTag("en-US"), "en-US not Chinese");
        check(!PinyinRaw.isChineseLanguageTag("tr"), "tr not Chinese");
        check(!PinyinRaw.isChineseLanguageTag("zz"), "zz not Chinese");
        check(!PinyinRaw.isChineseLanguageTag(null), "null not Chinese");

        // Active Pinyin composition guard
        check(PinyinRaw.isActivePinyinComposition(true, false, false, "ceshi"),
                "CJK inline composing counts as active Pinyin");
        check(PinyinRaw.isActivePinyinComposition(false, false, true, "ceshi"),
                "Chinese keyboard without other inline text counts as active Pinyin");
        check(!PinyinRaw.isActivePinyinComposition(false, false, false, "its"),
                "\"it's\" in English / \"l'eau\" in French never triggers globe commit");
        check(!PinyinRaw.isActivePinyinComposition(false, true, false, "Hello"),
                "English composing never triggers globe commit");
        check(!PinyinRaw.isActivePinyinComposition(false, true, true, "Hello"),
                "English mode inside Chinese keyboard never triggers globe commit");
        check(!PinyinRaw.isActivePinyinComposition(false, false, false, "o"),
                "non-Chinese non-composing trailing letter never triggers globe commit");
        check(!PinyinRaw.isActivePinyinComposition(true, false, true, null),
                "null raw skips commit");

        // 500ms trailing CJK deduplication window
        check(PinyinRaw.shouldSuppressTrailingCjk("测试", 1000L, 1000L), "same timestamp suppressed");
        check(PinyinRaw.shouldSuppressTrailingCjk("汉", 1000L, 1500L), "at 500ms boundary suppressed");
        check(!PinyinRaw.shouldSuppressTrailingCjk("测试", 1000L, 1501L), "past 500ms allowed");
        check(!PinyinRaw.shouldSuppressTrailingCjk("测试", 0L, 1000L), "unset timestamp allowed");
        check(!PinyinRaw.shouldSuppressTrailingCjk("测试", 1200L, 1000L), "future timestamp allowed");
        check(!PinyinRaw.shouldSuppressTrailingCjk("ceshi", 1000L, 1100L), "ASCII commit never suppressed");
        check(!PinyinRaw.shouldSuppressTrailingCjk("。", 1000L, 1100L), "punctuation never suppressed");
        check(!PinyinRaw.shouldSuppressTrailingCjk("测试2", 1000L, 1100L), "mixed commit never suppressed");
    }

    private static void type(PinyinRaw.Letters letters, String text) {
        for (int i = 0; i < text.length(); i++) {
            letters.letter(text.charAt(i));
        }
    }
}
