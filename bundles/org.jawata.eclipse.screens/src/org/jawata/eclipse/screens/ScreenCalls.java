package org.jawata.eclipse.screens;

import java.io.IOException;
import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * Takes the calls of one web screen (Sprint 28k, Amendment 3). A call is a ticket answered later, off the interface thread; only the theme is
 * answered at once, because a call answered inside the page's own call waits on that call and the browser gives up after ten seconds. A call
 * that needs the person's yes asks first, and only then does its deadline start, after which the page is told the engine did not answer; a
 * call the screen does not name never reaches the engine. What each call does is the screen's ({@link Screen}).
 */
public final class ScreenCalls implements Function<String, String>, AutoCloseable {

    private static final ObjectMapper JSON = new ObjectMapper();

    private final Screen screen;
    private final Consumer<String> deliver;
    private final Supplier<String> theme;
    private final Predicate<String> ask;
    private final ExecutorService workers = Executors.newVirtualThreadPerTaskExecutor();

    /**
     * Takes the calls of a screen whose calls ask the person nothing; a question would be answered no.
     *
     * @param screen  what the screen's calls do
     * @param deliver sends one event to the page, from any thread
     * @param theme   the theme as it is now, as JSON text; asked on the interface thread
     */
    public ScreenCalls(Screen screen, Consumer<String> deliver, Supplier<String> theme) {
        this(screen, deliver, theme, question -> false);
    }

    /**
     * Takes one screen's calls.
     *
     * @param screen  what the screen's calls do
     * @param deliver sends one event to the page, from any thread
     * @param theme   the theme as it is now, as JSON text; asked on the interface thread
     * @param ask     puts a question to the person and answers whether they said yes; called off the interface thread, before a call's deadline
     */
    public ScreenCalls(Screen screen, Consumer<String> deliver, Supplier<String> theme, Predicate<String> ask) {
        this.screen = screen;
        this.deliver = deliver;
        this.theme = theme;
        this.ask = ask;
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
        workers.execute(() -> deliver.accept(answer(ticket, name, args).toString()));
        return null;
    }

    /**
     * The answer; {@code {cancelled: true}} when the person said no to the call's question; or after the call's deadline the words that the
     * engine did not answer. The engine's own work is left to end on its own thread.
     */
    private ObjectNode answer(String ticket, String name, JsonNode args) {
        ScreenCall known = screen.calls().get(name);
        if (known == null) {
            return failure(ticket, name + " is not a call this page may make.");
        }
        Duration deadline;
        try {
            Optional<String> question = known.question().apply(args);
            if (question.isPresent() && !ask.test(question.get())) {
                return answered(ticket, JSON.createObjectNode().put("cancelled", true));
            }
            deadline = known.deadline().apply(args);
        } catch (RuntimeException refused) {
            return failure(ticket, String.valueOf(refused.getMessage()));
        }
        CompletableFuture<JsonNode> work = CompletableFuture.supplyAsync(() -> known.answer().apply(args), workers);
        try {
            return answered(ticket, work.get(deadline.toMillis(), TimeUnit.MILLISECONDS));
        } catch (TimeoutException late) {
            return failure(ticket, "The engine did not answer within " + deadline.toSeconds() + " seconds.");
        } catch (ExecutionException failed) {
            Throwable cause = failed.getCause() instanceof CompletionException wrapped && wrapped.getCause() != null ? wrapped.getCause() : failed.getCause();
            return failure(ticket, cause instanceof TimeoutException ? "The engine did not answer in time." : String.valueOf(cause.getMessage()));
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return failure(ticket, "The answer was cancelled.");
        }
    }

    private static ObjectNode answered(String ticket, JsonNode value) {
        ObjectNode message = JSON.createObjectNode().put("kind", "answer").put("ticket", ticket).put("ok", true);
        message.set("value", value);
        return message;
    }

    private static ObjectNode failure(String ticket, String words) {
        return JSON.createObjectNode().put("kind", "answer").put("ticket", ticket).put("ok", false).put("error", words);
    }

    /** The view was focused: the screen takes a fresh reading next time it is asked. */
    public void refresh() {
        screen.focused();
    }

    /** Stops taking calls: the view has closed. Never waits, because it runs on the interface thread; a call still running ends on its own. */
    @Override
    public void close() {
        workers.shutdown();
    }
}
