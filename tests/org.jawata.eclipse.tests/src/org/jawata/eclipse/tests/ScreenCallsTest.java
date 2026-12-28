package org.jawata.eclipse.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import org.jawata.eclipse.screens.ScreenCalls;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/** Plan Stage 25g (Amendment 3): what stands between a page and the engine, on a fake engine: tickets off the interface thread, polls that cost the recording nothing, and only named calls. */
public class ScreenCallsTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String OK_PILE = "{\"success\":true,\"data\":{\"shapes\":[],\"silenced\":false}}";

    private final List<String> toolCalls = new CopyOnWriteArrayList<>();
    private final BlockingQueue<String> delivered = new LinkedBlockingQueue<>();
    private final AtomicReference<Thread> ranOn = new AtomicReference<>();
    private volatile String pile = OK_PILE;
    private volatile String store = "{\"success\":true}";
    private volatile long storeMillis;

    private final ScreenCalls calls = new ScreenCalls(new org.jawata.eclipse.screens.ReportingCalls((tool, arguments) -> {
        ranOn.set(Thread.currentThread());
        toolCalls.add(tool + " " + arguments);
        if ("field".equals(tool)) {
            return pile;
        }
        pause(storeMillis);
        return store;
    }), delivered::add, () -> "{\"theme\":\"dark\"}");

    @AfterEach
    void stop() {
        calls.close();
    }

    private static void pause(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    private JsonNode ask(String call, String args) throws Exception {
        assertNull(calls.apply("{\"call\":\"" + call + "\",\"ticket\":\"t\",\"args\":" + args + "}"), "a call is answered later, not inside the page's call");
        String answer = delivered.poll(20, TimeUnit.SECONDS);
        assertTrue(answer != null, "the answer arrived");
        return JSON.readTree(answer);
    }

    @Test
    public void aCallIsAnsweredLaterAndOffTheCallingThread() throws Exception {
        JsonNode answer = ask("fieldStatus", "{}");

        assertEquals("answer", answer.path("kind").asText());
        assertEquals("t", answer.path("ticket").asText());
        assertTrue(answer.path("ok").asBoolean(), answer.toString());
        assertNotEquals(Thread.currentThread(), ranOn.get(), "the engine was not called on the page's thread");
    }

    @Test
    public void aSlowEngineNeverHoldsTheCallingThread() throws Exception {
        storeMillis = 3000;
        long started = System.nanoTime();

        assertNull(calls.apply("{\"call\":\"fieldStatus\",\"ticket\":\"t\",\"args\":{}}"));

        long millis = (System.nanoTime() - started) / 1_000_000;
        assertTrue(millis < 500, "the page's thread was held for " + millis + " ms while the engine was slow");
        assertTrue(delivered.poll(20, TimeUnit.SECONDS) != null, "and the answer still came");
    }

    @Test
    public void theThemeIsAnsweredAtOnce() {
        assertEquals("{\"theme\":\"dark\"}", calls.apply("{\"call\":\"theme\"}"));
    }

    @Test
    public void aPollIsAnsweredFromTheLastReading() throws Exception {
        for (int poll = 0; poll < 20; poll++) {
            ask("fieldStatus", "{}");
        }
        assertEquals(2, toolCalls.size(), "one reading, however many polls: " + toolCalls);
    }

    @Test
    public void focusingTheViewReadsAgain() throws Exception {
        ask("fieldStatus", "{}");
        calls.refresh();
        ask("fieldStatus", "{}");
        assertEquals(4, toolCalls.size(), toolCalls.toString());
    }

    @Test
    public void theWholeListIsAskedFor() throws Exception {
        ask("fieldStatus", "{}");
        assertTrue(toolCalls.get(0).startsWith("field ") && toolCalls.get(0).contains("\"limit\":1000000"), toolCalls.get(0));
    }

    @Test
    public void theSwitchWritesAndThenReadsAgain() throws Exception {
        ask("fieldStatus", "{}");
        toolCalls.clear();

        JsonNode answer = ask("fieldSetSilence", "{\"silenced\":true}");

        assertTrue(answer.path("ok").asBoolean(), answer.toString());
        assertEquals("field {\"action\":\"silence\",\"silenced\":true}", toolCalls.get(0));
        assertEquals(3, toolCalls.size(), "the write and a fresh reading: " + toolCalls);
    }

    @Test
    public void aCallNotNamedHereIsRefused() throws Exception {
        JsonNode answer = ask("experienceVerb", "{\"verb\":\"wipe\"}");

        assertFalse(answer.path("ok").asBoolean());
        assertEquals("experienceVerb is not a call this page may make.", answer.path("error").asText());
        assertEquals(List.of(), toolCalls, "the engine was not reached");
    }

    @Test
    public void aFailedReadingIsSaidAndNotRetriedAtOnce() throws Exception {
        pile = "{\"success\":false,\"error\":{\"message\":\"no recording here\"}}";
        JsonNode failed = ask("fieldStatus", "{}");
        assertFalse(failed.path("ok").asBoolean());
        assertEquals("no recording here", failed.path("error").asText());
        int calls = toolCalls.size();

        pile = OK_PILE;
        JsonNode again = ask("fieldStatus", "{}");
        assertFalse(again.path("ok").asBoolean(), "a page polling every few seconds is told the same, and writes no new failure into the recording");
        assertEquals(calls, toolCalls.size(), "the engine was not asked again: " + toolCalls);

        this.calls.refresh();
        assertTrue(ask("fieldStatus", "{}").path("ok").asBoolean(), "focusing the view reads again");
    }

    @Test
    public void anEngineThatNeverAnswersIsSaidAfterTheDeadline() throws Exception {
        try (ScreenCalls hung = new ScreenCalls(new org.jawata.eclipse.screens.ReportingCalls((tool, arguments) -> {
            pause(20_000);
            return OK_PILE;
        }, java.time.Duration.ofSeconds(1)), delivered::add, () -> "{}")) {
            assertNull(hung.apply("{\"call\":\"fieldStatus\",\"ticket\":\"t\",\"args\":{}}"));

            String answer = delivered.poll(10, TimeUnit.SECONDS);
            assertTrue(answer != null, "the page was told, and not left waiting for ever");
            JsonNode said = JSON.readTree(answer);
            assertFalse(said.path("ok").asBoolean());
            assertTrue(said.path("error").asText().contains("did not answer"), said.toString());
        }
    }

    @Test
    public void aSwitchTheEngineNeverAnswersIsSaidAfterTheDeadline() throws Exception {
        // only the call's own deadline bounds a write: the reading's time limit does not reach it
        try (ScreenCalls hung = new ScreenCalls(new org.jawata.eclipse.screens.ReportingCalls((tool, arguments) -> {
            if (arguments.contains("silence")) {
                pause(20_000);
            }
            return OK_PILE;
        }, java.time.Duration.ofSeconds(1)), delivered::add, () -> "{}")) {
            assertNull(hung.apply("{\"call\":\"fieldSetSilence\",\"ticket\":\"t\",\"args\":{\"silenced\":true}}"));

            String answer = delivered.poll(10, TimeUnit.SECONDS);
            assertTrue(answer != null, "the page was told, and its switch not left waiting for ever");
            assertTrue(JSON.readTree(answer).path("error").asText().contains("did not answer within 1 seconds"), answer);
        }
    }

    @Test
    public void aSwitchThatIsNeitherTrueNorFalseIsRefusedAndNothingIsWritten() throws Exception {
        JsonNode answer = ask("fieldSetSilence", "{}");

        assertFalse(answer.path("ok").asBoolean(), "a missing value read as false would switch the reminders back on");
        assertEquals(List.of(), toolCalls, "the engine was not reached");
    }

    @Test
    public void aStoreThatAnswersIsHealthyWithItsTime() throws Exception {
        JsonNode store = ask("fieldStatus", "{}").path("value").path("store");
        assertEquals("healthy", store.path("health").asText());
        assertTrue(store.path("millis").isNumber(), store.toString());
    }

    @Test
    public void aStoreThatDoesNotAnswerIsSaid() throws Exception {
        store = "{\"success\":false,\"error\":{\"code\":\"KNOWLEDGE_UNAVAILABLE\",\"message\":\"the store file is locked\"}}";
        JsonNode reading = ask("fieldStatus", "{}").path("value").path("store");
        assertEquals("unavailable", reading.path("health").asText());
        assertEquals("the store file is locked", reading.path("why").asText(), "the engine's own words say why");
    }

    @Test
    public void aStoreSlowerThanARecallWaitsIsSlow() throws Exception {
        storeMillis = 1300;
        JsonNode reading = ask("fieldStatus", "{}").path("value").path("store");
        assertEquals("slow", reading.path("health").asText());
        assertTrue(reading.path("why").asText().startsWith("a recall took "), reading.toString());
        assertEquals(1200, reading.path("slowAboveMillis").asInt(), "and above what it counts as slow");
    }

    private static final String TWO_RESOLVED = "{\"success\":true,\"data\":{\"workspace\":{\"healthy\":true,\"warning\":null,\"projects\":["
        + "{\"projectKey\":\"alpha\",\"projectPath\":\"/w/alpha\",\"unresolvedDependencyCount\":0,\"healthy\":true,\"problem\":null,\"remedy\":null},"
        + "{\"projectKey\":\"beta\",\"projectPath\":\"/w/beta\",\"unresolvedDependencyCount\":0,\"healthy\":true,\"problem\":null,\"remedy\":null}]}}}";
    private static final String ONE_UNRESOLVED = "{\"success\":true,\"data\":{\"workspace\":{\"healthy\":true,\"warning\":null,\"projects\":["
        + "{\"projectKey\":\"alpha\",\"projectPath\":\"/w/alpha\",\"unresolvedDependencyCount\":3,\"healthy\":true,\"problem\":null,\"remedy\":null}]}}}";
    private static final String NOT_RUNNING = "{\"success\":false,\"error\":{\"code\":\"ENGINE_NOT_RUNNING\",\"message\":\"The engine inside Eclipse is not running.\"}}";
    private static final String NO_WORKSPACE = "{\"success\":true,\"data\":{}}";

    /** Asks the Reporting screen's resolutionStatus call, over a fake engine that answers every tool with the given text. */
    private static JsonNode resolutionFrom(String engineAnswer) {
        org.jawata.eclipse.screens.ScreenCall call = new org.jawata.eclipse.screens.ReportingCalls((tool, arguments) -> engineAnswer)
            .calls().get("resolutionStatus");
        assertTrue(call != null, "resolutionStatus is a named call of the Reporting screen");
        return call.answer().apply(JSON.createObjectNode());
    }

    @Test
    public void aRunningEngineGivesOneRowForItsWorkspace() {
        JsonNode rows = resolutionFrom(TWO_RESOLVED);

        assertTrue(rows.isArray() && rows.size() == 1, "a list of one row, not " + rows);
        JsonNode row = rows.get(0);
        assertTrue(row.path("reachable").asBoolean(), row.toString());
        assertTrue(row.path("healthy").asBoolean(), row.toString());
        assertEquals(2, row.path("projects").size(), "both projects of the workspace");
        assertEquals(0, row.path("projects").get(0).path("unresolved").asInt());
        assertEquals(0, row.path("projects").get(1).path("unresolved").asInt());
    }

    @Test
    public void aProjectsUnresolvedDependenciesAreCountedInItsRow() {
        JsonNode rows = resolutionFrom(ONE_UNRESOLVED);

        assertEquals(3, rows.get(0).path("projects").get(0).path("unresolved").asInt());
    }

    @Test
    public void aStoppedEngineGivesOneRowSayingEngineNotRunning() {
        JsonNode rows = resolutionFrom(NOT_RUNNING);

        assertTrue(rows.isArray() && rows.size() == 1, "a list of one row, not " + rows);
        JsonNode row = rows.get(0);
        assertFalse(row.path("reachable").asBoolean(), row.toString());
        assertFalse(row.path("healthy").asBoolean(), row.toString());
        assertEquals("engine not running", row.path("warning").asText());
        assertEquals(0, row.path("projects").size(), "no projects are known while the engine is down");
    }

    @Test
    public void aRunningEngineWithNoWorkspaceGivesOneEmptyHealthyRow() {
        JsonNode rows = resolutionFrom(NO_WORKSPACE);

        assertTrue(rows.isArray() && rows.size() == 1, "a list of one row, not " + rows);
        JsonNode row = rows.get(0);
        assertTrue(row.path("reachable").asBoolean(), row.toString());
        assertTrue(row.path("healthy").asBoolean(), row.toString());
        assertEquals(0, row.path("projects").size(), "a workspace with zero projects");
    }
}
