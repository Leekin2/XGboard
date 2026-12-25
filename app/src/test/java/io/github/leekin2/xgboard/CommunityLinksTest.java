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
 * Verifies CommunityLinks constants, formatting helpers, single-definition address guard,
 * and translated strings across all five app locales.
 * Plain main() runner (the project ships no test framework).
 */
public final class CommunityLinksTest {

    private static final String EXPECTED_SHA256 =
            "7317354589efffd88450561b739c52dcd671472ccfb75ec1daa0b89fbe81f0fd";

    private static final String[] LOCALE_DIRS = {
            "values", "values-tr", "values-zh", "values-es", "values-ru"
    };

    private static final String[] KEYS = {
            "g_community",
            "link_telegram",
            "link_telegram_summary",
            "link_github_summary",
            "link_coffee",
            "link_coffee_summary",
            "link_coffee_warning",
            "link_coffee_copied"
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
    }

    private static void testSingleAddressOccurrence() throws IOException {
        Path mainRoot = Paths.get("app", "src", "main");
        check(Files.isDirectory(mainRoot), "app/src/main exists");
        Pattern addrPattern = Pattern.compile("0x[0-9a-fA-F]{40}");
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
                Matcher m = addrPattern.matcher(text);
                while (m.find()) {
                    hits.add(mainRoot.relativize(file).toString().replace('\\', '/'));
                }
            }
        }

        eq(1, hits.size(), "0x40-hex occurrence count under app/src/main: " + hits);
        if (hits.size() == 1) {
            eq("java/io/github/leekin2/xgboard/CommunityLinks.java", hits.get(0),
                    "sole address occurrence in CommunityLinks.java");
        }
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
                    check(!lower.contains("t.me") && !lower.contains("github.com"),
                            dir + ":" + key + " contains no URL");
                }
            }

            String warning = map.get("link_coffee_warning");
            if (warning != null) {
                check(warning.contains("USDT") && warning.contains("ERC20"),
                        dir + ":link_coffee_warning mentions USDT and ERC20");
            }
        }

        Map<String, String> en = byLocale.get("values");
        if (en != null) {
            for (String dir : LOCALE_DIRS) {
                if ("values".equals(dir)) continue;
                Map<String, String> loc = byLocale.get(dir);
                if (loc == null) continue;
                for (String key : KEYS) {
                    if ("g_community".equals(key) || key.startsWith("link_coffee")) {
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
            map.put(el.getAttribute("name"), el.getTextContent());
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
