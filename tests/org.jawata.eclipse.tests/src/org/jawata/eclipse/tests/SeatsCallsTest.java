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

import org.jawata.eclipse.screens.ScreenCalls;
import org.jawata.eclipse.screens.SeatsCalls;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/** Plan Stage 25j: the Seats and Workflow pages' calls on a stand-in door: a change is held only once the engine would take it, and none is written. */
public class SeatsCallsTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    private final List<Map<String, String>> checked = new CopyOnWriteArrayList<>();
    private final BlockingQueue<String> delivered = new LinkedBlockingQueue<>();
    private volatile String refusal = "";

    private final SeatsCalls seats = new SeatsCalls(new SeatsCalls.Door() {
        @Override
        public String seats(Map<String, String> proposed) {
            return "{\"seats\":[],\"errors\":[],\"shown\":" + JSON.valueToTree(proposed) + "}";
        }

        @Override
        public String workflow(Map<String, String> proposed) {
            return "{\"rows\":[],\"errors\":[],\"refusals\":[]}";
        }

        @Override
        public Optional<String> check(Map<String, String> proposed) {
            checked.add(Map.copyOf(proposed));
            return refusal.isEmpty() ? Optional.empty() : Optional.of(refusal);
        }

        @Override
        public String brains() {
            return "[]";
        }

        @Override
        public String probe(String brain, String model) {
            return "{\"brain\":\"" + brain + "\",\"ok\":true}";
        }
    }, Map.of("jawata.seats.off", "pm", "jawata.seats.brains", "", "jawata.seats.workflow", ""), false);
    private final ScreenCalls calls = new ScreenCalls(seats, delivered::add, () -> "{\"theme\":\"light\"}");

    @AfterEach
    void stop() {
        calls.close();
    }

    private JsonNode ask(String call, String args) throws Exception {
        calls.apply("{\"call\":\"" + call + "\",\"ticket\":\"t\",\"args\":" + args + "}");
        String answer = delivered.poll(20, TimeUnit.SECONDS);
        assertTrue(answer != null, "the answer arrived");
        return JSON.readTree(answer);
    }

    @Test
    public void aChangeTheEngineTakesIsHeldAndShownAndAResetTakesItBack() throws Exception {
        JsonNode off = ask("seatChange", "{\"seat\":\"architect\",\"change\":{\"setting\":\"enabled\",\"value\":false}}");
        assertTrue(off.path("ok").asBoolean(), off.toString());
        assertEquals("pm,architect", seats.held().get("jawata.seats.off"), "the stored seat stays off and the new one joins it");
        assertEquals("pm,architect", off.path("value").path("shown").path("jawata.seats.off").asText(), "the answer is the seats with what is held");

        ask("seatChange", "{\"seat\":\"architect\",\"change\":{\"setting\":\"brain\",\"brain\":\"codex\",\"model\":null}}");
        assertEquals("architect=codex", seats.held().get("jawata.seats.brains"));
        ask("seatChange", "{\"seat\":\"architect\",\"change\":{\"setting\":\"reset\"}}");
        assertEquals("pm", seats.held().get("jawata.seats.off"), "Reset takes back the seat's switch");
        assertEquals("", seats.held().get("jawata.seats.brains"), "and its brain");
    }

    @Test
    public void aChangeTheEngineRefusesIsNotHeldAndThePageIsGivenTheEnginesWords() throws Exception {
        refusal = "the engine would refuse this tree: developer: it is a reviewer";
        JsonNode refused = ask("seatChange", "{\"seat\":\"developer\",\"change\":{\"setting\":\"workflow\",\"parent\":\"pm\",\"role\":\"reviewer\",\"escalatesTo\":null}}");

        assertFalse(refused.path("ok").asBoolean(), refused.toString());
        assertEquals(refusal, refused.path("error").asText());
        assertEquals("", seats.held().get("jawata.seats.workflow"), "nothing was held");
        assertEquals("developer=pm,reviewer", checked.get(0).get("jawata.seats.workflow"), "the engine was asked about the change as the page made it");
    }

    @Test
    public void aChangeThesePagesDoNotMakeIsRefusedBeforeTheEngineIsAsked() throws Exception {
        JsonNode refused = ask("seatChange", "{\"seat\":\"architect\",\"change\":{\"setting\":\"clients\",\"value\":[]}}");
        assertFalse(refused.path("ok").asBoolean(), refused.toString());
        assertTrue(refused.path("error").asText().contains("is not a change these pages make"), refused.toString());
        assertTrue(checked.isEmpty(), "the engine was not asked");
    }
}
