package io.github.leekin2.xgboard;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Pure-Java state machine for better translation behind Gboard's Translate box: debouncing,
 * rate-adaptive pacing, in-memory cache, hedged parallel fallback across models, pauses,
 * bad-key circuit breaker, and Enter-key hold until the better answer arrives. Everything runs
 * on the UI thread except {@link Host#ask}.
 */
final class TranslateFlow {
    /** Long enough that swiped words do not each cost one of the day's free requests. */
    static final long DEBOUNCE_MS = 800L;
    static final long BUSY_DEBOUNCE_MS = 1_500L;
    static final int BUSY_THRESHOLD = 8;
    static final long BUSY_WINDOW_MS = 60_000L;
    static final int CACHE_LIMIT = 30;
    static final long HEDGE_MS = 1_500L;
    static final long FAILURE_PAUSE_MS = 30_000L;
    static final int FAILURE_STREAK_LIMIT = 3;
    static final long LIMIT_NOTICE_MIN_MS = 5 * 60 * 1000L;
    static final long HOLD_TIMEOUT_MS = 3_000L;
    static final int MAX_TEXT_LENGTH = 8_192;

    interface Host {
        void postUi(Runnable r, long delayMs);
        void removeUi(Runnable r);
        void runBackground(Runnable r);
        long now();
        TranslateClient.Config config();
        TranslateClient.Reply ask(TranslateClient.Config c, String model, String text, String source,
                String target, TranslateClient.Call call);
        void notice(boolean limit);
    }

    interface Sink {
        void show(String translation);
    }

    enum State {
        WAITING, RUNNING, DONE, FAILED, OFF
    }

    /** Why Google's text stays for longer with the current settings. */
    enum Problem {
        NONE, KEY, LIMIT
    }

    static final class Job {
        final String text;
        final String source;
        final String target;
        Sink sink;
        State state;
        String better;
        boolean stockArrived;
        TranslateClient.Config config;
        final Set<String> triedModels = new HashSet<>();
        final List<TranslateClient.Call> calls = new ArrayList<>();
        Runnable timer;
        Runnable hedgeTimer;
        boolean sawFailedAttempt;

        Job(String text, String source, String target, Sink sink) {
            this.text = text;
            this.source = source;
            this.target = target;
            this.sink = sink;
            this.state = State.OFF;
        }
    }

    private final Host host;
    private final Map<CacheKey, String> cache = new LinkedHashMap<CacheKey, String>(32, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<CacheKey, String> eldest) {
            return size() > CACHE_LIMIT;
        }
    };
    private final Deque<Long> sentTimes = new ArrayDeque<>();
    private final Map<ModelKey, Long> modelPauseUntil = new HashMap<>();
    private final Set<ModelKey> noModelSet = new HashSet<>();
    private final Set<TranslateClient.Config> badConfigNotified = new HashSet<>();
    private final Map<TranslateClient.Config, Long> limitNoticedUntil = new HashMap<>();

    private TranslateClient.Config badKeyConfig;
    private int consecutiveFailures;
    private long failurePauseUntil;

    private Job current;
    private Runnable heldAction;
    private Job heldJob;
    private String heldText;
    private Runnable heldTimeout;

    TranslateFlow(Host host) {
        this.host = host;
    }

    Job begin(String text, String source, String target, Sink sink) {
        String t = text == null ? "" : text;
        String src = source == null ? "" : source;
        String dst = target == null ? "" : target;

        TranslateClient.Config cfg = host.config();
        Job prev = current;
        if (prev != null
                && prev.state == State.RUNNING
                && cfg != null
                && prev.text.equals(t)
                && prev.source.equals(src)
                && prev.target.equals(dst)
                && cfg.equals(prev.config)) {
            prev.sink = sink;
            prev.stockArrived = false;
            return prev;
        }

        if (heldAction != null && !t.equals(heldText)) {
            dropHeld();
        }

        if (prev != null) {
            cancelJob(prev);
        }

        Job job = new Job(t, src, dst, sink);
        current = job;

        if (cfg == null
                || t.length() > MAX_TEXT_LENGTH
                || !hasLetter(t)
                || sameLanguage(src, dst)) {
            job.state = State.OFF;
            return job;
        }

        if (badKeyConfig != null) {
            if (badKeyConfig.equals(cfg)) {
                job.state = State.OFF;
                return job;
            }
            badKeyConfig = null;
            consecutiveFailures = 0;
            failurePauseUntil = 0L;
        }

        CacheKey key = new CacheKey(t, src, dst, cfg);
        String cached = cache.get(key);
        if (cached != null) {
            job.better = cached;
            job.state = State.DONE;
            if (sink != null) sink.show(cached);
            return job;
        }

        job.state = State.WAITING;
        long delay = countRecentRequests(host.now()) >= BUSY_THRESHOLD ? BUSY_DEBOUNCE_MS : DEBOUNCE_MS;
        Runnable timer = () -> startJob(job);
        job.timer = timer;
        host.postUi(timer, delay);
        return job;
    }

    String onStock(Job job) {
        if (job == null) return null;
        job.stockArrived = true;
        if (job == heldJob && heldAction != null && (job.state == State.FAILED || job.state == State.OFF)) {
            // Post so Gboard's own callback writes the stock text before Enter commits it.
            host.postUi(() -> releaseHeldIfFor(job), 0L);
        }
        return job.better;
    }

    Problem problem() {
        TranslateClient.Config cfg = host.config();
        if (cfg == null) return Problem.NONE;
        if (cfg.equals(badKeyConfig) || allModelsMissing(cfg)) return Problem.KEY;
        Long until = limitNoticedUntil.get(cfg);
        return until != null && until > host.now() ? Problem.LIMIT : Problem.NONE;
    }

    boolean isPending(CharSequence boxText) {
        Job j = current;
        if (j == null || (j.state != State.WAITING && j.state != State.RUNNING)) return false;
        if (boxText == null) return false;
        return j.text.equals(boxText.toString().trim());
    }

    boolean isHolding() {
        return heldAction != null;
    }

    boolean hold(Runnable action) {
        if (heldAction != null) {
            runHeldNow();
            return true;
        }
        Job j = current;
        if (j == null || (j.state != State.WAITING && j.state != State.RUNNING)) {
            return false;
        }
        if (j.state == State.WAITING) {
            startJob(j);
        }
        if (j != current || (j.state != State.WAITING && j.state != State.RUNNING)) {
            return false;
        }
        heldAction = action;
        heldJob = j;
        heldText = j.text;
        Runnable timeout = () -> {
            if (heldJob == j) {
                runHeldNow();
            }
        };
        heldTimeout = timeout;
        host.postUi(timeout, HOLD_TIMEOUT_MS);
        return true;
    }

    private void startJob(Job job) {
        if (job != current || job.state != State.WAITING) return;
        if (job.timer != null) {
            host.removeUi(job.timer);
            job.timer = null;
        }

        TranslateClient.Config cfg = host.config();
        if (cfg == null) {
            job.state = State.OFF;
            if (job == heldJob && job.stockArrived) releaseHeldIfFor(job);
            return;
        }

        if (badKeyConfig != null) {
            if (badKeyConfig.equals(cfg)) {
                job.state = State.OFF;
                if (job == heldJob && job.stockArrived) releaseHeldIfFor(job);
                return;
            }
            badKeyConfig = null;
            consecutiveFailures = 0;
            failurePauseUntil = 0L;
        }

        CacheKey cacheKey = new CacheKey(job.text, job.source, job.target, cfg);
        String cached = cache.get(cacheKey);
        if (cached != null) {
            job.better = cached;
            job.state = State.DONE;
            try {
                if (job.sink != null) job.sink.show(cached);
            } finally {
                releaseHeldIfFor(job);
            }
            return;
        }

        long now = host.now();
        if (now < failurePauseUntil) {
            failJob(job, false);
            return;
        }

        String model = pickNextModel(cfg, job, now);
        if (model == null) {
            maybeNoticeLimit(cfg, now);
            failJob(job, false);
            return;
        }

        job.config = cfg;
        job.state = State.RUNNING;
        recordRequest(now);
        launchAttempt(job, cfg, model);
        Runnable hedge = () -> onHedgeTimer(job, cfg);
        job.hedgeTimer = hedge;
        host.postUi(hedge, HEDGE_MS);
    }

    private void onHedgeTimer(Job job, TranslateClient.Config cfg) {
        job.hedgeTimer = null;
        if (job != current || job.state != State.RUNNING || job.calls.size() != 1) return;
        String next = pickNextModel(cfg, job, host.now());
        if (next != null) {
            launchAttempt(job, cfg, next);
        }
    }

    private void launchAttempt(Job job, TranslateClient.Config cfg, String model) {
        job.triedModels.add(model);
        TranslateClient.Call call = new TranslateClient.Call();
        job.calls.add(call);
        host.runBackground(() -> {
            TranslateClient.Reply reply;
            try {
                reply = host.ask(cfg, model, job.text, job.source, job.target, call);
            } catch (Throwable ignored) {
                reply = TranslateClient.Reply.failed();
            }
            TranslateClient.Reply finalReply = reply != null ? reply : TranslateClient.Reply.failed();
            host.postUi(() -> onReply(job, cfg, model, call, finalReply), 0L);
        });
    }

    private void onReply(Job job, TranslateClient.Config cfg, String model,
            TranslateClient.Call call, TranslateClient.Reply reply) {
        job.calls.remove(call);
        if (reply.status == TranslateClient.Status.CANCELLED) {
            if (job == current && job.state == State.RUNNING && job.calls.isEmpty()) {
                failJob(job, false);
            }
            return;
        }

        if (reply.status == TranslateClient.Status.OK) {
            String cleaned = TranslateClient.clean(job.text, reply.text);
            if (!cleaned.isEmpty()) {
                if (job.state == State.DONE) {
                    return;
                }
                consecutiveFailures = 0;
                failurePauseUntil = 0L;
                cache.put(new CacheKey(job.text, job.source, job.target, cfg), cleaned);
                clearHedgeTimer(job);
                cancelCalls(job);
                job.better = cleaned;
                job.state = State.DONE;
                if (job == current) {
                    try {
                        if (job.sink != null) job.sink.show(cleaned);
                    } finally {
                        releaseHeldIfFor(job);
                    }
                }
                return;
            }
            reply = TranslateClient.Reply.failed();
        }

        if (reply.status == TranslateClient.Status.BAD_KEY) {
            badKeyConfig = cfg;
            if (badConfigNotified.add(cfg)) {
                host.notice(false);
            }
            clearHedgeTimer(job);
            cancelCalls(job);
            if (job == current && job.state == State.RUNNING) {
                failJob(job, false);
            }
            return;
        }

        long now = host.now();
        if (reply.status == TranslateClient.Status.LIMIT) {
            long waitMs = reply.waitMs > 0L ? reply.waitMs : 60_000L;
            modelPauseUntil.put(new ModelKey(cfg, model), now + waitMs);
        } else if (reply.status == TranslateClient.Status.NO_MODEL) {
            noModelSet.add(new ModelKey(cfg, model));
            if (allModelsMissing(cfg) && badConfigNotified.add(cfg)) {
                host.notice(false);
            }
        } else {
            job.sawFailedAttempt = true;
        }

        if (job != current || job.state != State.RUNNING) {
            if (reply.status == TranslateClient.Status.LIMIT) {
                maybeNoticeLimit(cfg, now);
            }
            return;
        }

        if (!job.calls.isEmpty()) {
            return;
        }

        String next = pickNextModel(cfg, job, now);
        if (next != null) {
            launchAttempt(job, cfg, next);
            return;
        }
        maybeNoticeLimit(cfg, now);
        failJob(job, job.sawFailedAttempt);
    }

    private void failJob(Job job, boolean countAsFailure) {
        clearHedgeTimer(job);
        job.state = State.FAILED;
        if (countAsFailure) {
            consecutiveFailures++;
            if (consecutiveFailures >= FAILURE_STREAK_LIMIT) {
                failurePauseUntil = host.now() + FAILURE_PAUSE_MS;
            }
        }
        if (job == heldJob && job.stockArrived) {
            releaseHeldIfFor(job);
        }
    }

    private void cancelJob(Job job) {
        if (job.timer != null) {
            host.removeUi(job.timer);
            job.timer = null;
        }
        clearHedgeTimer(job);
        cancelCalls(job);
    }

    private void clearHedgeTimer(Job job) {
        if (job.hedgeTimer != null) {
            host.removeUi(job.hedgeTimer);
            job.hedgeTimer = null;
        }
    }

    private void cancelCalls(Job job) {
        if (job.calls.isEmpty()) return;
        List<TranslateClient.Call> toCancel = new ArrayList<>(job.calls);
        job.calls.clear();
        host.runBackground(() -> {
            for (TranslateClient.Call c : toCancel) {
                c.cancel();
            }
        });
    }

    private String pickNextModel(TranslateClient.Config cfg, Job job, long now) {
        for (String model : cfg.models) {
            if (job.triedModels.contains(model)) continue;
            ModelKey mk = new ModelKey(cfg, model);
            if (noModelSet.contains(mk)) continue;
            Long until = modelPauseUntil.get(mk);
            if (until != null && until > now) continue;
            return model;
        }
        return null;
    }

    private boolean allModelsMissing(TranslateClient.Config cfg) {
        if (cfg.models.isEmpty()) return true;
        for (String model : cfg.models) {
            if (!noModelSet.contains(new ModelKey(cfg, model))) return false;
        }
        return true;
    }

    private void maybeNoticeLimit(TranslateClient.Config cfg, long now) {
        if (cfg.models.isEmpty()) return;
        long shortestUntil = Long.MAX_VALUE;
        for (String model : cfg.models) {
            ModelKey mk = new ModelKey(cfg, model);
            if (noModelSet.contains(mk)) continue;
            Long until = modelPauseUntil.get(mk);
            if (until == null || until <= now) {
                return;
            }
            if (until < shortestUntil) {
                shortestUntil = until;
            }
        }
        if (shortestUntil == Long.MAX_VALUE) return;
        if (shortestUntil - now < LIMIT_NOTICE_MIN_MS) return;
        Long noticed = limitNoticedUntil.get(cfg);
        if (noticed != null && shortestUntil <= noticed) return;
        limitNoticedUntil.put(cfg, shortestUntil);
        host.notice(true);
    }

    private void recordRequest(long now) {
        pruneRecentRequests(now);
        sentTimes.addLast(now);
    }

    private int countRecentRequests(long now) {
        pruneRecentRequests(now);
        return sentTimes.size();
    }

    private void pruneRecentRequests(long now) {
        long cutoff = now - BUSY_WINDOW_MS;
        while (!sentTimes.isEmpty() && sentTimes.peekFirst() <= cutoff) {
            sentTimes.removeFirst();
        }
    }

    private void releaseHeldIfFor(Job job) {
        if (heldAction != null && heldJob == job) {
            runHeldNow();
        }
    }

    private void runHeldNow() {
        Runnable action = heldAction;
        dropHeld();
        if (action != null) {
            action.run();
        }
    }

    private void dropHeld() {
        if (heldTimeout != null) {
            host.removeUi(heldTimeout);
            heldTimeout = null;
        }
        heldAction = null;
        heldJob = null;
        heldText = null;
    }

    private static boolean hasLetter(String text) {
        for (int i = 0; i < text.length(); ) {
            int cp = text.codePointAt(i);
            if (Character.isLetter(cp)) return true;
            i += Character.charCount(cp);
        }
        return false;
    }

    private static boolean sameLanguage(String source, String target) {
        if (source == null || target == null || source.isEmpty() || target.isEmpty()) return false;
        if ("auto".equalsIgnoreCase(source)) return false;
        return source.equalsIgnoreCase(target);
    }

    private static final class CacheKey {
        final String text;
        final String source;
        final String target;
        final TranslateClient.Config config;

        CacheKey(String text, String source, String target, TranslateClient.Config config) {
            this.text = text;
            this.source = source;
            this.target = target;
            this.config = config;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof CacheKey other)) return false;
            return Objects.equals(text, other.text)
                    && Objects.equals(source, other.source)
                    && Objects.equals(target, other.target)
                    && Objects.equals(config, other.config);
        }

        @Override
        public int hashCode() {
            return Objects.hash(text, source, target, config);
        }
    }

    private static final class ModelKey {
        final TranslateClient.Config config;
        final String model;

        ModelKey(TranslateClient.Config config, String model) {
            this.config = config;
            this.model = model;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof ModelKey other)) return false;
            return Objects.equals(config, other.config) && Objects.equals(model, other.model);
        }

        @Override
        public int hashCode() {
            return Objects.hash(config, model);
        }
    }
}
