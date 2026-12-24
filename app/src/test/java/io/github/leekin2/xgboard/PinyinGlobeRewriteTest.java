package io.github.leekin2.xgboard;

/**
 * PinyinGlobeRewrite regression tests: language/IME switch codes, raw ASCII letter extraction,
 * CJK ideograph guards, and the 500ms trailing-commit deduplication window.
 * Plain main() runner (the project ships no test framework): run with
 *   javac -d /tmp/xg-test app/src/main/java/io/github/leekin2/xgboard/PinyinGlobeRewrite.java \
 *         app/src/test/java/io/github/leekin2/xgboard/PinyinGlobeRewriteTest.java
 *   java -cp /tmp/xg-test io.github.leekin2.xgboard.PinyinGlobeRewriteTest
 */
public final class PinyinGlobeRewriteTest {

    private static int failures;

    private static void check(boolean cond, String msg) {
        if (!cond) {
            failures++;
            System.out.println("FAIL: " + msg);
        }
    }

    private static void eq(char expected, char actual, String msg) {
        if (expected != actual) {
            failures++;
            System.out.println("FAIL: " + msg + " expected=" + (int) expected + " actual=" + (int) actual);
        }
    }

    private static void eqStr(String expected, String actual, String msg) {
        boolean ok = expected == null ? actual == null : expected.equals(actual);
        if (!ok) {
            failures++;
            System.out.println("FAIL: " + msg + " expected=" + expected + " actual=" + actual);
        }
    }

