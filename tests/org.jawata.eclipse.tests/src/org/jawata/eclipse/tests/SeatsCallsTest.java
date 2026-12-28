package org.jawata.eclipse.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import org.jawata.eclipse.access.SeatDoor;
import org.jawata.eclipse.screens.ScreenCalls;
import org.jawata.eclipse.screens.SeatsCalls;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Plan Stage 25j: the Seats and Workflow pages' calls on a stand-in door. A page holds only the settings it writes, a change is held only once
 * the engine would take it, and the change reaches the door as the page sent it; nothing is written.
 */
public class SeatsCallsTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    /** What the stand-in was asked, as held settings and the change sent. */
    private final List<String> edits = new CopyOnWriteArrayList<>();
    private final BlockingQueue<String> delivered = new LinkedBlockingQueue<>();
    private volatile String refusal = "";

    /** A door whose stored settings are pm off and a brain for developer, and whose edit gives back what a test sets. */
    private final SeatDoor door = new SeatDoor() {
        @Override
        public Map<String, String> stored(List<String> keys) {
            Map<String, String> all = Map.of(OFF, "pm", BRAINS, "developer=codex", WORKFLOW, "developer=pm,worker");
            return keys.stream().collect(java.util.stream.Collectors.toMap(key -> key, all::get));
        }

        @Override
        public void store(Map<String, String> held) {
            throw new AssertionError("nothing is written by the calls");
        }

        @Override
        public String seats(Map<String, String> held) {
            return "{\"seats\":[],\"errors\":[],\"refusals\":[],\"shown\":" + JSON.valueToTree(held) + "}";
        }

        @Override
        public String workflow(Map<String, String> held) {
            return "{\"rows\":[],\"errors\":[],\"refusals\":[],\"shown\":" + JSON.valueToTree(held) + "}";
        }

        @Override
        public Edit edit(Map<String, String> held, String seat, JsonNode change) {
            edits.add(new java.util.TreeMap<>(held) + " " + seat + " " + change);
            return new Edit(Map.of(OFF, "pm,architect", BRAINS, "developer=codex;architect=copilot", WORKFLOW, "architect=pm,reviewer"),
                refusal.isEmpty() ? Optional.empty() : Optional.of(refusal));
        }

        @Override
        public String brains() {
            return "[]";
        }

        @Override
        public String brainConnect(String brain) {
            if (!brain.equals("codex")) {
                throw new IllegalArgumentException("the engine does not know a brain called " + brain);
            }
            return "{\"id\":\"codex\",\"loginCommand\":\"codex login\"}";
        }

        @Override
        public String probe(String brain, String model) {
            return "{\"brain\":\"" + brain + "\",\"ok\":true}";
        }

        @Override
        public String conversationBrains() {
            return "[{\"id\":\"codex\",\"label\":\"Codex\",\"ready\":false,\"install\":\"npm install -g @zed-industries/codex-acp\"}]";
        }

        @Override
        public String conversationModels(String brain) {
            asked.add(brain);
            return "[\"opus\",\"sonnet\"]";
        }
    };

    /** The brains whose models were asked of the door. */
    private final List<String> asked = new CopyOnWriteArrayList<>();

    private ScreenCalls calls;

    @AfterEach
    void stop() {
        if (calls != null) {
            calls.close();
        }
    }

    private JsonNode ask(SeatsCalls seats, String call, String args) throws Exception {
        calls = new ScreenCalls(seats, delivered::add, () -> "{\"theme\":\"light\"}");
        calls.apply("{\"call\":\"" + call + "\",\"ticket\":\"t\",\"args\":" + args + "}");
        String answer = delivered.poll(20, TimeUnit.SECONDS);
        assertTrue(answer != null, "the answer arrived");
        return JSON.readTree(answer);
    }

    @Test
    public void theSeatsPageHoldsOnlyTheSwitchesAndTheBrainsAndKeepsWhatTheEngineTook() throws Exception {
        SeatsCalls seats = new SeatsCalls(door, false);
        assertEquals(Map.of(SeatDoor.OFF, "pm", SeatDoor.BRAINS, "developer=codex"), seats.held(), "it starts from what is stored, its own two only");

        JsonNode off = ask(seats, "seatChange", "{\"seat\":\"architect\",\"change\":{\"setting\":\"enabled\",\"value\":false}}");

        assertTrue(off.path("ok").asBoolean(), off.toString());
        assertEquals(Map.of(SeatDoor.OFF, "pm,architect", SeatDoor.BRAINS, "developer=codex;architect=copilot"), seats.held(),
            "it keeps the engine's values for its own settings, and not the workflow the engine also answered");
        assertEquals("pm,architect", off.path("value").path("shown").path(SeatDoor.OFF).asText(), "the answer is the seats with what is now held");
        assertEquals(List.of("{jawata.seats.brains=developer=codex, jawata.seats.off=pm} architect {\"setting\":\"enabled\",\"value\":false}"), edits,
            "the door was given what the page held and the change as the page sent it");
    }

    @Test
    public void theWorkflowPageHoldsOnlyTheWorkflow() throws Exception {
        SeatsCalls workflow = new SeatsCalls(door, true);
        assertEquals(Map.of(SeatDoor.WORKFLOW, "developer=pm,worker"), workflow.held());

        ask(workflow, "seatChange", "{\"seat\":\"architect\",\"change\":{\"setting\":\"workflow\",\"parent\":\"pm\",\"role\":\"reviewer\"}}");

        assertEquals(Map.of(SeatDoor.WORKFLOW, "architect=pm,reviewer"), workflow.held());
    }

    /** Stage 25m: the conversation brains and a brain's models reach the page as the door answered them; the models only when asked, for that brain. */
    @Test
    public void theConversationBrainsAndABrainsModelsComeFromTheDoorWhenAsked() throws Exception {
        SeatsCalls seats = new SeatsCalls(door, false);

        JsonNode brains = ask(seats, "conversationBrains", "{}");
        assertEquals("npm install -g @zed-industries/codex-acp", brains.path("value").path(0).path("install").asText(), brains.toString());
        assertEquals(List.of(), asked, "reading the brains asked no brain for its models");

        JsonNode models = ask(seats, "conversationModels", "{\"brain\":\"claude-code\"}");
        assertEquals("[\"opus\",\"sonnet\"]", models.path("value").toString(), models.toString());
        assertEquals(List.of("claude-code"), asked, "the models were asked of the brain the page named");
    }

    @Test
    public void aChangeTheEngineRefusesIsNotHeldAndThePageIsGivenTheEnginesWords() throws Exception {
        refusal = "the engine would refuse this tree: developer: it is a reviewer";
        SeatsCalls workflow = new SeatsCalls(door, true);

        JsonNode refused = ask(workflow, "seatChange", "{\"seat\":\"developer\",\"change\":{\"setting\":\"workflow\",\"parent\":\"pm\",\"role\":\"reviewer\"}}");

        assertFalse(refused.path("ok").asBoolean(), refused.toString());
        assertEquals(refusal, refused.path("error").asText());
        assertEquals(Map.of(SeatDoor.WORKFLOW, "developer=pm,worker"), workflow.held(), "nothing was held");
    }

    /** The brain the Seats page connects to is answered from the engine's own list: its id and its login command. */
    @Test
    public void brainConnectAnswersTheBrainTheEngineKnowsWithItsLoginCommand() throws Exception {
        SeatsCalls seats = new SeatsCalls(door, false);

        JsonNode connect = ask(seats, "brainConnect", "{\"brain\":\"codex\"}");

        assertEquals("codex", connect.path("value").path("id").asText(), connect.toString());
        assertEquals("codex login", connect.path("value").path("loginCommand").asText(), connect.toString());
    }

    @Test
    public void brainConnectRefusesABrainTheEngineDoesNotKnow() throws Exception {
        SeatsCalls seats = new SeatsCalls(door, false);

        JsonNode refused = ask(seats, "brainConnect", "{\"brain\":\"nobody\"}");

        assertFalse(refused.path("ok").asBoolean(), refused.toString());
        assertEquals("the engine does not know a brain called nobody", refused.path("error").asText());
    }

    /** Eclipse keeps no saved seat configurations, so saving one is refused in words and holds nothing. */
    @Test
    public void seatConfigSaveIsRefusedInWordsAndHoldsNothing() throws Exception {
        SeatsCalls seats = new SeatsCalls(door, false);
        Map<String, String> before = seats.held();

        JsonNode refused = ask(seats, "seatConfigSave", "{}");

        assertFalse(refused.path("ok").asBoolean(), refused.toString());
        assertEquals("Eclipse keeps no saved seat configurations: the Seats page writes the seats to this workspace's Preferences when you press Apply.",
            refused.path("error").asText());
        assertEquals(before, seats.held(), "nothing was held");
    }

    @Test
    public void seatConfigApplyIsRefusedInWordsAndHoldsNothing() throws Exception {
        SeatsCalls seats = new SeatsCalls(door, false);
        Map<String, String> before = seats.held();

        JsonNode refused = ask(seats, "seatConfigApply", "{}");

        assertFalse(refused.path("ok").asBoolean(), refused.toString());
        assertEquals("Eclipse keeps no saved seat configurations: the Seats page writes the seats to this workspace's Preferences when you press Apply.",
            refused.path("error").asText());
        assertEquals(before, seats.held(), "nothing was held");
    }

    /** Both pages list the three calls, so a page answers them whichever it is. */
    @Test
    public void theThreeSeatConfigCallsAreListedOnTheSeatsPageAndTheWorkflowPage() {
        List<String> three = List.of("brainConnect", "seatConfigSave", "seatConfigApply");

        assertTrue(new SeatsCalls(door, false).calls().keySet().containsAll(three), "the Seats page names all three");
        assertTrue(new SeatsCalls(door, true).calls().keySet().containsAll(three), "the Workflow page names all three");
    }
}
