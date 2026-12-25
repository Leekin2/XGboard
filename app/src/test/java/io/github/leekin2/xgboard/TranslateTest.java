package io.github.leekin2.xgboard;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpServer;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.PriorityQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Unit tests for TranslateClient and TranslateFlow: request parsing, JSON/prompt building,
 * reply parsing, output cleaning, local HTTP behavior (including keep-alive connection reuse),
 * flow state machine (hedged parallel attempts, fallback, deduplication) and Enter-key hold.
 * Plain main() runner (no test framework dependency).
 */
public final class TranslateTest {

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
        testParseRequest();
        testConfigAndPrompt();
        testReplyParsing();
        testClean();
        testLocalHttp();
        testFlowBasics();
        testFlowHedgeAndFallback();
        testFlowLimitsAndErrors();
        testFlowEnterHold();

        if (failures > 0) {
            System.out.println("TranslateTest: " + failures + " FAILURES");
            System.exit(1);
        }
        System.out.println("TranslateTest: ALL PASSED");
    }

    private static void testParseRequest() {
        TranslateClient.Request r = TranslateClient.parseRequest("(hello world) from en to tr");
        check(r != null, "simple request parsed");
        eq("hello world", r.text, "simple text");
        eq("en", r.source, "simple source");
        eq("tr", r.target, "simple target");
        check(!r.isHealthCheck(), "not health check");

        TranslateClient.Request hc = TranslateClient.parseRequest("(hi) from en to es");
        check(hc != null && hc.isHealthCheck(), "health check recognized");

        TranslateClient.Request tricky = TranslateClient.parseRequest(
                "(a) from x to y\nline (2) [ok]) from auto to zh-CN");
        check(tricky != null, "tricky request parsed");
        eq("a) from x to y\nline (2) [ok]", tricky.text, "tricky text preserved");
        eq("auto", tricky.source, "tricky source");
        eq("zh-CN", tricky.target, "tricky target");

        TranslateClient.Request brackets = TranslateClient.parseRequest("((nested) (brackets)) from de to fr");
        check(brackets != null, "brackets request parsed");
        eq("(nested) (brackets)", brackets.text, "brackets preserved");

        TranslateClient.Request empty = TranslateClient.parseRequest("() from en to es");
        check(empty != null, "empty text request parsed");
        eq("", empty.text, "empty text");
        eq("en", empty.source, "empty source");
        eq("es", empty.target, "empty target");

        eq(null, TranslateClient.parseRequest(null), "null raw");
        eq(null, TranslateClient.parseRequest(""), "empty raw");
        eq(null, TranslateClient.parseRequest("hello from en to es"), "missing leading paren");
        eq(null, TranslateClient.parseRequest("(hello) from en"), "missing to");
        eq(null, TranslateClient.parseRequest("(hello) from  to es"), "empty source rejected");
        eq(null, TranslateClient.parseRequest("(hello) from en to "), "empty target rejected");
        eq(null, TranslateClient.parseRequest("(hello) from en to es extra"), "whitespace in target rejected");
    }

    private static void testConfigAndPrompt() {
        eq(null, TranslateClient.Config.of(false, "secret", "", ""), "off gives null");
        eq(null, TranslateClient.Config.of(true, "   ", "", ""), "default url without key gives null");
        eq(null, TranslateClient.Config.of(true, "k", "http://example.com/v1", "m"), "http rejected");
        eq(null, TranslateClient.Config.of(true, "k", "https://", "m"), "bare https rejected");
        eq(null, TranslateClient.Config.of(true, "k", "https://my.server/v1", ""), "own server without model gives null");

        TranslateClient.Config def = TranslateClient.Config.of(true, " AI za\n123\t ", "", "");
        check(def != null, "default config valid");
        eq("AIza123", def.key, "key whitespace stripped");
        eq(TranslateClient.DEFAULT_URL, def.url, "default url");
        eq(Arrays.asList("gemini-3.1-flash-lite", "gemini-3.5-flash-lite"), def.models,
                "two default models with 3.1 first");
        check(def.isDefaultUrl(), "isDefaultUrl true");

        TranslateClient.Config own = TranslateClient.Config.of(
                true, "", "  HTTPS://api.example.com/v1/chat/completions///  ", " m1 , , m2 , m3 ");
        check(own != null, "own server without key allowed");
        eq("", own.key, "empty key allowed on own server");
        eq("https://api.example.com/v1", own.url, "trailing slash and /chat/completions stripped");
        eq(Arrays.asList("m1", "m2", "m3"), own.models, "comma-separated models");
        check(!own.isDefaultUrl(), "own server is not default url");

        TranslateClient.Config defCopy = TranslateClient.Config.of(
                true, "AIza123", TranslateClient.DEFAULT_URL + "/chat/completions/", "");
        eq(def, defCopy, "Config equals");

        // languageName special cases
        eq("Turkish (tr)", TranslateClient.languageName("tr"), "tr display name");
        eq("Simplified Chinese (zh)", TranslateClient.languageName("zh"), "zh");
        eq("Simplified Chinese (zh-CN)", TranslateClient.languageName("zh-CN"), "zh-CN");
        eq("Simplified Chinese (zh-Hans)", TranslateClient.languageName("zh-Hans"), "zh-Hans");
        eq("Traditional Chinese (zh-TW)", TranslateClient.languageName("zh-TW"), "zh-TW");
        eq("Traditional Chinese (zh-HK)", TranslateClient.languageName("zh-HK"), "zh-HK");
        eq("Traditional Chinese (zh-Hant)", TranslateClient.languageName("zh-Hant"), "zh-Hant");
        eq("Brazilian Portuguese (pt)", TranslateClient.languageName("pt"), "pt");
        eq("Brazilian Portuguese (pt-BR)", TranslateClient.languageName("pt-BR"), "pt-BR");
        eq("Hebrew (iw)", TranslateClient.languageName("iw"), "iw");
        eq("Javanese (jw)", TranslateClient.languageName("jw"), "jw");
        eq("Norwegian Bokmål (no)", TranslateClient.languageName("no"), "no");
        eq("qzz", TranslateClient.languageName("qzz"), "unknown code falls back to code");

        // Prompt for auto and fixed source
        String pAuto = TranslateClient.systemPrompt("auto", "tr");
        check(pAuto.contains("from the language it is written in into Turkish (tr)."), "auto prompt source");
        check(pAuto.contains("already in Turkish (tr), return it unchanged."), "auto prompt target");
        String pFixed = TranslateClient.systemPrompt("en", "zh-CN");
        check(pFixed.contains("from English (en) into Simplified Chinese (zh-CN)."), "fixed prompt source/target");

        // JSON body round trip + reasoning_effort rules
        String weird = "Say \"hi\" \\ path\nline2 😀 مرحبا \u0007\t\b";
        String bodyLite = TranslateClient.buildRequestBody(def, "gemini-3.1-flash-lite", weird, "auto", "tr");
        JSONObject jLite = new JSONObject(bodyLite);
        eq("gemini-3.1-flash-lite", jLite.getString("model"), "body model");
        eq(false, jLite.getBoolean("stream"), "stream false");
        check(!jLite.has("temperature"), "no temperature");
        check(!jLite.has("max_tokens"), "no max_tokens");
        eq("minimal", jLite.getString("reasoning_effort"), "flash-lite minimal effort");
        JSONArray msgs = jLite.getJSONArray("messages");
        eq(2, msgs.length(), "2 messages");
        eq("system", msgs.getJSONObject(0).getString("role"), "system role");
        eq(pAuto, msgs.getJSONObject(0).getString("content"), "system content exact");
        eq("user", msgs.getJSONObject(1).getString("role"), "user role");
        eq(weird, msgs.getJSONObject(1).getString("content"), "user content round trip");

        JSONObject jHelium = new JSONObject(
                TranslateClient.buildRequestBody(def, "gemini-helium-1", "hi", "en", "tr"));
        eq("minimal", jHelium.getString("reasoning_effort"), "helium minimal effort");

        JSONObject jOtherGem = new JSONObject(
                TranslateClient.buildRequestBody(def, "gemini-2.5-pro", "hi", "en", "tr"));
        eq("low", jOtherGem.getString("reasoning_effort"), "other gemini model low effort");

        JSONObject jOwn = new JSONObject(
                TranslateClient.buildRequestBody(own, "gemini-3.1-flash-lite", "hi", "en", "tr"));
        check(!jOwn.has("reasoning_effort"), "no reasoning_effort for own server");
    }

    private static void testReplyParsing() {
        // String content
        TranslateClient.Reply ok = TranslateClient.parseReply(
                200, "{\"choices\":[{\"finish_reason\":\"stop\",\"message\":{\"content\":\"Merhaba\"}}]}", null, 5);
        eq(TranslateClient.Status.OK, ok.status, "string reply ok");
        eq("Merhaba", ok.text, "string reply text");

        // Parts array content
        TranslateClient.Reply parts = TranslateClient.parseReply(
                200, "{\"choices\":[{\"message\":{\"content\":[{\"type\":\"text\",\"text\":\"Mer\"},{\"type\":\"text\",\"text\":\"haba\"}]}}]}", null, 5);
        eq(TranslateClient.Status.OK, parts.status, "parts reply ok");
        eq("Merhaba", parts.text, "parts joined");

        // JSON null content
        eq(TranslateClient.Status.FAILED, TranslateClient.parseReply(
                200, "{\"choices\":[{\"message\":{\"content\":null}}]}", null, 5).status, "json null content");

        // finish_reason length / content_filter
        eq(TranslateClient.Status.FAILED, TranslateClient.parseReply(
                200, "{\"choices\":[{\"finish_reason\":\"length\",\"message\":{\"content\":\"cut\"}}]}", null, 5).status, "length rejected");
        eq(TranslateClient.Status.FAILED, TranslateClient.parseReply(
                200, "{\"choices\":[{\"finish_reason\":\"content_filter\",\"message\":{\"content\":\"x\"}}]}", null, 5).status, "content_filter rejected");

        // Empty / HTML / too long
        eq(TranslateClient.Status.FAILED, TranslateClient.parseReply(
                200, "{\"choices\":[{\"message\":{\"content\":\"   \"}}]}", null, 5).status, "blank content");
        eq(TranslateClient.Status.FAILED, TranslateClient.parseReply(
                200, "<html><body>502 Bad Gateway</body></html>", null, 5).status, "HTML page");

        StringBuilder exactMax = new StringBuilder();
        for (int i = 0; i < 8 * 5 + 200; i++) exactMax.append('a');
        eq(TranslateClient.Status.OK, TranslateClient.parseReply(
                200, new JSONObject().put("choices", new JSONArray().put(
                        new JSONObject().put("message", new JSONObject().put("content", exactMax.toString())))).toString(),
                null, 5).status, "exact max length ok");
        exactMax.append('a');
        eq(TranslateClient.Status.FAILED, TranslateClient.parseReply(
                200, new JSONObject().put("choices", new JSONArray().put(
                        new JSONObject().put("message", new JSONObject().put("content", exactMax.toString())))).toString(),
                null, 5).status, "over max length rejected");

        // Auth / key errors including real Gemini 400 messages
        eq(TranslateClient.Status.BAD_KEY, TranslateClient.parseReply(401, "", null, 5).status, "401 bad key");
        eq(TranslateClient.Status.BAD_KEY, TranslateClient.parseReply(403, "", null, 5).status, "403 bad key");
        eq(TranslateClient.Status.BAD_KEY, TranslateClient.parseReply(
                400, "{\"error\":{\"status\":\"INVALID_ARGUMENT\",\"details\":[{\"reason\":\"API_KEY_INVALID\"}]}}", null, 5).status, "400 API_KEY_INVALID");
        eq(TranslateClient.Status.BAD_KEY, TranslateClient.parseReply(
                400, "{\"error\":{\"message\":\"Please pass a valid API key\"}}", null, 5).status, "400 Please pass a valid API key");
        eq(TranslateClient.Status.BAD_KEY, TranslateClient.parseReply(
                400, "{\"error\":{\"message\":\"Missing or invalid Authorization header.\"}}", null, 5).status, "400 Authorization header");
        eq(TranslateClient.Status.BAD_KEY, TranslateClient.parseReply(
                400, "[{\"error\":{\"code\":400,\"message\":\"User location is not supported\",\"status\":\"FAILED_PRECONDITION\"}}]",
                null, 5).status, "400 free plan not offered here");
        eq(TranslateClient.Status.FAILED, TranslateClient.parseReply(
                400, "{\"error\":{\"message\":\"bad request payload\"}}", null, 5).status, "other 400 failed");
        eq(TranslateClient.Status.NO_MODEL, TranslateClient.parseReply(404, "", null, 5).status, "404 no model");
        eq(TranslateClient.Status.FAILED, TranslateClient.parseReply(503, "high demand", null, 5).status, "503 failed");

        // 429 limit waitMs including "retry in 36.090557252s."
        TranslateClient.Reply perDay = TranslateClient.parseReply(429, "Quota exceeded: GenerateRequestsPerDay", null, 5);
        eq(TranslateClient.Status.LIMIT, perDay.status, "429 perDay status");
        eq(30 * 60 * 1000L, perDay.waitMs, "429 PerDay 30m");

        TranslateClient.Reply perDay2 = TranslateClient.parseReply(429, "Limit per day exceeded", "10", 5);
        eq(30 * 60 * 1000L, perDay2.waitMs, "429 per day 30m takes precedence");
        eq(30 * 60 * 1000L, TranslateClient.parseReply(429, "{\"error\":{\"code\":\"quota_exceeded\"}}", null, 5).waitMs,
                "429 daily quota by its code name");
        eq(30 * 60 * 1000L, TranslateClient.parseReply(429, "{\"error\":{\"code\":\"insufficient_quota\"}}", null, 5).waitMs,
                "429 used up credit of another service");
        eq(60_000L, TranslateClient.parseReply(429, "You exceeded your current quota", null, 5).waitMs,
                "429 with the general quota sentence stays a short pause");

        TranslateClient.Reply retryDelay = TranslateClient.parseReply(
                429, "{\"details\":[{\"retryDelay\": \"37s\"}]}", null, 5);
        eq(37_000L, retryDelay.waitMs, "429 retryDelay 37s");

        TranslateClient.Reply retryIn = TranslateClient.parseReply(
                429, "Quota exceeded, limit: 15 requests per minute. Please retry in 36.090557252s.", "90", 5);
        eq(TranslateClient.Status.LIMIT, retryIn.status, "429 retry in status");
        eq(36_091L, retryIn.waitMs, "429 retry in parsed before Retry-After");

        TranslateClient.Reply retryInLow = TranslateClient.parseReply(
                429, "Please retry in 1.2s.", null, 5);
        eq(5_000L, retryInLow.waitMs, "429 retry in clamped min 5s");

        TranslateClient.Reply retryDelayHigh = TranslateClient.parseReply(
                429, "{\"retryDelay\":\"900s\"}", null, 5);
        eq(600_000L, retryDelayHigh.waitMs, "429 retryDelay clamped max 10m");

        TranslateClient.Reply retryHeader = TranslateClient.parseReply(429, "{}", "45", 5);
        eq(45_000L, retryHeader.waitMs, "429 Retry-After header");

        TranslateClient.Reply retryDefault = TranslateClient.parseReply(429, "{}", null, 5);
        eq(60_000L, retryDefault.waitMs, "429 default 60s");
    }

    private static void testClean() {
        eq("hello", TranslateClient.clean("merhaba", "  ```\nhello\n```  "), "fence removed");
        eq("hello", TranslateClient.clean("merhaba", "```text\r\nhello\r\n```"), "lang fence + CRLF");
        eq("hello", TranslateClient.clean("merhaba", "\"hello\""), "straight double quotes");
        eq("hello", TranslateClient.clean("merhaba", "\u201Chello\u201D"), "curly double quotes");
        eq("hello", TranslateClient.clean("merhaba", "\u00ABhello\u00BB"), "guillemets");
        eq("hello", TranslateClient.clean("merhaba", "\u201Ehello\u201C"), "German quotes");
        eq("hello", TranslateClient.clean("merhaba", "'hello'"), "single quotes");
        eq("\"hello\"", TranslateClient.clean("merhaba", "\"\"hello\"\""), "only one quote pair removed");
        eq("\"hello\"", TranslateClient.clean("\"merhaba\"", "\"hello\""), "source with quote keeps quotes");
        eq("\u201Chello\u201D", TranslateClient.clean("\u201Cmerhaba\u201D", "\u201Chello\u201D"), "source with curly quote keeps quotes");
        eq("one two three", TranslateClient.clean("bir iki uc", "one\ntwo\n\nthree"), "single-line source joins breaks");
        eq("one\ntwo", TranslateClient.clean("bir\niki", "one\r\ntwo"), "multiline source keeps breaks");
    }

    private static void testLocalHttp() throws Exception {
        AtomicReference<String> seenPath = new AtomicReference<>();
        AtomicReference<String> seenAuth = new AtomicReference<>();
        AtomicReference<String> seenUa = new AtomicReference<>();
        AtomicReference<String> seenBody = new AtomicReference<>();
        List<Integer> clientPorts = Collections.synchronizedList(new ArrayList<>());
        AtomicInteger reuseStep = new AtomicInteger();
        AtomicBoolean redirectTargetHit = new AtomicBoolean();
        CountDownLatch slowStarted = new CountDownLatch(1);
        CountDownLatch slowRelease = new CountDownLatch(1);

        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        ExecutorService serverPool = Executors.newCachedThreadPool(r -> {
            Thread t = new Thread(r, "test-http");
            t.setDaemon(true);
            return t;
        });
        int port = server.getAddress().getPort();
        try {
            server.createContext("/ok/chat/completions", ex -> {
                seenPath.set(ex.getRequestURI().getPath());
                Headers h = ex.getRequestHeaders();
                seenAuth.set(h.getFirst("Authorization"));
                seenUa.set(h.getFirst("User-Agent"));
                seenBody.set(readAll(ex.getRequestBody()));
                byte[] resp = "{\"choices\":[{\"finish_reason\":\"stop\",\"message\":{\"content\":\"Selam\"}}]}"
                        .getBytes(StandardCharsets.UTF_8);
                ex.getResponseHeaders().add("Content-Type", "application/json");
                ex.sendResponseHeaders(200, resp.length);
                try (OutputStream os = ex.getResponseBody()) {
                    os.write(resp);
                }
            });
            server.createContext("/reuse/chat/completions", ex -> {
                readAll(ex.getRequestBody());
                clientPorts.add(ex.getRemoteAddress().getPort());
                int step = reuseStep.getAndIncrement();
                if (step == 1) {
                    byte[] err = "{\"error\":{\"message\":\"high demand\"}}".getBytes(StandardCharsets.UTF_8);
                    ex.getResponseHeaders().add("Content-Type", "application/json");
                    ex.sendResponseHeaders(503, err.length);
                    try (OutputStream os = ex.getResponseBody()) {
                        os.write(err);
                    }
                } else {
                    byte[] resp = "{\"choices\":[{\"finish_reason\":\"stop\",\"message\":{\"content\":\"Tamam\"}}]}"
                            .getBytes(StandardCharsets.UTF_8);
                    ex.getResponseHeaders().add("Content-Type", "application/json");
                    ex.sendResponseHeaders(200, resp.length);
                    try (OutputStream os = ex.getResponseBody()) {
                        os.write(resp);
                    }
                }
            });
            server.createContext("/redir/chat/completions", ex -> {
                readAll(ex.getRequestBody());
                ex.getResponseHeaders().add("Location", "http://127.0.0.1:" + port + "/target");
                ex.sendResponseHeaders(302, -1);
                ex.close();
            });
            server.createContext("/target", ex -> {
                redirectTargetHit.set(true);
                ex.sendResponseHeaders(200, -1);
                ex.close();
            });
            server.createContext("/slow/chat/completions", ex -> {
                readAll(ex.getRequestBody());
                slowStarted.countDown();
                try {
                    slowRelease.await(5, TimeUnit.SECONDS);
                } catch (InterruptedException ignored) { }
                try {
                    byte[] resp = "{\"choices\":[{\"message\":{\"content\":\"late\"}}]}".getBytes(StandardCharsets.UTF_8);
                    ex.sendResponseHeaders(200, resp.length);
                    try (OutputStream os = ex.getResponseBody()) {
                        os.write(resp);
                    }
                } catch (Throwable ignored) { }
            });
            server.setExecutor(serverPool);
            server.start();

            // 1. Happy path with key
            TranslateClient.Config okCfg = new TranslateClient.Config(
                    "test-key-99", "http://127.0.0.1:" + port + "/ok", Collections.singletonList("m1"));
            TranslateClient.Reply r = TranslateClient.ask(okCfg, "m1", "hi", "en", "tr", new TranslateClient.Call());
            eq(TranslateClient.Status.OK, r.status, "local http ok");
            eq("Selam", r.text, "local http answer");
            eq("/ok/chat/completions", seenPath.get(), "local http path");
            eq("Bearer test-key-99", seenAuth.get(), "local http auth header");
            eq("XGboard", seenUa.get(), "local http user-agent");
            JSONObject bodyJson = new JSONObject(seenBody.get());
            eq("m1", bodyJson.getString("model"), "local http body model");
            eq("hi", bodyJson.getJSONArray("messages").getJSONObject(1).getString("content"), "local http body user text");

            // 2. Empty key omits Authorization header
            seenAuth.set("sentinel");
            TranslateClient.Config noKeyCfg = new TranslateClient.Config(
                    "", "http://127.0.0.1:" + port + "/ok", Collections.singletonList("m1"));
            TranslateClient.Reply r2 = TranslateClient.ask(noKeyCfg, "m1", "hi", "en", "tr", new TranslateClient.Call());
            eq(TranslateClient.Status.OK, r2.status, "no-key ok");
            eq(null, seenAuth.get(), "no auth header when key empty");

            // 3. Connection reuse after good answer AND after error answer (same client port)
            TranslateClient.Config reuseCfg = new TranslateClient.Config(
                    "k", "http://127.0.0.1:" + port + "/reuse", Collections.singletonList("m1"));
            eq(TranslateClient.Status.OK,
                    TranslateClient.ask(reuseCfg, "m1", "one", "en", "tr", new TranslateClient.Call()).status,
                    "reuse req 1 ok");
            eq(TranslateClient.Status.FAILED,
                    TranslateClient.ask(reuseCfg, "m1", "two", "en", "tr", new TranslateClient.Call()).status,
                    "reuse req 2 error 503");
            eq(TranslateClient.Status.OK,
                    TranslateClient.ask(reuseCfg, "m1", "three", "en", "tr", new TranslateClient.Call()).status,
                    "reuse req 3 ok");
            eq(3, clientPorts.size(), "3 requests recorded for reuse check");
            eq(clientPorts.get(0), clientPorts.get(1), "connection reused after 200 OK");
            eq(clientPorts.get(1), clientPorts.get(2), "connection reused after 503 error");

            // 4. Redirect is never followed
            TranslateClient.Config redirCfg = new TranslateClient.Config(
                    "secret-key", "http://127.0.0.1:" + port + "/redir", Collections.singletonList("m1"));
            TranslateClient.Reply rr = TranslateClient.ask(redirCfg, "m1", "hi", "en", "tr", new TranslateClient.Call());
            eq(TranslateClient.Status.FAILED, rr.status, "redirect fails");
            check(!redirectTargetHit.get(), "redirect target not hit");

            // 5. Cancel during slow response returns quickly
            TranslateClient.Config slowCfg = new TranslateClient.Config(
                    "k", "http://127.0.0.1:" + port + "/slow", Collections.singletonList("m1"));
            TranslateClient.Call slowCall = new TranslateClient.Call();
            AtomicReference<TranslateClient.Reply> cancelReply = new AtomicReference<>();
            CountDownLatch done = new CountDownLatch(1);
            Thread reqThread = new Thread(() -> {
                cancelReply.set(TranslateClient.ask(slowCfg, "m1", "hi", "en", "tr", slowCall));
                done.countDown();
            });
            reqThread.start();
            check(slowStarted.await(2, TimeUnit.SECONDS), "slow server received request");
            long t0 = System.nanoTime();
            slowCall.cancel();
            boolean finishedQuickly = done.await(1, TimeUnit.SECONDS);
            long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - t0);
            slowRelease.countDown();
            check(finishedQuickly && elapsedMs < 1000, "cancel returned quickly (" + elapsedMs + "ms)");
            eq(TranslateClient.Status.CANCELLED, cancelReply.get().status, "cancelled status");
        } finally {
            server.stop(0);
            serverPool.shutdownNow();
        }
    }

    private static void testFlowBasics() {
        FakeHost host = new FakeHost();
        TranslateFlow flow = new TranslateFlow(host);

        // OFF states
        host.cfg = null;
        eq(TranslateFlow.State.OFF, flow.begin("hello", "en", "tr", s -> { }).state, "config null -> OFF");
        host.cfg = TranslateClient.Config.of(true, "k1", "", "m1");
        eq(TranslateFlow.State.OFF, flow.begin("12345 !!!", "en", "tr", s -> { }).state, "no letters -> OFF");
        eq(TranslateFlow.State.OFF, flow.begin("hello", "en", "en", s -> { }).state, "same lang -> OFF");
        StringBuilder huge = new StringBuilder();
        for (int i = 0; i < 8193; i++) huge.append('a');
        eq(TranslateFlow.State.OFF, flow.begin(huge.toString(), "en", "tr", s -> { }).state, ">8192 -> OFF");
        host.advance(2000);
        eq(0, host.asks.size(), "no asks for OFF jobs");

        // Debounce: typing cancels previous timer, only one request after 800ms
        List<String> shown = new ArrayList<>();
        flow.begin("h", "en", "tr", shown::add);
        host.advance(300);
        flow.begin("he", "en", "tr", shown::add);
        host.advance(300);
        TranslateFlow.Job j3 = flow.begin("hello", "en", "tr", shown::add);
        host.advance(799);
        eq(0, host.asks.size(), "not sent before 800ms");
        host.advance(1);
        eq(1, host.asks.size(), "one request at 800ms");
        eq("hello", host.asks.get(0).text, "latest text sent");

        // Google first, then ours
        eq(null, flow.onStock(j3), "stock before ours returns null");
        host.finishNextAsk(TranslateClient.Reply.ok("Merhaba"));
        host.flushNow();
        eq(Collections.singletonList("Merhaba"), shown, "ours shown after Google");
        eq(TranslateFlow.State.DONE, j3.state, "job DONE");

        // Cache hit without a request
        List<String> cachedShown = new ArrayList<>();
        TranslateFlow.Job jCache = flow.begin("hello", "en", "tr", cachedShown::add);
        eq(TranslateFlow.State.DONE, jCache.state, "cache hit DONE immediately");
        eq(Collections.singletonList("Merhaba"), cachedShown, "cache hit calls sink synchronously");
        eq(1, host.asks.size(), "cache hit sends no request");

        // Ours first, then Google -> Google's text swapped
        List<String> shown2 = new ArrayList<>();
        TranslateFlow.Job jOurs = flow.begin("world", "en", "tr", shown2::add);
        host.advance(800);
        host.finishNextAsk(TranslateClient.Reply.ok("Dünya"));
        host.flushNow();
        eq(Collections.singletonList("Dünya"), shown2, "ours shown first");
        eq("Dünya", flow.onStock(jOurs), "late Google swapped with ours");

        // Same text/source/target/config while RUNNING keeps request and shows through new sink only
        List<String> sinkOld = new ArrayList<>();
        List<String> sinkNew = new ArrayList<>();
        TranslateFlow.Job jKeep1 = flow.begin("keep me", "en", "tr", sinkOld::add);
        host.advance(800);
        FakeAsk keepAsk = host.pendingAsks.get(0);
        int asksBefore = host.asks.size();
        TranslateFlow.Job jKeep2 = flow.begin("keep me", "en", "tr", sinkNew::add);
        check(jKeep1 == jKeep2, "same RUNNING job returned");
        check(!keepAsk.call.isCancelled(), "running call not cancelled on same text");
        eq(asksBefore, host.asks.size(), "no duplicate request sent on same text");
        host.finishNextAsk(TranslateClient.Reply.ok("beni tut"));
        host.flushNow();
        eq(0, sinkOld.size(), "old sink not called");
        eq(Collections.singletonList("beni tut"), sinkNew, "new sink receives answer");

        // Same text while WAITING still restarts debounce pause
        TranslateFlow.Job jWait1 = flow.begin("wait same", "en", "tr", s -> { });
        host.advance(400);
        TranslateFlow.Job jWait2 = flow.begin("wait same", "en", "tr", s -> { });
        check(jWait1 != jWait2, "WAITING restarts as new job");
        host.advance(300);
        eq(asksBefore, host.asks.size(), "WAITING debounce restarted");
        host.advance(500);
        eq(asksBefore + 1, host.asks.size(), "fires 800ms after second begin");
        host.finishNextAsk(TranslateClient.Reply.ok("bekle"));
        host.flushNow();

        // Older running job cancelled + late OK answer cached but not shown
        List<String> oldShown = new ArrayList<>();
        List<String> newShown = new ArrayList<>();
        flow.begin("old text", "en", "tr", oldShown::add);
        host.advance(800);
        FakeAsk oldAsk = host.pendingAsks.get(0);
        TranslateFlow.Job newJob = flow.begin("new text", "en", "tr", newShown::add);
        check(oldAsk.call.isCancelled(), "older job call cancelled in background");
        check(host.bgCancelCount.get() > 0, "cancel executed on background thread");
        host.pendingAsks.remove(oldAsk);
        oldAsk.complete(TranslateClient.Reply.ok("eski metin"));
        host.flushNow();
        eq(0, oldShown.size(), "late answer of older job not shown");
        host.advance(800);
        host.finishNextAsk(TranslateClient.Reply.ok("yeni metin"));
        host.flushNow();
        eq(Collections.singletonList("yeni metin"), newShown, "newer job shown");
        eq(TranslateFlow.State.DONE, newJob.state, "newer job done");
        List<String> reShown = new ArrayList<>();
        TranslateFlow.Job jOldCached = flow.begin("old text", "en", "tr", reShown::add);
        eq(TranslateFlow.State.DONE, jOldCached.state, "late answer was cached");
        eq(Collections.singletonList("eski metin"), reShown, "cached late answer shown");

        // Failure leaves Google's text
        List<String> failShown = new ArrayList<>();
        TranslateFlow.Job jFail = flow.begin("broken", "en", "tr", failShown::add);
        host.advance(800);
        host.finishNextAsk(TranslateClient.Reply.failed());
        host.flushNow();
        eq(TranslateFlow.State.FAILED, jFail.state, "failed state");
        eq(0, failShown.size(), "failure does not call sink");
        eq(null, flow.onStock(jFail), "failure leaves stock unchanged");
    }

    private static void testFlowHedgeAndFallback() {
        // 1. Hedge starts at 1500ms; second attempt wins -> first cancelled, late OK of first ignored
        FakeHost host = new FakeHost();
        host.cfg = TranslateClient.Config.of(true, "k", "", ""); // 3.1 then 3.5
        TranslateFlow flow = new TranslateFlow(host);

        List<String> shown1 = new ArrayList<>();
        flow.begin("hedge two wins", "en", "tr", shown1::add);
        host.advance(800);
        eq(1, host.pendingAsks.size(), "1st attempt started");
        eq("gemini-3.1-flash-lite", host.pendingAsks.get(0).model, "3.1 tried first");
        host.advance(1499);
        eq(1, host.pendingAsks.size(), "no hedge before 1500ms");
        host.advance(1);
        eq(2, host.pendingAsks.size(), "2nd attempt started in parallel at 1500ms");
        eq("gemini-3.5-flash-lite", host.pendingAsks.get(1).model, "3.5 tried as hedge");
        FakeAsk firstAsk = host.pendingAsks.get(0);
        FakeAsk secondAsk = host.pendingAsks.get(1);
        host.pendingAsks.remove(secondAsk);
        secondAsk.complete(TranslateClient.Reply.ok("ikinci kazandı"));
        host.flushNow();
        eq(Collections.singletonList("ikinci kazandı"), shown1, "second attempt shown");
        check(firstAsk.call.isCancelled(), "loser first attempt cancelled");
        // Late OK from first attempt is ignored
        host.pendingAsks.remove(firstAsk);
        firstAsk.complete(TranslateClient.Reply.ok("birinci geç"));
        host.flushNow();
        eq(Collections.singletonList("ikinci kazandı"), shown1, "late OK of loser ignored");

        // 2. Hedge starts at 1500ms; first attempt wins -> second cancelled, late OK of second ignored
        List<String> shown2 = new ArrayList<>();
        flow.begin("hedge one wins", "en", "tr", shown2::add);
        host.advance(800 + 1500);
        eq(2, host.pendingAsks.size(), "both attempts running");
        FakeAsk a1 = host.pendingAsks.get(0);
        FakeAsk a2 = host.pendingAsks.get(1);
        host.pendingAsks.remove(a1);
        a1.complete(TranslateClient.Reply.ok("birinci kazandı"));
        host.flushNow();
        eq(Collections.singletonList("birinci kazandı"), shown2, "first attempt shown");
        check(a2.call.isCancelled(), "loser second attempt cancelled");
        host.pendingAsks.remove(a2);
        a2.complete(TranslateClient.Reply.ok("ikinci geç"));
        host.flushNow();
        eq(Collections.singletonList("birinci kazandı"), shown2, "late OK of second ignored");

        // 3. No second attempt when only one model is usable
        FakeHost hostSingle = new FakeHost();
        hostSingle.cfg = TranslateClient.Config.of(true, "k", "", "only-one");
        TranslateFlow flowSingle = new TranslateFlow(hostSingle);
        flowSingle.begin("solo", "en", "tr", s -> { });
        hostSingle.advance(800 + 3000);
        eq(1, hostSingle.pendingAsks.size(), "no hedge with single usable model");
        hostSingle.finishNextAsk(TranslateClient.Reply.ok("tek"));
        hostSingle.flushNow();

        // 4. FAILED on first attempt immediately tries the other model, without pausing first model
        List<String> shownFail = new ArrayList<>();
        flow.begin("failover", "en", "tr", shownFail::add);
        host.advance(800);
        eq("gemini-3.1-flash-lite", host.pendingAsks.get(0).model, "failover tries 3.1 first");
        host.finishNextAsk(TranslateClient.Reply.failed());
        host.flushNow();
        eq(1, host.pendingAsks.size(), "immediately tries second model after FAILED");
        eq("gemini-3.5-flash-lite", host.pendingAsks.get(0).model, "second model 3.5 tried");
        host.finishNextAsk(TranslateClient.Reply.ok("yedek"));
        host.flushNow();
        eq(Collections.singletonList("yedek"), shownFail, "fallback succeeded");

        // Next job still tries 3.1 first (FAILED did not pause 3.1)
        flow.begin("after failover", "en", "tr", s -> { });
        host.advance(800);
        eq("gemini-3.1-flash-lite", host.pendingAsks.get(0).model, "3.1 not paused by FAILED");
        host.finishNextAsk(TranslateClient.Reply.ok("tamam"));
        host.flushNow();

        // 5. LIMIT on one hedged call while the other still runs -> waits for the other
        List<String> shownLim = new ArrayList<>();
        flow.begin("limit while hedged", "en", "tr", shownLim::add);
        host.advance(800 + 1500);
        eq(2, host.pendingAsks.size(), "hedged running");
        FakeAsk limAsk1 = host.pendingAsks.get(0);
        FakeAsk limAsk2 = host.pendingAsks.get(1);
        host.pendingAsks.remove(limAsk1);
        limAsk1.complete(TranslateClient.Reply.limit(10 * 60 * 1000L));
        host.flushNow();
        eq(0, host.notices.size(), "no limit notice while other attempt runs");
        eq(1, host.pendingAsks.size(), "still waiting on second attempt");
        host.pendingAsks.remove(limAsk2);
        limAsk2.complete(TranslateClient.Reply.ok("ikinci kurtardı"));
        host.flushNow();
        eq(Collections.singletonList("ikinci kurtardı"), shownLim, "second attempt finished cleanly");
        eq(0, host.notices.size(), "no notice when second succeeded");

        // 6. BAD_KEY cancels the other parallel call at once and ends job
        FakeHost hostBad = new FakeHost();
        hostBad.cfg = TranslateClient.Config.of(true, "bad", "", "m1, m2");
        TranslateFlow flowBad = new TranslateFlow(hostBad);
        TranslateFlow.Job jBad = flowBad.begin("auth test", "en", "tr", s -> { });
        hostBad.advance(800 + 1500);
        eq(2, hostBad.pendingAsks.size(), "two parallel calls before BAD_KEY");
        FakeAsk b1 = hostBad.pendingAsks.get(0);
        FakeAsk b2 = hostBad.pendingAsks.get(1);
        hostBad.pendingAsks.remove(b1);
        b1.complete(TranslateClient.Reply.badKey());
        hostBad.flushNow();
        eq(TranslateFlow.State.FAILED, jBad.state, "BAD_KEY ends job at once");
        check(b2.call.isCancelled(), "BAD_KEY cancels sibling call");
        eq(Collections.singletonList(Boolean.FALSE), hostBad.notices, "BAD_KEY notice fired");
    }

    private static void testFlowLimitsAndErrors() {
        // 1. LIMIT -> next model -> all paused -> notice(true) once (>=5m) -> resumes after pause
        // Also verifies LIMIT-only job failures do NOT trigger the 3-failure 30s pause
        FakeHost host = new FakeHost();
        host.cfg = TranslateClient.Config.of(true, "k1", "", "m1, m2");
        TranslateFlow flow = new TranslateFlow(host);

        List<String> shown = new ArrayList<>();
        flow.begin("alpha", "en", "tr", shown::add);
        host.advance(800);
        eq("m1", host.pendingAsks.get(0).model, "tries first model");
        host.finishNextAsk(TranslateClient.Reply.limit(10 * 60 * 1000L));
        host.flushNow();
        eq(1, host.pendingAsks.size(), "immediately tries second model");
        eq("m2", host.pendingAsks.get(0).model, "second model tried");
        eq(0, host.notices.size(), "no notice while m2 still running");
        host.finishNextAsk(TranslateClient.Reply.limit(6 * 60 * 1000L));
        host.flushNow();
        eq(Collections.singletonList(Boolean.TRUE), host.notices, "limit notice fired once");
        eq(TranslateFlow.Problem.LIMIT, flow.problem(), "problem is the limit");

        TranslateFlow.Job pausedJob = flow.begin("beta", "en", "tr", shown::add);
        host.advance(800);
        eq(TranslateFlow.State.FAILED, pausedJob.state, "paused fails without ask");
        eq(0, host.pendingAsks.size(), "no ask while all paused");
        eq(1, host.notices.size(), "no duplicate notice during same pause");

        host.advance(6 * 60 * 1000L);
        flow.begin("gamma", "en", "tr", shown::add);
        host.advance(800);
        eq(1, host.pendingAsks.size(), "ask sent after shortest pause ends");
        eq("m2", host.pendingAsks.get(0).model, "unpaused model m2 selected");
        eq(TranslateFlow.Problem.NONE, flow.problem(), "no problem once a model is free again");
        host.finishNextAsk(TranslateClient.Reply.ok("gama"));
        host.flushNow();
        eq(Collections.singletonList("gama"), shown, "works again after pause");

        // Short limit (< 5 min) must NOT fire limit notice and 3 LIMIT jobs must NOT trigger 30s failure pause
        FakeHost hostShort = new FakeHost();
        hostShort.cfg = TranslateClient.Config.of(true, "k1", "", "m1");
        TranslateFlow flowShort = new TranslateFlow(hostShort);
        for (int i = 0; i < 3; i++) {
            flowShort.begin("short" + i, "en", "tr", s -> { });
            hostShort.advance(800);
            hostShort.finishNextAsk(TranslateClient.Reply.limit(5_000L));
            hostShort.flushNow();
            hostShort.advance(5_000L);
        }
        eq(0, hostShort.notices.size(), "short <5m pause gives no limit notice");
        eq(TranslateFlow.Problem.NONE, flowShort.problem(), "short pause is no problem to show");
        flowShort.begin("after3limits", "en", "tr", s -> { });
        hostShort.advance(800);
        eq(4, hostShort.asks.size(), "LIMIT jobs did not trigger 30s failure pause");
        hostShort.finishNextAsk(TranslateClient.Reply.ok("ok"));
        hostShort.flushNow();

        // 2. NO_MODEL -> tries next model, permanently skips missing model, notice(false) if all missing
        FakeHost hostNoModel = new FakeHost();
        hostNoModel.cfg = TranslateClient.Config.of(true, "k1", "", "bad1, bad2");
        TranslateFlow flowNoModel = new TranslateFlow(hostNoModel);
        flowNoModel.begin("one", "en", "tr", s -> { });
        hostNoModel.advance(800);
        eq("bad1", hostNoModel.pendingAsks.get(0).model, "noModel first");
        hostNoModel.finishNextAsk(TranslateClient.Reply.noModel());
        hostNoModel.flushNow();
        eq("bad2", hostNoModel.pendingAsks.get(0).model, "noModel fallback");
        hostNoModel.finishNextAsk(TranslateClient.Reply.noModel());
        hostNoModel.flushNow();
        eq(Collections.singletonList(Boolean.FALSE), hostNoModel.notices, "all models missing -> notice(false)");
        eq(TranslateFlow.Problem.KEY, flowNoModel.problem(), "missing models count as a settings problem");
        flowNoModel.begin("two", "en", "tr", s -> { });
        hostNoModel.advance(800);
        eq(0, hostNoModel.pendingAsks.size(), "missing models stay skipped");
        eq(1, hostNoModel.notices.size(), "notice(false) only once per config");

        // 3. BAD_KEY -> stops until config changes, one notice(false)
        FakeHost hostBadKey = new FakeHost();
        hostBadKey.cfg = TranslateClient.Config.of(true, "wrong", "", "");
        TranslateFlow flowBadKey = new TranslateFlow(hostBadKey);
        flowBadKey.begin("hello", "en", "tr", s -> { });
        hostBadKey.advance(800);
        hostBadKey.finishNextAsk(TranslateClient.Reply.badKey());
        hostBadKey.flushNow();
        eq(Collections.singletonList(Boolean.FALSE), hostBadKey.notices, "bad key notice once");

        TranslateFlow.Job blocked = flowBadKey.begin("world", "en", "tr", s -> { });
        eq(TranslateFlow.State.OFF, blocked.state, "subsequent job OFF while bad key unchanged");
        hostBadKey.advance(2000);
        eq(1, hostBadKey.asks.size(), "no request sent with refused key");
        eq(1, hostBadKey.notices.size(), "still only one notice");
        eq(TranslateFlow.Problem.KEY, flowBadKey.problem(), "problem is the key");
        hostBadKey.cfg = null;
        eq(TranslateFlow.Problem.NONE, flowBadKey.problem(), "switched off shows no problem");

        hostBadKey.cfg = TranslateClient.Config.of(true, "fixed", "", "");
        eq(TranslateFlow.Problem.NONE, flowBadKey.problem(), "new key shows no problem");
        List<String> fixedShown = new ArrayList<>();
        flowBadKey.begin("world", "en", "tr", fixedShown::add);
        hostBadKey.advance(800);
        eq(2, hostBadKey.asks.size(), "request resumes after config change");
        hostBadKey.finishNextAsk(TranslateClient.Reply.ok("dünya"));
        hostBadKey.flushNow();
        eq(Collections.singletonList("dünya"), fixedShown, "fixed key translates");

        // 4. 3 failed JOBS in a row (with 2 models = 6 attempts total) -> 30s pause, 1 OK resets counter
        FakeHost hostFail = new FakeHost();
        hostFail.cfg = TranslateClient.Config.of(true, "k", "", "m1, m2");
        TranslateFlow flowFail = new TranslateFlow(hostFail);
        for (int i = 0; i < 2; i++) {
            TranslateFlow.Job jf = flowFail.begin("f" + i, "en", "tr", s -> { });
            hostFail.advance(800);
            hostFail.finishNextAsk(TranslateClient.Reply.failed());
            hostFail.flushNow();
            hostFail.finishNextAsk(TranslateClient.Reply.failed());
            hostFail.flushNow();
            eq(TranslateFlow.State.FAILED, jf.state, "both models failed -> job FAILED");
        }
        // 4 failed attempts across 2 jobs must NOT pause yet!
        TranslateFlow.Job j3 = flowFail.begin("f2", "en", "tr", s -> { });
        hostFail.advance(800);
        eq(5, hostFail.asks.size(), "2 failed jobs (4 attempts) do not pause yet");
        hostFail.finishNextAsk(TranslateClient.Reply.failed());
        hostFail.flushNow();
        hostFail.finishNextAsk(TranslateClient.Reply.failed());
        hostFail.flushNow();
        eq(TranslateFlow.State.FAILED, j3.state, "3rd failed job");
        eq(6, hostFail.asks.size(), "6 attempts across 3 failed jobs");

        // 4th job during 30s pause -> fails immediately without ask
        TranslateFlow.Job duringPause = flowFail.begin("f3", "en", "tr", s -> { });
        hostFail.advance(800);
        eq(TranslateFlow.State.FAILED, duringPause.state, "4th fails immediately during 30s pause");
        eq(6, hostFail.asks.size(), "no ask during 30s failure pause");
        hostFail.advance(29_200);
        flowFail.begin("f4", "en", "tr", s -> { });
        hostFail.advance(800);
        eq(7, hostFail.asks.size(), "ask resumes after 30s");
        hostFail.finishNextAsk(TranslateClient.Reply.ok("ok"));
        hostFail.flushNow();
        // Counter reset: 2 failed jobs should NOT pause
        for (int i = 0; i < 2; i++) {
            flowFail.begin("g" + i, "en", "tr", s -> { });
            hostFail.advance(800);
            hostFail.finishNextAsk(TranslateClient.Reply.failed());
            hostFail.flushNow();
            hostFail.finishNextAsk(TranslateClient.Reply.failed());
            hostFail.flushNow();
        }
        flowFail.begin("g2", "en", "tr", s -> { });
        hostFail.advance(800);
        eq(12, hostFail.asks.size(), "OK reset consecutive failed-job counter");
        hostFail.finishNextAsk(TranslateClient.Reply.ok("ok2"));
        hostFail.flushNow();

        // 5. 1500ms debounce after 8 JOBS (not attempts!) in last 60s
        FakeHost hostRate = new FakeHost();
        hostRate.cfg = TranslateClient.Config.of(true, "k", "", "m1, m2");
        TranslateFlow flowRate = new TranslateFlow(hostRate);
        // Send 7 jobs where every job uses 2 attempts (14 asks total, but only 7 jobs)
        for (int i = 0; i < 7; i++) {
            flowRate.begin("word" + i, "en", "tr", s -> { });
            hostRate.advance(800);
            hostRate.finishNextAsk(TranslateClient.Reply.failed());
            hostRate.flushNow();
            hostRate.finishNextAsk(TranslateClient.Reply.ok("cevap" + i));
            hostRate.flushNow();
        }
        eq(14, hostRate.asks.size(), "14 attempts across 7 jobs");
        // 8th job still uses 800ms because only 7 jobs were sent!
        flowRate.begin("word11", "en", "tr", s -> { });
        hostRate.advance(800);
        eq(15, hostRate.asks.size(), "8th job fires at 800ms (7 jobs < 8 threshold)");
        hostRate.finishNextAsk(TranslateClient.Reply.ok("cevap11"));
        hostRate.flushNow();
        // 9th job waits 1500ms (8 jobs in last 60s)
        flowRate.begin("word12", "en", "tr", s -> { });
        hostRate.advance(1499);
        eq(15, hostRate.asks.size(), "9th job waits 1500ms after 8 jobs in 60s");
        hostRate.advance(1);
        eq(16, hostRate.asks.size(), "9th job sent at 1500ms");
        hostRate.finishNextAsk(TranslateClient.Reply.ok("cevap12"));
        hostRate.flushNow();

        hostRate.advance(60_001);
        flowRate.begin("word13", "en", "tr", s -> { });
        hostRate.advance(800);
        eq(17, hostRate.asks.size(), "back to 800ms after 60s window expires");
    }

    private static void testFlowEnterHold() {
        FakeHost host = new FakeHost();
        host.cfg = TranslateClient.Config.of(true, "k", "", "m1, m2");
        TranslateFlow flow = new TranslateFlow(host);

        // 1. WAITING job: Enter starts request at once and runs action once right after sink.show
        List<String> events = new ArrayList<>();
        flow.begin("hello", "en", "tr", t -> events.add("show:" + t));
        check(flow.isPending("  hello  "), "isPending trims boxText");
        check(!flow.isPending("other"), "isPending rejects other text");
        check(flow.hold(() -> events.add("enter")), "hold keeps action for WAITING job");
        eq(1, host.asks.size(), "hold started WAITING request immediately");
        eq(0, events.size(), "action not run before answer");
        host.finishNextAsk(TranslateClient.Reply.ok("Merhaba"));
        host.flushNow();
        eq(Arrays.asList("show:Merhaba", "enter"), events, "action runs right after sink.show");
        host.advance(5000);
        eq(2, events.size(), "timeout does not run action a second time");

        check(!flow.isPending("hello"), "DONE is not pending");
        check(!flow.hold(() -> events.add("bad")), "hold returns false when DONE");

        // 2. Enter held across a change of attempt (attempt 1 fails -> attempt 2 succeeds)
        List<String> retryEvents = new ArrayList<>();
        flow.begin("retry enter", "en", "tr", t -> retryEvents.add("show:" + t));
        check(flow.hold(() -> retryEvents.add("enter")), "hold on retry enter");
        host.finishNextAsk(TranslateClient.Reply.failed());
        host.flushNow();
        eq(0, retryEvents.size(), "still held while fallback attempt runs");
        eq(1, host.pendingAsks.size(), "fallback attempt running");
        host.finishNextAsk(TranslateClient.Reply.ok("ikinci deneme"));
        host.flushNow();
        eq(Arrays.asList("show:ikinci deneme", "enter"), retryEvents, "Enter runs after fallback wins");

        // 3. Enter held across hedge attempt (attempt 2 wins at 2000ms before 3000ms timeout)
        List<String> hedgeEvents = new ArrayList<>();
        flow.begin("hedge enter", "en", "tr", t -> hedgeEvents.add("show:" + t));
        check(flow.hold(() -> hedgeEvents.add("enter")), "hold on hedge enter");
        host.advance(1500);
        eq(2, host.pendingAsks.size(), "hedge started while Enter held");
        host.advance(500);
        eq(0, hedgeEvents.size(), "still held at 2000ms (timeout is 3000ms)");
        FakeAsk h1 = host.pendingAsks.get(0);
        FakeAsk h2 = host.pendingAsks.get(1);
        host.pendingAsks.remove(h2);
        h2.complete(TranslateClient.Reply.ok("paralel"));
        host.flushNow();
        eq(Arrays.asList("show:paralel", "enter"), hedgeEvents, "Enter runs after hedge wins");
        check(h1.call.isCancelled(), "slow attempt cancelled");
        host.pendingAsks.remove(h1);

        // 4. Failure of all models + Google's answer (stock arrives AFTER failure)
        AtomicInteger enterCount = new AtomicInteger();
        TranslateFlow.Job jFail1 = flow.begin("fail1", "en", "tr", s -> { });
        check(flow.hold(enterCount::incrementAndGet), "hold on fail1");
        host.finishNextAsk(TranslateClient.Reply.failed());
        host.flushNow();
        host.finishNextAsk(TranslateClient.Reply.failed());
        host.flushNow();
        eq(0, enterCount.get(), "waits for stock after all attempts failed");
        flow.onStock(jFail1);
        host.flushNow();
        eq(1, enterCount.get(), "runs once when stock arrives after failure");
        host.advance(4000);
        eq(1, enterCount.get(), "does not run again on timeout");

        // 5. Failure + Google's answer (stock arrived BEFORE failure)
        AtomicInteger enterCount2 = new AtomicInteger();
        TranslateFlow.Job jFail2 = flow.begin("fail2", "en", "tr", s -> { });
        flow.onStock(jFail2);
        check(flow.hold(enterCount2::incrementAndGet), "hold on fail2");
        host.finishNextAsk(TranslateClient.Reply.failed());
        host.flushNow();
        host.finishNextAsk(TranslateClient.Reply.failed());
        host.flushNow();
        eq(1, enterCount2.get(), "runs once when failure happens with stock already present");
        check(!flow.hold(enterCount2::incrementAndGet), "hold returns false when FAILED");

        // 6. Timeout after 3000ms
        FakeHost hostTimeout = new FakeHost();
        hostTimeout.cfg = TranslateClient.Config.of(true, "k", "", "m1");
        TranslateFlow flowTimeout = new TranslateFlow(hostTimeout);
        AtomicInteger enterTimeout = new AtomicInteger();
        flowTimeout.begin("slow", "en", "tr", s -> { });
        check(flowTimeout.hold(enterTimeout::incrementAndGet), "hold on slow");
        hostTimeout.advance(2999);
        eq(0, enterTimeout.get(), "not released at 2999ms");
        hostTimeout.advance(1);
        eq(1, enterTimeout.get(), "released at 3000ms");
        hostTimeout.finishNextAsk(TranslateClient.Reply.ok("yavaş"));
        hostTimeout.flushNow();
        eq(1, enterTimeout.get(), "late answer does not run action again");

        // 7. Second Enter runs at once
        AtomicInteger secondEnter = new AtomicInteger();
        flowTimeout.begin("twice", "en", "tr", s -> { });
        check(flowTimeout.hold(secondEnter::incrementAndGet), "first Enter holds");
        eq(0, secondEnter.get(), "first Enter waits");
        check(flowTimeout.isHolding(), "isHolding true while held");
        check(flowTimeout.hold(secondEnter::incrementAndGet), "second Enter returns true");
        eq(1, secondEnter.get(), "second Enter runs held action immediately");
        check(!flowTimeout.isHolding(), "isHolding false after release");
        hostTimeout.finishNextAsk(TranslateClient.Reply.ok("iki kez"));
        hostTimeout.flushNow();
        eq(1, secondEnter.get(), "answer after second Enter does not re-run action");

        // 8. begin with another text drops held action without running it
        AtomicInteger dropped = new AtomicInteger();
        flowTimeout.begin("first text", "en", "tr", s -> { });
        check(flowTimeout.hold(dropped::incrementAndGet), "hold on first text");
        flowTimeout.begin("second text", "en", "tr", s -> { });
        hostTimeout.advance(5000);
        while (!hostTimeout.pendingAsks.isEmpty()) {
            hostTimeout.finishNextAsk(TranslateClient.Reply.ok("x"));
            hostTimeout.flushNow();
        }
        eq(0, dropped.get(), "held action dropped on text change");

        // 9. Not held when OFF
        hostTimeout.cfg = null;
        flowTimeout.begin("off text", "en", "tr", s -> { });
        check(!flowTimeout.hold(() -> { }), "hold returns false when OFF");
    }

    private static String readAll(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[1024];
        int n;
        while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
        return out.toString(StandardCharsets.UTF_8.name());
    }

    // ---------------------------------------------------------------- fake Host

    private static final class ScheduledTask implements Comparable<ScheduledTask> {
        final long due;
        final long seq;
        final Runnable runnable;
        boolean cancelled;

        ScheduledTask(long due, long seq, Runnable runnable) {
            this.due = due;
            this.seq = seq;
            this.runnable = runnable;
        }

        @Override
        public int compareTo(ScheduledTask o) {
            int c = Long.compare(due, o.due);
            return c != 0 ? c : Long.compare(seq, o.seq);
        }
    }

    private static final class FakeAsk {
        final TranslateClient.Config config;
        final String model;
        final String text;
        final String source;
        final String target;
        final TranslateClient.Call call;
        final CompletableFuture<TranslateClient.Reply> future = new CompletableFuture<>();
        final CountDownLatch done = new CountDownLatch(1);

        FakeAsk(TranslateClient.Config config, String model, String text,
                String source, String target, TranslateClient.Call call) {
            this.config = config;
            this.model = model;
            this.text = text;
            this.source = source;
            this.target = target;
            this.call = call;
        }

        void complete(TranslateClient.Reply reply) {
            future.complete(reply);
            try {
                if (!done.await(2, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("background ask did not finish");
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private static final class FakeHost implements TranslateFlow.Host {
        long now;
        long seq;
        TranslateClient.Config cfg;
        final PriorityQueue<ScheduledTask> uiQueue = new PriorityQueue<>();
        final List<FakeAsk> asks = new ArrayList<>();
        final List<FakeAsk> pendingAsks = new ArrayList<>();
        final List<Boolean> notices = new ArrayList<>();
        final AtomicInteger bgCancelCount = new AtomicInteger();
        private final ThreadLocal<CountDownLatch> currentEntered = new ThreadLocal<>();
        private final ThreadLocal<FakeAsk> currentAsk = new ThreadLocal<>();
        private final ExecutorService bg = Executors.newCachedThreadPool(r -> {
            Thread t = new Thread(r, "fake-host-bg");
            t.setDaemon(true);
            return t;
        });

        @Override
        public synchronized void postUi(Runnable r, long delayMs) {
            uiQueue.add(new ScheduledTask(now + Math.max(0L, delayMs), seq++, r));
        }

        @Override
        public synchronized void removeUi(Runnable r) {
            for (ScheduledTask t : uiQueue) {
                if (t.runnable == r) t.cancelled = true;
            }
        }

        @Override
        public void runBackground(Runnable r) {
            CountDownLatch enteredOrDone = new CountDownLatch(1);
            bg.execute(() -> {
                currentEntered.set(enteredOrDone);
                currentAsk.set(null);
                try {
                    r.run();
                } finally {
                    FakeAsk a = currentAsk.get();
                    if (a == null) {
                        bgCancelCount.incrementAndGet();
                    } else {
                        a.done.countDown();
                    }
                    currentEntered.remove();
                    currentAsk.remove();
                    enteredOrDone.countDown();
                }
            });
            try {
                if (!enteredOrDone.await(2, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("background task did not start");
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }

        @Override
        public long now() {
            return now;
        }

        @Override
        public TranslateClient.Config config() {
            return cfg;
        }

        @Override
        public TranslateClient.Reply ask(TranslateClient.Config c, String model, String text,
                String source, String target, TranslateClient.Call call) {
            FakeAsk a = new FakeAsk(c, model, text, source, target, call);
            synchronized (this) {
                asks.add(a);
                pendingAsks.add(a);
            }
            currentAsk.set(a);
            CountDownLatch entered = currentEntered.get();
            if (entered != null) entered.countDown();
            try {
                return a.future.get(5, TimeUnit.SECONDS);
            } catch (Exception e) {
                return TranslateClient.Reply.failed();
            }
        }

        @Override
        public void notice(boolean limit) {
            notices.add(limit);
        }

        void finishNextAsk(TranslateClient.Reply reply) {
            FakeAsk a;
            synchronized (this) {
                if (pendingAsks.isEmpty()) throw new IllegalStateException("no pending ask");
                a = pendingAsks.remove(0);
            }
            a.complete(reply);
        }

        void flushNow() {
            while (true) {
                ScheduledTask next;
                synchronized (this) {
                    if (uiQueue.isEmpty() || uiQueue.peek().due > now) break;
                    next = uiQueue.poll();
                }
                if (!next.cancelled) next.runnable.run();
            }
        }

        void advance(long deltaMs) {
            long target = now + deltaMs;
            while (true) {
                ScheduledTask next;
                synchronized (this) {
                    if (uiQueue.isEmpty() || uiQueue.peek().due > target) break;
                    next = uiQueue.poll();
                }
                if (next.cancelled) continue;
                now = next.due;
                next.runnable.run();
            }
            now = target;
        }
    }
}
