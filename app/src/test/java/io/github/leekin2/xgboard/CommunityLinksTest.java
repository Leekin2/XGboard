package io.github.leekin2.xgboard;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

/**
 * Verifies CommunityLinks constants, formatting helpers, single-definition address and support
 * link guards, the donation entry card and sub-page above the links panel, and translated strings
 * across all five app locales.
 * Plain main() runner (the project ships no test framework).
 */
public final class CommunityLinksTest {

    private static final String EXPECTED_SHA256 =
            "7317354589efffd88450561b739c52dcd671472ccfb75ec1daa0b89fbe81f0fd";
    private static final String EXPECTED_COFFEE_URL = "https://buymeacoffee.com/leekin";
    private static final String EXPECTED_SPONSORS_URL = "https://github.com/sponsors/Leekin2";

    private static final String[] LOCALE_DIRS = {
            "values", "values-tr", "values-zh", "values-es", "values-ru"
    };

    private static final String[] KEYS = {
            "back",
            "g_community",
            "link_telegram",
            "link_telegram_summary",
            "link_github_summary",
            "g_donate",
            "g_donate_summary",
            "link_coffee_card",
            "link_coffee_card_summary",
            "link_sponsors",
            "link_sponsors_summary",
            "link_coffee",
            "link_coffee_summary",
            "link_coffee_warning",
            "link_coffee_copied"
    };

    /** The donation card and sub-page texts from top to bottom. */
    private static final String[] DONATE_KEYS = {
            "g_donate", "g_donate_summary", "link_coffee_card", "link_coffee_card_summary",
            "link_sponsors", "link_sponsors_summary", "link_coffee"
    };

    /** Locale, then one text for each of the DONATE_KEYS. */
    private static final String[][] DONATE_TEXTS = {
            {"values", "Donations", "Entirely up to you",
                    "Buy me a coffee by card", "Entirely up to you. Opens my Buy Me a Coffee page.",
                    "Sponsor me on GitHub", "For GitHub users. Opens my GitHub Sponsors page.",
                    "Buy me a coffee with USDT"},
            {"values-tr", "Bağış hesapları", "Tamamen isteğe bağlı",
                    "Kartla kahve ısmarla", "Tamamen isteğe bağlı. Buy Me a Coffee sayfam açılır.",
                    "GitHub'dan destek ol", "GitHub hesabı olanlar için. GitHub Sponsors sayfam açılır.",
                    "USDT ile kahve ısmarla"},
            {"values-es", "Donaciones", "Totalmente opcional",
                    "Invítame a un café con tarjeta", "Totalmente opcional. Abre mi página de Buy Me a Coffee.",
                    "Patrocíname en GitHub", "Para usuarios de GitHub. Abre mi página de GitHub Sponsors.",
                    "Invítame a un café con USDT"},
            {"values-ru", "Пожертвования", "Только по желанию",
                    "Угостить меня кофе с карты", "Только по желанию. Откроется моя страница Buy Me a Coffee.",
                    "Поддержать меня на GitHub", "Для пользователей GitHub. Откроется моя страница GitHub Sponsors.",
                    "Угостить меня кофе через USDT"},
            {"values-zh", "捐赠", "完全自愿",
                    "刷卡请我喝杯咖啡", "完全自愿。将打开我的 Buy Me a Coffee 页面。",
                    "在 GitHub 上赞助我", "适合 GitHub 用户。将打开我的 GitHub Sponsors 页面。",
                    "用 USDT 请我喝杯咖啡"},
    };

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

    public static void main(String[] args) throws Exception {
        testAddressAndFormatting();
        testSingleAddressOccurrence();
        testPanels();
        testStrings();

        if (failures > 0) {
            System.out.println("CommunityLinksTest: " + failures + " FAILURES");
            System.exit(1);
        }
        System.out.println("CommunityLinksTest: ALL PASSED");
    }

    private static void testAddressAndFormatting() throws Exception {
        String addr = CommunityLinks.DONATE_USDT_ERC20;
        check(addr != null && Pattern.matches("^0x[0-9a-fA-F]{40}$", addr),
                "address matches ^0x[0-9a-fA-F]{40}$");
        if (addr != null) {
            eq(EXPECTED_SHA256, sha256Hex(addr), "address SHA-256");

            String shown = CommunityLinks.displayAddress(addr);
            String[] lines = shown.split("\n", -1);
            eq(2, lines.length, "displayAddress line count");
            if (lines.length == 2) {
                eq(21, lines[0].length(), "displayAddress first line length");
                eq(21, lines[1].length(), "displayAddress second line length");
                eq(addr, lines[0] + lines[1], "displayAddress rejoined");
            }
        }

        eq("t.me/Xgooogle", CommunityLinks.displayUrl(CommunityLinks.TELEGRAM_URL),
                "displayUrl telegram");
        eq("github.com/Leekin2/XGboard", CommunityLinks.displayUrl(CommunityLinks.GITHUB_URL),
                "displayUrl github");
        eq(EXPECTED_COFFEE_URL, CommunityLinks.COFFEE_URL, "support page link");
        eq("buymeacoffee.com/leekin", CommunityLinks.displayUrl(CommunityLinks.COFFEE_URL),
                "displayUrl support page");
        eq(EXPECTED_SPONSORS_URL, CommunityLinks.SPONSORS_URL, "sponsors page link");
        eq("github.com/sponsors/Leekin2", CommunityLinks.displayUrl(CommunityLinks.SPONSORS_URL),
                "displayUrl sponsors page");
    }