    public static void main(String[] args) {
        // ===== Language / IME switch codes =====
        check(PinyinGlobeRewrite.isLanguageSwitch(-10000), "SWITCH_LANGUAGE");
        check(PinyinGlobeRewrite.isLanguageSwitch(-10011), "SWITCH_TO_NEXT_LANGUAGE");
        check(!PinyinGlobeRewrite.isLanguageSwitch(-10022), "SHOW_SYSTEM_IME_PICKER must not trigger commit");
        check(PinyinGlobeRewrite.isLanguageSwitch(-10197), "SWITCH_TO_NEXT_LANG_OR_IME");
        check(PinyinGlobeRewrite.isLanguageSwitch(PinyinGlobeRewrite.KEYCODE_LANGUAGE_SWITCH), "KEYCODE_LANGUAGE_SWITCH");
        check(!PinyinGlobeRewrite.isLanguageSwitch(0), "zero is not language switch");
        check(!PinyinGlobeRewrite.isLanguageSwitch(-10002), "candidate select is not language switch");
        check(!PinyinGlobeRewrite.isLanguageSwitch(-10030), "symbol panel switch is not language switch");
        check(!PinyinGlobeRewrite.isLanguageSwitch(-10216), "IME_COMMIT_TEXT is not language switch");
        check(!PinyinGlobeRewrite.isLanguageSwitch(62), "SPACE is not language switch");
        check(!PinyinGlobeRewrite.isLanguageSwitch(66), "ENTER is not language switch");

        // ===== Ignored keycodes (-10216 IME_COMMIT_TEXT and -10022 SHOW_SYSTEM_IME_PICKER) =====
        check(PinyinGlobeRewrite.isIgnoredKeycode(-10216), "IME_COMMIT_TEXT ignored");
        check(PinyinGlobeRewrite.isIgnoredKeycode(-10022), "SHOW_SYSTEM_IME_PICKER ignored");
        check(!PinyinGlobeRewrite.isIgnoredKeycode(-10000), "SWITCH_LANGUAGE not ignored");
        check(!PinyinGlobeRewrite.isIgnoredKeycode(29), "KEYCODE_A not ignored");

        // ===== Active Pinyin composition guard =====
        check(PinyinGlobeRewrite.isPinyinWithSeparator("ce'shi"), "pinyin with apostrophe");
        check(PinyinGlobeRewrite.isPinyinWithSeparator("xi’an"), "pinyin with smart apostrophe");
        check(!PinyinGlobeRewrite.isPinyinWithSeparator("Hello"), "plain Latin has no separator");
        check(!PinyinGlobeRewrite.isPinyinWithSeparator("ağaç"), "Turkish is not pinyin");
        eqStr("ceshi", PinyinGlobeRewrite.stripPinyinSeparators("ce'shi"), "strip separators");
        check(PinyinGlobeRewrite.isChineseLanguageTag("zh"), "zh tag");
        check(PinyinGlobeRewrite.isChineseLanguageTag("zh-CN"), "zh-CN tag");
        check(PinyinGlobeRewrite.isChineseLanguageTag("zh_CN"), "zh_CN locale");
        check(PinyinGlobeRewrite.isChineseLanguageTag("zh-Hans-CN"), "zh-Hans-CN tag");
        check(!PinyinGlobeRewrite.isChineseLanguageTag("en-US"), "en-US not Chinese");
        check(!PinyinGlobeRewrite.isChineseLanguageTag("tr"), "tr not Chinese");
        check(!PinyinGlobeRewrite.isChineseLanguageTag("zz"), "zz not Chinese");
        check(!PinyinGlobeRewrite.isChineseLanguageTag(null), "null not Chinese");

        check(PinyinGlobeRewrite.isActivePinyinComposition(true, false, false, false, "ceshi"),
                "CJK inline composing counts as active Pinyin");
        check(PinyinGlobeRewrite.isActivePinyinComposition(false, true, false, false, "ceshi"),
                "Pinyin separator composing counts as active Pinyin");
        check(PinyinGlobeRewrite.isActivePinyinComposition(false, false, false, true, "ceshi"),
                "Chinese subtype without inline composing counts as active Pinyin");
        check(!PinyinGlobeRewrite.isActivePinyinComposition(false, false, true, false, "Hello"),
                "English composing never triggers globe commit");
        check(!PinyinGlobeRewrite.isActivePinyinComposition(false, false, true, false, "aa"),
                "Turkish composing never triggers globe commit");
        check(!PinyinGlobeRewrite.isActivePinyinComposition(false, false, true, true, "Hello"),
                "English mode inside Chinese keyboard never triggers globe commit");
        check(!PinyinGlobeRewrite.isActivePinyinComposition(false, false, false, false, "o"),
                "non-Chinese non-composing trailing letter never triggers globe commit");
        check(!PinyinGlobeRewrite.isActivePinyinComposition(true, false, false, true, null),
                "null raw skips commit");

        // ===== RawLetterBuffer: pause (>10s), overflow (>32), invalidate =====
        PinyinGlobeRewrite.RawLetterBuffer buf = new PinyinGlobeRewrite.RawLetterBuffer();
        buf.append('c', 100L);
        buf.append('e', 200L);
        buf.append('s', 11_300L);
        buf.append('h', 11_400L);
        buf.append('i', 11_500L);
        eqStr(null, buf.snapshot(11_600L), "pause >10s invalidates whole buffer");
        buf.clear();
        for (int i = 0; i < 36; i++) {
            buf.append((char) ('a' + (i % 26)), 1000L + i * 10L);
        }
        eqStr(null, buf.snapshot(1500L), "36 letters invalidates buffer instead of truncating");
        buf.clear();
        buf.append('a', 2000L);
        buf.invalidate();
        buf.append('a', 2010L);
        eqStr(null, buf.snapshot(2020L), "non-ASCII char invalidates buffer until clear");
        buf.clear();
        buf.append('c', 3000L);
        buf.append('e', 3010L);
        eqStr("ce", buf.snapshot(3020L), "clear restores tracking");

        // ===== Raw ASCII letter extraction (payload == null path: KeyEvent.KEYCODE_A..Z is 29..54) =====
        eq('a', PinyinGlobeRewrite.extractAsciiLetterFromCode(29), "KEYCODE_A");
        eq('t', PinyinGlobeRewrite.extractAsciiLetterFromCode(48), "KEYCODE_T (48) maps to 't' when payload is null");
        eq('z', PinyinGlobeRewrite.extractAsciiLetterFromCode(54), "KEYCODE_Z");
        eq('x', PinyinGlobeRewrite.extractAsciiLetterFromCode('x'), "ASCII lowercase");
        eq('X', PinyinGlobeRewrite.extractAsciiLetterFromCode('X'), "ASCII uppercase");
        eq((char) 0, PinyinGlobeRewrite.extractAsciiLetterFromCode('7'), "ASCII digit 7 excluded");
        eq((char) 0, PinyinGlobeRewrite.extractAsciiLetterFromCode('9'), "ASCII digit 9 excluded");
        eq((char) 0, PinyinGlobeRewrite.extractAsciiLetterFromCode(7), "KEYCODE_0 excluded");
        eq((char) 0, PinyinGlobeRewrite.extractAsciiLetterFromCode(62), "SPACE excluded");
        eq((char) 0, PinyinGlobeRewrite.extractAsciiLetterFromCode(-10000), "negative keycode excluded");

        // ===== CJK ideograph guards =====
        check(PinyinGlobeRewrite.isCjkIdeographs("测试"), "basic CJK ideographs");
        check(PinyinGlobeRewrite.isCjkIdeographs("㐀䶿"), "CJK Extension A ideographs");
        check(!PinyinGlobeRewrite.isCjkIdeographs(null), "null is not CJK");
        check(!PinyinGlobeRewrite.isCjkIdeographs(""), "empty is not CJK");
        check(!PinyinGlobeRewrite.isCjkIdeographs("ceshi"), "ASCII letters excluded");
        check(!PinyinGlobeRewrite.isCjkIdeographs("测试2"), "mixed digit excluded");
        check(!PinyinGlobeRewrite.isCjkIdeographs("测试。"), "punctuation excluded");
        check(!PinyinGlobeRewrite.isCjkIdeographs("测试a"), "mixed letter excluded");

        // ===== 500ms trailing CJK deduplication window =====
        check(PinyinGlobeRewrite.shouldSuppressTrailingCjk("测试", 1000L, 1000L), "same timestamp suppressed");
        check(PinyinGlobeRewrite.shouldSuppressTrailingCjk("汉", 1000L, 1500L), "at 500ms boundary suppressed");
        check(!PinyinGlobeRewrite.shouldSuppressTrailingCjk("测试", 1000L, 1501L), "past 500ms allowed");
        check(!PinyinGlobeRewrite.shouldSuppressTrailingCjk("测试", 0L, 1000L), "unset timestamp allowed");
        check(!PinyinGlobeRewrite.shouldSuppressTrailingCjk("测试", 1200L, 1000L), "future timestamp allowed");
        check(!PinyinGlobeRewrite.shouldSuppressTrailingCjk("ceshi", 1000L, 1100L), "ASCII commit never suppressed");
        check(!PinyinGlobeRewrite.shouldSuppressTrailingCjk("。", 1000L, 1100L), "punctuation never suppressed");
        check(!PinyinGlobeRewrite.shouldSuppressTrailingCjk("测试2", 1000L, 1100L), "mixed commit never suppressed");

        if (failures > 0) {
            System.out.println("PinyinGlobeRewriteTest: " + failures + " FAILURES");
            System.exit(1);
        }
        System.out.println("PinyinGlobeRewriteTest: ALL PASSED");
    }
}
