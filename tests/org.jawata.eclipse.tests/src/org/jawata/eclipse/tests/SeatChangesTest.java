package org.jawata.eclipse.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.jawata.eclipse.access.SeatChanges;
import org.jawata.mcp.engine.SeatSettings;
import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.ObjectMapper;

/** Plan Stage 25j: the change a Seats or Workflow page sends is the engine's own change, and one the pages do not make is refused in words. */
public class SeatChangesTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    private static SeatSettings.Change of(String json) throws Exception {
        return SeatChanges.of(JSON.readTree(json));
    }

    @Test
    public void eachChangeAPageSendsIsTheEnginesChange() throws Exception {
        assertEquals(SeatSettings.Change.switched(false), of("{\"setting\":\"enabled\",\"value\":false}"));
        assertEquals(SeatSettings.Change.brain("codex", null), of("{\"setting\":\"brain\",\"brain\":\"codex\",\"model\":null}"));
        assertEquals(SeatSettings.Change.brain("claude-code", "claude-opus-5"), of("{\"setting\":\"brain\",\"brain\":\"claude-code\",\"model\":\"claude-opus-5\"}"));
        assertEquals(SeatSettings.Change.reset(), of("{\"setting\":\"reset\"}"));
        assertEquals(SeatSettings.Change.place("pm", "worker", null), of("{\"setting\":\"workflow\",\"parent\":\"pm\",\"role\":\"worker\",\"escalatesTo\":null}"));
        assertEquals(SeatSettings.Change.place("pm", "worker", "senior-developer"),
            of("{\"setting\":\"workflow\",\"parent\":\"pm\",\"role\":\"worker\",\"escalatesTo\":\"senior-developer\"}"));
        assertEquals(SeatSettings.Change.defaultPlace(), of("{\"setting\":\"workflowDefault\"}"));
    }

    @Test
    public void aChangeThePagesDoNotMakeIsRefusedInWords() {
        IllegalArgumentException clients = assertThrows(IllegalArgumentException.class, () -> of("{\"setting\":\"clients\",\"value\":[]}"));
        assertEquals("clients is not a change these pages make.", clients.getMessage());
        assertEquals("A switch is true or false.",
            assertThrows(IllegalArgumentException.class, () -> of("{\"setting\":\"enabled\",\"value\":\"no\"}")).getMessage());
    }
}
