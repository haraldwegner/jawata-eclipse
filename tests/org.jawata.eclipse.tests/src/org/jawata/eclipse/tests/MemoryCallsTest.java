package org.jawata.eclipse.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import org.jawata.eclipse.screens.MemoryCalls;
import org.jawata.eclipse.screens.ScreenCall;
import org.jawata.eclipse.screens.ScreenCalls;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.TextNode;

/**
 * Plan Stage 25h (Amendment 3): what the Memory screen may ask the host, on a recording engine. The host keeps the list of store actions, asks
 * the person before a destructive one and before its deadline starts, and alone tells the engine that the person confirmed.
 */
public class MemoryCallsTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String OK = "{\"success\":true,\"data\":{\"total\":3,\"store\":{\"file\":\"/x/store.mv.db\",\"bytes\":10}}}";
    private static final String WIPE_QUESTION = "wipe removes EVERY entry from this store. Continue?";

    private final List<String> engineCalls = new CopyOnWriteArrayList<>();
    private final List<String> questions = new CopyOnWriteArrayList<>();
    private final LinkedBlockingQueue<String> delivered = new LinkedBlockingQueue<>();
    private boolean yes;
    private ScreenCalls calls;

    private ScreenCalls host() {
        MemoryCalls memory = new MemoryCalls((tool, arguments) -> {
            engineCalls.add(tool + " " + arguments);
            return OK;
        }, () -> "shared", new org.jawata.eclipse.screens.ScreenFiles() {
            @Override
            public Optional<String> open(String title, List<String> extensions) {
                return Optional.of("/chosen/" + title + "." + String.join(",", extensions));
            }

            @Override
            public Optional<String> save(String title, String name, List<String> extensions) {
                return Optional.empty();
            }
        });
        calls = new ScreenCalls(memory, delivered::add, () -> "{}", question -> {
            questions.add(question);
            return yes;
        });
        return calls;
    }

    @AfterEach
    void close() {
        if (calls != null) {
            calls.close();
        }
    }

    private JsonNode ask(String call, String args) throws Exception {
        host().apply("{\"call\":\"" + call + "\",\"ticket\":\"t\",\"args\":" + args + "}");
        String answer = delivered.poll(10, TimeUnit.SECONDS);
        assertTrue(answer != null, "the page was answered");
        return JSON.readTree(answer);
    }

    @Test
    public void theStatusCarriesTheStoreSettingAndTheEnginesFigures() throws Exception {
        JsonNode answer = ask("knowledgeStatus", "{}");

        assertTrue(answer.path("ok").asBoolean(), answer.toString());
        assertEquals("shared", answer.path("value").path("mode").asText());
        assertEquals(3, answer.path("value").path("stats").path("total").asInt());
        assertEquals(List.of("experience {\"kind\":\"stats\"}"), engineCalls);
    }

    @Test
    public void aWipeThePersonSaysNoToNeverReachesTheEngine() throws Exception {
        yes = false;
        JsonNode answer = ask("experienceVerb", "{\"verb\":\"wipe\",\"args\":{}}");

        assertTrue(answer.path("value").path("cancelled").asBoolean(), answer.toString());
        assertEquals(List.of(WIPE_QUESTION), questions, "the person was asked, in the studio's words");
        assertEquals(List.of(), engineCalls, "nothing reached the engine");
    }

    @Test
    public void aWipeThePersonSaysYesToIsDone() throws Exception {
        yes = true;
        JsonNode answer = ask("experienceVerb", "{\"verb\":\"wipe\",\"args\":{}}");

        assertTrue(answer.path("ok").asBoolean(), answer.toString());
        assertEquals(List.of("experience {\"kind\":\"wipe\"}"), engineCalls);
    }

    @Test
    public void onlyTheHostTellsTheEngineThePersonConfirmedARestore() throws Exception {
        yes = true;
        ask("experienceVerb", "{\"verb\":\"restore\",\"args\":{\"name\":\"v1.zip\",\"confirm\":false}}");
        // asked with no name it lists the versions, asks nothing, and a confirmation the page sends is not passed on
        calls.apply("{\"call\":\"experienceVerb\",\"ticket\":\"u\",\"args\":{\"verb\":\"restore\",\"args\":{\"confirm\":true}}}");
        assertTrue(delivered.poll(10, TimeUnit.SECONDS) != null);

        assertEquals(List.of("experience {\"kind\":\"restore\",\"name\":\"v1.zip\",\"confirm\":true}", "experience {\"kind\":\"restore\"}"), engineCalls);
        assertEquals(1, questions.size(), "only putting a version back asked: " + questions);
        assertTrue(questions.get(0).startsWith("Restore “v1.zip”?"), questions.get(0));
    }

    @Test
    public void anActionTheHostDoesNotListIsRefusedWithoutAQuestion() throws Exception {
        yes = true;
        JsonNode answer = ask("experienceVerb", "{\"verb\":\"wipe_and_import\",\"args\":{\"confirm\":true}}");

        assertFalse(answer.path("ok").asBoolean());
        assertEquals("wipe_and_import is not a store action this page may ask for.", answer.path("error").asText());
        assertEquals(List.of(), questions);
        assertEquals(List.of(), engineCalls);
    }

    @Test
    public void cleanUpIsOneQuestionAndThreeSteps() throws Exception {
        yes = true;
        JsonNode answer = ask("experienceVerb", "{\"verb\":\"cleanUp\",\"args\":{}}");

        assertTrue(answer.path("ok").asBoolean(), answer.toString());
        assertEquals(1, questions.size());
        assertEquals(List.of("experience {\"kind\":\"prune\",\"days\":30}", "experience {\"kind\":\"dedup\",\"confirm\":true}", "experience {\"kind\":\"compact\"}"),
            engineCalls);
        assertEquals(3, answer.path("value").path("prune").path("total").asInt(), "each step's answer is kept under its name");
    }

    @Test
    public void retiringARuleNamesItInTheQuestionAndSendsOnlyItsId() throws Exception {
        yes = true;
        ask("experienceVerb", "{\"verb\":\"retire_rule\",\"args\":{\"id\":\"r1\",\"summary\":\"Keep it short.\"}}");

        assertTrue(questions.get(0).contains("Keep it short."), questions.get(0));
        assertEquals(List.of("experience {\"kind\":\"retire_rule\",\"id\":\"r1\"}"), engineCalls);
    }

    @Test
    public void theFileDialogsAnswerThePathOrNothing() throws Exception {
        JsonNode chosen = ask("openDialog", "{\"options\":{\"title\":\"Import memory export\",\"extensions\":[\"json\"]}}");
        calls.apply("{\"call\":\"saveDialog\",\"ticket\":\"u\",\"args\":{\"options\":{\"title\":\"Export\",\"name\":\"x.json\"}}}");
        JsonNode cancelled = JSON.readTree(delivered.poll(10, TimeUnit.SECONDS));

        assertEquals("/chosen/Import memory export.json", chosen.path("value").asText());
        assertTrue(cancelled.path("value").isNull(), cancelled.toString());
    }

    @Test
    public void thePersonsTimeOnAQuestionIsNotTheEnginesDeadline() throws Exception {
        // the work takes a moment, as the engine's does: a deadline shortened by the person's time would not leave it one
        org.jawata.eclipse.screens.Screen screen = () -> Map.of("x", new ScreenCall(args -> Duration.ofMillis(300), args -> Optional.of("Sure?"), args -> {
            pause(100);
            return new TextNode("done");
        }));
        try (ScreenCalls slow = new ScreenCalls(screen, delivered::add, () -> "{}", question -> {
            pause(1500);
            return true;
        })) {
            slow.apply("{\"call\":\"x\",\"ticket\":\"t\",\"args\":{}}");
            JsonNode answer = JSON.readTree(delivered.poll(10, TimeUnit.SECONDS));

            assertTrue(answer.path("ok").asBoolean(), "answered although the person took five deadlines to say yes: " + answer);
            assertEquals("done", answer.path("value").asText());
        }
    }

    @Test
    public void anExportGoesOnlyToAFileThePersonChoseInTheDialog() throws Exception {
        JsonNode refused = ask("experienceVerb", "{\"verb\":\"export\",\"args\":{\"path\":\"/etc/passwd\"}}");
        assertFalse(refused.path("ok").asBoolean(), refused.toString());
        assertEquals(List.of(), engineCalls, "a path the page names on its own reaches nothing");

        calls.apply("{\"call\":\"openDialog\",\"ticket\":\"o\",\"args\":{\"options\":{\"title\":\"Import memory export\",\"extensions\":[\"json\"]}}}");
        String path = JSON.readTree(delivered.poll(10, TimeUnit.SECONDS)).path("value").asText();
        calls.apply("{\"call\":\"experienceVerb\",\"ticket\":\"i\",\"args\":{\"verb\":\"import\",\"args\":{\"path\":\"" + path + "\"}}}");
        JsonNode imported = JSON.readTree(delivered.poll(10, TimeUnit.SECONDS));

        assertTrue(imported.path("ok").asBoolean(), imported.toString());
        assertEquals(List.of("experience {\"kind\":\"import\",\"path\":\"" + path + "\"}"), engineCalls);
    }

    @Test
    public void listingTheVersionsIsAReadingAndPuttingOneBackMayTakeMinutes() throws Exception {
        MemoryCalls memory = new MemoryCalls((tool, arguments) -> OK, () -> "shared", null);
        ScreenCall verb = memory.calls().get("experienceVerb");

        assertEquals(Duration.ofSeconds(30), verb.deadline().apply(JSON.readTree("{\"verb\":\"restore\",\"args\":{}}")));
        assertEquals(Duration.ofMinutes(10), verb.deadline().apply(JSON.readTree("{\"verb\":\"restore\",\"args\":{\"name\":\"v1.zip\"}}")));
        assertEquals(Duration.ofMinutes(10), verb.deadline().apply(JSON.readTree("{\"verb\":\"load\",\"args\":{}}")));
    }

    private static void pause(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }
}
