package org.jawata.eclipse.screens;

import java.io.IOException;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.BiFunction;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * What the Reporting screen may ask (Sprint 28k, Amendment 3, Stage 25g): the failure recording with the knowledge store's health, and the
 * switch for the reminders. A page left open must not write into the recording it shows, and every tool call appends a row to it, so the page's
 * polls are answered from the last reading, which is taken again only when the view is focused or the screen changed something.
 */
public final class ReportingCalls implements Screen {

    private static final ObjectMapper JSON = new ObjectMapper();
    /** Every shape, never a cut of the list. */
    private static final String PILE = "{\"action\":\"pile\",\"limit\":1000000}";
    /** A cue nothing will match, so the answer is the store speaking and not this machine's own content. */
    private static final String STORE_CHECK = "{\"kind\":\"recall\",\"lane\":\"experience\",\"symptom\":\"jawata screen store check\",\"budget_ms\":10000}";
    /** Slower than this and a recall has already given up by the time it answers. */
    private static final long STORE_SLOW_MILLIS = 1200;
    /** A failed reading is kept this long, so a page polling every few seconds does not write a new failure into the recording each time. */
    private static final long RETRY_AFTER_MILLIS = 15_000;

    private final BiFunction<String, String, String> engine;
    private final Duration deadline;
    /** The name the resolution status shows for the workspace. */
    private final String workspace;
    /** Touched while holding this object's lock. */
    private CompletableFuture<JsonNode> reading;
    /** When the reading above was started; touched while holding this object's lock. */
    private long startedAt;

    /**
     * Reporting's calls, each allowed thirty seconds.
     *
     * @param engine runs one tool, given and answering JSON text
     */
    public ReportingCalls(BiFunction<String, String, String> engine) {
        this(engine, Duration.ofSeconds(30));
    }

    /**
     * Reporting's calls, each allowed the given time.
     *
     * @param engine   runs one tool, given and answering JSON text
     * @param deadline how long a reading or a change of the switch may take
     */
    public ReportingCalls(BiFunction<String, String, String> engine, Duration deadline) {
        this(engine, deadline, "Eclipse workspace");
    }

    /**
     * Reporting's calls, each allowed the given time, with the workspace named as the resolution status shows it.
     *
     * @param engine    runs one tool, given and answering JSON text
     * @param deadline  how long a reading or a change of the switch may take
     * @param workspace the name the resolution status shows for the workspace
     */
    public ReportingCalls(BiFunction<String, String, String> engine, Duration deadline, String workspace) {
        this.engine = engine;
        this.deadline = deadline;
        this.workspace = workspace;
    }

    @Override
    public Map<String, ScreenCall> calls() {
        return Map.of("fieldStatus", new ScreenCall(deadline, args -> lastReading()),
            "fieldSetSilence", new ScreenCall(deadline, args -> setSilence(switched(args))),
            "resolutionStatus", new ScreenCall(deadline, args -> ResolutionRows.read(engine, workspace)));
    }

    @Override
    public synchronized void focused() {
        reading = null;
    }

    /** The page's switch as the host takes it: only true or false, because a missing value read as false would switch the reminders back on. */
    private static boolean switched(JsonNode args) {
        JsonNode silenced = args.path("silenced");
        if (!silenced.isBoolean()) {
            throw new IllegalArgumentException("fieldSetSilence needs silenced, true or false.");
        }
        return silenced.asBoolean();
    }

    private JsonNode lastReading() {
        return currentReading().join();
    }

    private synchronized CompletableFuture<JsonNode> currentReading() {
        boolean failedLongAgo = reading != null && reading.isCompletedExceptionally() && System.currentTimeMillis() - startedAt > RETRY_AFTER_MILLIS;
        if (reading == null || failedLongAgo) {
            startedAt = System.currentTimeMillis();
            reading = CompletableFuture.supplyAsync(this::read, work -> Thread.ofVirtual().start(work)).orTimeout(deadline.toMillis(), TimeUnit.MILLISECONDS);
        }
        return reading;
    }

    private JsonNode read() {
        ObjectNode status = JSON.createObjectNode();
        status.set("pile", answered(tree(engine.apply("field", PILE))).path("data"));
        long started = System.nanoTime();
        JsonNode store = tree(engine.apply("experience", STORE_CHECK));
        long millis = (System.nanoTime() - started) / 1_000_000;
        String health = !store.path("success").asBoolean() ? "unavailable" : millis > STORE_SLOW_MILLIS ? "slow" : "healthy";
        ObjectNode storeReading = status.putObject("store").put("health", health).put("millis", millis).put("slowAboveMillis", STORE_SLOW_MILLIS);
        // why it needs a look, in words the person can act on: the engine's own when it did not answer
        if ("unavailable".equals(health)) {
            storeReading.put("why", store.path("error").path("message").asText("the knowledge store did not answer"));
        } else if ("slow".equals(health)) {
            storeReading.put("why", "a recall took " + millis + " ms");
        }
        return status;
    }

    private JsonNode setSilence(boolean silenced) {
        answered(tree(engine.apply("field", JSON.createObjectNode().put("action", "silence").put("silenced", silenced).toString())));
        focused();
        return lastReading();
    }

    private static JsonNode answered(JsonNode response) {
        if (!response.path("success").asBoolean()) {
            throw new IllegalStateException(response.path("error").path("message").asText("The engine did not answer."));
        }
        return response;
    }

    private static JsonNode tree(String text) {
        try {
            return JSON.readTree(text);
        } catch (IOException unreadable) {
            throw new IllegalStateException("The engine's answer could not be read.", unreadable);
        }
    }
}