    private static void testSingleAddressOccurrence() throws IOException {
        Path mainRoot = Paths.get("app", "src", "main");
        check(Files.isDirectory(mainRoot), "app/src/main exists");
        checkSoleOccurrence(mainRoot, Pattern.compile("0x[0-9a-fA-F]{40}"), "address");
        checkSoleOccurrence(mainRoot, Pattern.compile("(?i)buymeacoffee\\.com"), "support page link");
        checkSoleOccurrence(mainRoot, Pattern.compile("(?i)github\\.com/sponsors"), "sponsors page link");
    }

    private static void checkSoleOccurrence(Path mainRoot, Pattern pattern, String what) throws IOException {
        List<String> hits = new ArrayList<>();

        try (Stream<Path> walk = Files.walk(mainRoot)) {
            List<Path> files = walk
                    .filter(Files::isRegularFile)
                    .filter(p -> {
                        String name = p.getFileName().toString();
                        return name.endsWith(".java") || name.endsWith(".kt") || name.endsWith(".xml");
                    })
                    .toList();
            for (Path file : files) {
                String text = Files.readString(file, StandardCharsets.UTF_8);
                Matcher m = pattern.matcher(text);
                while (m.find()) {
                    hits.add(mainRoot.relativize(file).toString().replace('\\', '/'));
                }
            }
        }

        eq(1, hits.size(), what + " occurrence count under app/src/main: " + hits);
        if (hits.size() == 1) {
            eq("java/io/github/leekin2/xgboard/CommunityLinks.java", hits.get(0),
                    "sole " + what + " occurrence in CommunityLinks.java");
        }
    }

    /** Both designs: the donation card right above Telegram and GitHub, opening the donation sub-page. */
    private static void testPanels() throws IOException {
        String app = Files.readString(Paths.get("app", "src", "main", "kotlin", "io", "github",
                "leekin2", "xgboard", "MainActivity.kt"), StandardCharsets.UTF_8);

        String sub = functionBody(app, "SubPage(");
        check(sub.contains("BackHandler("), "SubPage has BackHandler");

        for (String design : new String[] {"X", "M"}) {
            String cardCall = design + "DonateCard(onDonate)";
            String cardName = design + "DonateCard(";
            String donateName = design + "Donate()";
            String linksName = design + "Community()";
            String subPageName = design + "SubPage(";

            check(Pattern.compile("\\n +" + Pattern.quote(cardCall) + "\\R +" + Pattern.quote(linksName) + "\\R")
                    .matcher(app).find(), cardCall + " is called right above " + linksName);

            String card = functionBody(app, cardName);
            for (String needed : new String[] {"R.string.g_donate)", "R.string.g_donate_summary)",
                    "Icons.Rounded.Favorite", "Color(0xFFBF3989)"}) {
                check(card.contains(needed), cardName + " contains " + needed);
            }
            for (String moved : new String[] {"COFFEE", "SPONSORS", "DONATE_USDT", "copyDonateAddress"}) {
                check(!card.contains(moved), cardName + " does not contain " + moved);
            }

            String donate = functionBody(app, donateName);
            check(!donate.contains("R.string.g_donate)"), donateName + " has no group title");
            checkOrder(donateName, donate,
                    "R.string.link_coffee_card)",
                    "openUrl(CommunityLinks.COFFEE_URL)",
                    "CommunityLinks.displayUrl(CommunityLinks.COFFEE_URL)",
                    "R.string.link_sponsors)",
                    "openUrl(CommunityLinks.SPONSORS_URL)",
                    "CommunityLinks.displayUrl(CommunityLinks.SPONSORS_URL)",
                    "R.string.link_coffee)",
                    "::copyDonateAddress",
                    "CommunityLinks.displayAddress(CommunityLinks.DONATE_USDT_ERC20)",
                    "R.string.link_coffee_warning)");

            eq(1, callCount(app, donateName), donateName + " called exactly once");
            check(Pattern.compile(Pattern.quote(subPageName) + "[^\\n]*\\{\\s*" + Pattern.quote(donateName) + "\\s*\\}")
                    .matcher(app).find(), donateName + " is called inside " + subPageName);

            String subPage = functionBody(app, subPageName);
            check(subPage.contains("ArrowBack"), subPageName + " has ArrowBack");
            check(subPage.contains("R.string.back)"), subPageName + " has R.string.back)");

            String links = functionBody(app, linksName);
            checkOrder(linksName, links,
                    "R.string.g_community)",
                    "R.string.link_telegram)",
                    "openUrl(CommunityLinks.TELEGRAM_URL)",
                    "openUrl(CommunityLinks.GITHUB_URL)");
            for (String moved : new String[] {"COFFEE", "SPONSORS", "DONATE", "copyDonateAddress",
                    "link_coffee", "link_sponsors"}) {
                check(!links.contains(moved), linksName + " has only Telegram and GitHub, not " + moved);
            }
            if ("M".equals(design)) {
                eq("0/1", rowPositions(card), cardName + " row position");
                eq("0/3 1/3 2/3", rowPositions(donate), donateName + " row positions");
                eq("0/2 1/2", rowPositions(links), linksName + " row positions");
            }
        }
    }

