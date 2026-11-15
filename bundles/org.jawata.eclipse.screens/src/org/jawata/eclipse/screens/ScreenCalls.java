package org.jawata.eclipse.screens;

import java.io.IOException;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * Answers the calls of one web screen (Sprint 28k, Amendment 3, Stage 25g). Two rules hold it together. A call is a ticket answered later, off
 * the interface thread; only the theme is answered at once, because a call answered inside the page's own call waits on that call and the browser
 * gives up after ten seconds. And a page left open must not write into the recording it shows: every tool call appends a row to that recording, so
 * the page's polls are answered from the last reading, which is taken again only when the view is focused or something the page did changed it.
 * Only the calls named here can reach the engine.
 */
public final class ScreenCalls implements Function<String, String>, AutoCloseable {

    private static final ObjectMapper JSON = new ObjectMapper();
    /** Every shape, never a cut of the list. */
    private static final String PILE = "{\"action\":\"pile\",\"limit\":1000000}";
    /** A cue nothing will match, so the answer is the store speaking and not this machine's own content. */
    private static final String STORE_CHECK = "{\"kind\":\"recall\",\"lane\":\"experience\",\"symptom\":\"jawata screen store check\",\"budget_ms\":10000}";
    /** Slower than this and a recall has already given up by the time it answers. */
    private static final long STORE_SLOW_MILLIS = 1200;
    /** How long an engine call may take before the page is told it did not answer; an engine that hangs must not hold a screen's switch or its reading for ever. */
    private static final Duration DEADLINE = Duration.ofSeconds(30);
    /** A failed reading is kept this long, so a page polling every few seconds does not write a new failure into the recording each time. */
    private static final long RETRY_AFTER_MILLIS = 15_000;

    private final BiFunction<String, String, String> engine;
    private final Consumer<String> deliver;
    private final Supplier<String> theme;
    private final ExecutorService workers = Executors.newVirtualThreadPerTaskExecutor();
    private volatile Duration deadline = DEADLINE;
    /** Touched while holding this object's lock. */
    private CompletableFuture<JsonNode> reading;
    /** When the reading above was started; touched while holding this object's lock. */
    private long startedAt;

    /**
     * Answers one screen's calls.
     *
     * @param engine  runs one tool, given and answering JSON text
     * @param deliver sends one event to the page, from any thread
     * @param theme   the theme as it is now, as JSON text; asked on the interface thread
     */
    public ScreenCalls(BiFunction<String, String, String> engine, Consumer<String> deliver, Supplier<String> theme) {
        this.engine = engine;
        this.deliver = deliver;
        this.theme = theme;
    }

    /**
     * Sets how long an engine call may take before the page is told it did not answer; the default is thirty seconds.
     *
     * @param limit the longest wait
     * @return this
     */
    public ScreenCalls withDeadline(Duration limit) {
        this.deadline = limit;
        return this;
    }

    /**
     * Takes one call of the page.
     *
     * @param text the call as JSON text: {@code {call, ticket, args}}
     * @return the answer for a call answered at once, or null: the answer follows through the page's event function
     */
    @Override
    public String apply(String text) {
        JsonNode call;
        try {
            call = JSON.readTree(text);
        } catch (IOException unreadable) {
            return null;
        }
        String name = call.path("call").asText();
        if ("theme".equals(name)) {
            return theme.get();
        }
        String ticket = call.path("ticket").asText();
        JsonNode args = call.path("args");
        workers.execute(() -> deliver.accept(withinDeadline(ticket, name, args).toString()));
        return null;
    }

    /** The answer, or after the deadline the words that the engine did not answer; the engine's own call is left to end on its own thread. */
    private ObjectNode withinDeadline(String ticket, String name, JsonNode args) {
        CompletableFuture<ObjectNode> call = CompletableFuture.supplyAsync(() -> answer(ticket, name, args), workers);
        try {
            return call.get(deadline.toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException late) {
            return failure(ticket, "The engine did not answer within " + deadline.toSeconds() + " seconds.");
        } catch (ExecutionException | InterruptedException unexpected) {
            return failure(ticket, String.valueOf(unexpected.getMessage()));
        }
    }

    private static ObjectNode failure(String ticket, String words) {
        return JSON.createObjectNode().put("kind", "answer").put("ticket", ticket).put("ok", false).put("error", words);
    }

    private ObjectNode answer(String ticket, String name, JsonNode args) {
        ObjectNode message = JSON.createObjectNode().put("kind", "answer").put("ticket", ticket);
        try {
            JsonNode value = switch (name) {
                case "fieldStatus" -> lastReading();
                case "fieldSetSilence" -> setSilence(switched(args));
                default -> throw new IllegalArgumentException(name + " is not a call this page may make.");
            };
            return message.put("ok", true).set("value", value);
        } catch (RuntimeException failed) {
            Throwable cause = failed instanceof CompletionException && failed.getCause() != null ? failed.getCause() : failed;
            return message.put("ok", false).put("error", cause instanceof TimeoutException ? "The engine did not answer in time." : String.valueOf(cause.getMessage()));
        }
    }

    /** The page's switch as the host takes it: only true or false, because a missing value read as false would switch the reminders back on. */
    private static boolean switched(JsonNode args) {
        JsonNode silenced = args.path("silenced");
        if (!silenced.isBoolean()) {
            throw new IllegalArgumentException("fieldSetSilence needs silenced, true or false.");
        }
        return silenced.asBoolean();
    }

    /** The view was focused: the next call reads again. */
    public synchronized void refresh() {
        reading = null;
    }

    private JsonNode lastReading() {
        return currentReading().join();
    }

    private synchronized CompletableFuture<JsonNode> currentReading() {
        boolean failedLongAgo = reading != null && reading.isCompletedExceptionally() && System.currentTimeMillis() - startedAt > RETRY_AFTER_MILLIS;
        if (reading == null || failedLongAgo) {
            startedAt = System.currentTimeMillis();
            reading = CompletableFuture.supplyAsync(this::read, workers).orTimeout(deadline.toMillis(), TimeUnit.MILLISECONDS);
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
        status.putObject("store").put("health", health).put("millis", millis);
        return status;
    }

    private JsonNode setSilence(boolean silenced) {
        answered(tree(engine.apply("field", JSON.createObjectNode().put("action", "silence").put("silenced", silenced).toString())));
        refresh();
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

    /** Stops taking calls: the view has closed. Never waits, because it runs on the interface thread; a call still running ends on its own. */
    @Override
    public void close() {
        workers.shutdown();
    }
}
