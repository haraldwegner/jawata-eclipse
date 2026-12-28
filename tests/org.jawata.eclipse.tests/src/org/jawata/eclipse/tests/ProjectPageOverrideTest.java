// jawata-author: new class ProjectPageOverrideTest, the override test split out of ProjectPageAuditTest after the second page open failed (28k 25r part P3 fallback): jawata-eclipse is not a loaded jawata project
package org.jawata.eclipse.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Sprint 28k, Stage 25r, D23 item 5: the waiting showstopper of an imported sprint offers Override as one of its choices; a click on that
 * choice and its confirmation let the step through and stand in the record with his words and the time. One page open in this class, read and
 * clicked in a real window against jawata's own agent.
 */
@ExtendWith(ChatPlacementSetup.class)
public class ProjectPageOverrideTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String SHOWSTOPPER_ROW = "section[data-role=waiting] [data-role=waiting-row][data-kind=\"showstopper\"][data-showstopper=\"x1\"]";
    private static final String OVERRIDE_CHOICE = SHOWSTOPPER_ROW + " [data-role=showstopper-choice][data-choice-index=\"0\"]";
    private static final String CONFIRM = "[data-role=question] [data-role=confirm-question]";

    private ProjectPageHarness harness;

    @AfterEach
    public void closeTheHarness() throws Exception {
        if (harness != null) {
            harness.close();
        }
    }

    @Test
    public void theOverrideOfAShowstopperIsOfferedAsItsChoiceAndStandsInTheRecord() throws Exception {
        Path plans = createPlans("SPEC_PLAN", "phase:alpha");
        harness = ProjectPageHarness.open(plans);
        try {
            harness.awaitElement("[data-role=header-line]");
        } catch (AssertionError missing) {
            throw new AssertionError("the page header line did not appear; plans folder answer: " + harness.plansFolderAnswer()
                + "; page body text: " + harness.evaluate("document.body.innerText"), missing);
        }
        harness.awaitElement(OVERRIDE_CHOICE);

        assertEquals("Override", harness.text(OVERRIDE_CHOICE), "the waiting showstopper offers Override as its first choice");
        assertEquals("showstopper", harness.evaluate("document.querySelector('" + SHOWSTOPPER_ROW + "').getAttribute('data-kind')"),
            "the waiting row is of kind showstopper");

        harness.click(OVERRIDE_CHOICE);
        harness.awaitElement(CONFIRM);
        harness.click(CONFIRM);
        awaitRecordOverride(plans);

        JsonNode override = overrideOf(plans);
        assertEquals("SPEC_PLAN", override.get("gate").asText(), "the record holds the override of the plan step of the phase");
        assertEquals("let the spec through", override.get("words").asText(), "the record holds the words of the choice he took");
        assertTrue(override.get("at").isTextual() && Instant.parse(override.get("at").asText()) != null, "the record holds the time of the override");
        assertEquals(0, showstopperDecidedChoice(plans), "the record holds the showstopper as decided with the Override choice");
    }

    @Test
    public void theOverrideOfASpecStepShowstopperWithNoPhaseIsOfferedAndStandsInTheRecord() throws Exception {
        Path plans = createPlans("RAW_SPEC", "");
        harness = ProjectPageHarness.open(plans);
        try {
            harness.awaitElement("[data-role=header-line]");
        } catch (AssertionError missing) {
            throw new AssertionError("the page header line did not appear; plans folder answer: " + harness.plansFolderAnswer()
                + "; page body text: " + harness.evaluate("document.body.innerText"), missing);
        }
        harness.awaitElement(OVERRIDE_CHOICE);

        assertEquals("Override", harness.text(OVERRIDE_CHOICE), "the waiting showstopper offers Override as its first choice");
        assertEquals("showstopper", harness.evaluate("document.querySelector('" + SHOWSTOPPER_ROW + "').getAttribute('data-kind')"),
            "the waiting row is of kind showstopper");

        harness.click(OVERRIDE_CHOICE);
        harness.awaitElement(CONFIRM);
        harness.click(CONFIRM);
        awaitRecordOverride(plans);

        JsonNode override = overrideOf(plans);
        assertEquals("RAW_SPEC", override.get("gate").asText(), "the record holds the override of the spec step, which has no phase");
        assertEquals("let the spec through", override.get("words").asText(), "the record holds the words of the choice he took");
        assertTrue(override.get("at").isTextual() && Instant.parse(override.get("at").asText()) != null, "the record holds the time of the override");
        assertEquals(0, showstopperDecidedChoice(plans), "the record holds the showstopper as decided with the Override choice");
    }

    private void awaitRecordOverride(Path plans) throws Exception {
        long deadline = System.currentTimeMillis() + 60_000L;
        while (overrideOf(plans) == null) {
            if (System.currentTimeMillis() >= deadline) {
                throw new AssertionError("within sixty seconds: the record to hold the override of the spec step");
            }
            Thread.sleep(200);
        }
    }

    /** The first override of sprint 29a in the record file of the plans folder, or null when there is none. */
    private static JsonNode overrideOf(Path plans) throws IOException {
        JsonNode sprint = sprintOf(plans);
        JsonNode overrides = sprint == null ? null : sprint.get("overrides");
        return overrides == null || overrides.isEmpty() ? null : overrides.get(0);
    }

    /** The choice index the record holds for showstopper x1 of sprint 29a, or -1 when it is not decided. */
    private static int showstopperDecidedChoice(Path plans) throws IOException {
        JsonNode sprint = sprintOf(plans);
        if (sprint == null || sprint.get("showstoppers") == null) {
            return -1;
        }
        for (JsonNode row : sprint.get("showstoppers")) {
            if ("x1".equals(row.get("id").asText()) && row.get("decided") != null && row.get("decided").isObject()) {
                return row.get("decided").get("choice").asInt();
            }
        }
        return -1;
    }

    private static JsonNode sprintOf(Path plans) throws IOException {
        JsonNode record = JSON.readTree(Files.readString(plans.resolve("project-control.json")));
        for (JsonNode sprint : record.get("sprints")) {
            if ("29a".equals(sprint.get("name").asText())) {
                return sprint;
            }
        }
        return null;
    }

    /**
     * A plans folder whose project-control.json (format 2) holds one imported sprint, 29a, with one stage, 1.1, and one open showstopper, x1, on
     * the spec step, whose choices are Override (index 0) and Keep it stopped.
     */
    private static Path createPlans(String gate, String checkpoint) throws IOException {
        String record = "{\"format\":2,\"history\":[],\"plans\":[],\"sprints\":[{"
            + "\"audits\":[],\"cutFrom\":\"\",\"documents\":{\"brainstorm\":\"\",\"design\":\"\",\"plan\":\"\",\"raw\":\"\",\"spec\":\"\"},"
            + "\"importedSignOffs\":[],\"name\":\"29a\",\"phases\":{},\"releaseStages\":[],\"removed\":[],"
            + "\"showstoppers\":[{\"id\":\"x1\",\"gate\":\"" + gate + "\",\"checkpoint\":\"" + checkpoint + "\",\"requirement\":\"the spec must be audited\",\"watch\":\"\","
            + "\"noErrorFound\":false,\"choices\":[{\"label\":\"Override\",\"means\":\"let the spec through\",\"kind\":\"OVERRIDE\"},"
            + "{\"label\":\"Keep it stopped\",\"means\":\"the spec stays stopped\",\"kind\":\"ORDER\"}],"
            + "\"raisedAt\":\"2026-12-20T10:00:00Z\",\"raisedBy\":\"spec-auditor\",\"decided\":null}],"
            + "\"stages\":[{\"checkpoint\":\"\",\"id\":\"1.1\",\"order\":0,\"origin\":\"from the plan\",\"plans\":[],\"releaseAdvice\":false,"
            + "\"title\":\"First\",\"toDo\":{\"at\":\"2026-12-20T10:00:00Z\",\"marked\":false}}],"
            + "\"standing\":\"OPEN\",\"unread\":[]}]}\n";
        Path root = Files.createTempDirectory(Path.of(System.getProperty("java.io.tmpdir")), "jawata-project-page-");
        Files.writeString(root.resolve("project-control.json"), record);
        return root;
    }
}