    private static int callCount(String source, String call) {
        int count = 0;
        int from = 0;
        while ((from = source.indexOf(call, from)) >= 0) {
            String before = source.substring(Math.max(0, from - 12), from);
            if (!before.endsWith("fun ")) count++;
            from += call.length();
        }
        return count;
    }

    private static String functionBody(String source, String name) {
        int start = source.indexOf("private fun " + name);
        int end = source.indexOf("\n    @Composable", start);
        check(start >= 0 && end > start, name + " found");
        return start >= 0 && end > start ? source.substring(start, end) : "";
    }

    /** Every part stands exactly once in the body, in the given order. */
    private static void checkOrder(String name, String body, String... parts) {
        int last = -1;
        for (String part : parts) {
            int at = body.indexOf(part);
            check(at > last, name + ": " + part + " in its place");
            check(at >= 0 && body.indexOf(part, at + 1) < 0, name + ": " + part + " exactly once");
            last = Math.max(last, at);
        }
    }

    /** "index/count" of each Material row; they decide which corners are round. */
    private static String rowPositions(String body) {
        Matcher m = Pattern.compile("MItem\\(\\s*(\\d+), (\\d+),").matcher(body);
        List<String> found = new ArrayList<>();
        while (m.find()) {
            found.add(m.group(1) + "/" + m.group(2));
        }
        return String.join(" ", found);
    }

    private static void testStrings() throws Exception {
        Path resRoot = Paths.get("app", "src", "main", "res");
        Map<String, Map<String, String>> byLocale = new HashMap<>();

        for (String dir : LOCALE_DIRS) {
            Path xml = resRoot.resolve(dir).resolve("strings.xml");
            check(Files.isRegularFile(xml), dir + "/strings.xml exists");
            Map<String, String> map = parseStrings(xml);
            byLocale.put(dir, map);

            for (String key : KEYS) {
                String val = map.get(key);
                check(val != null && !val.trim().isEmpty(), dir + ":" + key + " present and non-empty");
                if (val == null) continue;
                check(!val.contains("%"), dir + ":" + key + " contains no %");
                if (key.endsWith("_summary")) {
                    String lower = val.toLowerCase(Locale.ROOT);
                    check(!lower.contains("t.me") && !lower.contains("github.com")
                                    && !lower.contains("buymeacoffee"),
                            dir + ":" + key + " contains no URL");
                }
            }

            String warning = map.get("link_coffee_warning");
            if (warning != null) {
                check(warning.contains("USDT") && warning.contains("ERC20"),
                        dir + ":link_coffee_warning mentions USDT and ERC20");
            }
        }

        for (String[] row : DONATE_TEXTS) {
            Map<String, String> map = byLocale.get(row[0]);
            eq(DONATE_KEYS.length + 1, row.length, row[0] + " has a text for every key");
            for (int i = 0; i < DONATE_KEYS.length; i++) {
                eq(row[i + 1], map.get(DONATE_KEYS[i]), row[0] + ":" + DONATE_KEYS[i]);
            }
        }

        Map<String, String> en = byLocale.get("values");
        if (en != null) {
            for (String dir : LOCALE_DIRS) {
                if ("values".equals(dir)) continue;
                Map<String, String> loc = byLocale.get(dir);
                if (loc == null) continue;
                for (String key : KEYS) {
                    if (key.startsWith("g_") || key.startsWith("link_coffee") || key.startsWith("link_sponsors")
                            || "back".equals(key)) {
                        String enVal = en.get(key);
                        String locVal = loc.get(key);
                        check(locVal != null && !locVal.equals(enVal),
                                dir + ":" + key + " localized (differs from English)");
                    }
                }
            }
        }
    }

    private static Map<String, String> parseStrings(Path xml) throws Exception {
        DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
        Document doc = f.newDocumentBuilder().parse(xml.toFile());
        NodeList nodes = doc.getElementsByTagName("string");
        Map<String, String> map = new HashMap<>();
        for (int i = 0; i < nodes.getLength(); i++) {
            Element el = (Element) nodes.item(i);
            map.put(el.getAttribute("name"), el.getTextContent().replace("\\'", "'"));
        }
        return map;
    }

    private static String sha256Hex(String s) throws Exception {
        byte[] digest = MessageDigest.getInstance("SHA-256")
                .digest(s.getBytes(StandardCharsets.UTF_8));
        StringBuilder sb = new StringBuilder(digest.length * 2);
        for (byte b : digest) {
            sb.append(String.format("%02x", b & 0xff));
        }
        return sb.toString();
    }
}
