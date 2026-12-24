// jawata-author: new test of the mark box of the project page (28k 25r part P2 item 6): jawata-eclipse is not a loaded jawata project
package org.jawata.eclipse.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Sprint 28k, Stage 25r, D23 item 6: a mark set in Eclipse reaches the engine as its channel. A click on the mark box of a stage row of an
 * imported sprint marks the stage on the page and in the engine's record, project-control.json in the plans folder; a second click takes the
 * mark off again. Read and clicked in a real window against jawata's own agent.
 */
@ExtendWith(ChatPlacementSetup.class)
public class ProjectPageMarkTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String STAGE_MARK = "section[data-role=sprint][data-sprint=\"29a\"] [data-role=stage-row][data-stage-id=\"1.1\"] [data-role=mark]";

    private ProjectPageHarness harness;

    @AfterEach
    public void closeTheHarness() throws Exception {
        if (harness != null) {
            harness.close();
        }
    }

    @Test
    public void aClickOnTheStageMarkBoxMarksTheStageInThePageAndTheRecordAndASecondClickTakesItOff() throws Exception {
        Path plans = createPlans();
        harness = ProjectPageHarness.open(plans);
        harness.awaitElement("[data-role=header-line]");
        harness.awaitElement(STAGE_MARK);
        assertEquals(false, harness.evaluate("document.querySelector('" + STAGE_MARK + "').checked"), "the stage starts unmarked");

        harness.click(STAGE_MARK);
        awaitPageChecked(true);
        awaitRecordMark(plans, true);
        assertEquals(true, harness.evaluate("document.querySelector('" + STAGE_MARK + "').checked"), "the page shows the stage marked");
        assertTrue(recordMark(plans), "the engine's record holds the mark of stage 1.1 of sprint 29a");

        harness.click(STAGE_MARK);
        awaitPageChecked(false);
        awaitRecordMark(plans, false);
        assertEquals(false, harness.evaluate("document.querySelector('" + STAGE_MARK + "').checked"), "the page shows the stage unmarked again");
        assertTrue(!recordMark(plans), "after the second click the engine's record no longer holds the mark");
    }

    private void awaitPageChecked(boolean expected) throws InterruptedException {
        long deadline = System.currentTimeMillis() + 60_000L;
        while (!Boolean.valueOf(expected).equals(harness.evaluate("document.querySelector('" + STAGE_MARK + "').checked"))) {
            if (System.currentTimeMillis() >= deadline) {
                throw new AssertionError("within sixty seconds: the page to show the stage mark " + expected);
            }
            Thread.sleep(200);
        }
    }

    private void awaitRecordMark(Path plans, boolean expected) throws Exception {
        long deadline = System.currentTimeMillis() + 60_000L;
        while (recordMark(plans) != expected) {
            if (System.currentTimeMillis() >= deadline) {
                throw new AssertionError("within sixty seconds: the record to hold the mark " + expected);
            }
            Thread.sleep(200);
        }
    }

    /** The mark of stage 1.1 of sprint 29a in the record file of the plans folder. */
    private static boolean recordMark(Path plans) throws IOException {
        JsonNode record = JSON.readTree(Files.readString(plans.resolve("project-control.json")));
        for (JsonNode sprint : record.get("sprints")) {
            if ("29a".equals(sprint.get("name").asText())) {
                for (JsonNode stage : sprint.get("stages")) {
                    if ("1.1".equals(stage.get("id").asText())) {
                        return stage.get("toDo").get("marked").asBoolean();
                    }
                }
            }
        }
        return false;
    }

    /** A plans folder whose project-control.json (format 2) holds one imported sprint, 29a, with one stage, 1.1, not marked. */
    private static Path createPlans() throws IOException {
        String record = "{\"format\":2,\"history\":[],\"plans\":[],\"sprints\":[{"
            + "\"audits\":[],\"cutFrom\":\"\",\"documents\":{\"brainstorm\":\"\",\"design\":\"\",\"plan\":\"\",\"raw\":\"\",\"spec\":\"\"},"
            + "\"importedSignOffs\":[],\"name\":\"29a\",\"phases\":{},\"releaseStages\":[],\"removed\":[],"
            + "\"stages\":[{\"checkpoint\":\"\",\"id\":\"1.1\",\"order\":0,\"origin\":\"from the plan\",\"plans\":[],\"releaseAdvice\":false,"
            + "\"title\":\"First\",\"toDo\":{\"at\":\"2026-12-20T10:00:00Z\",\"marked\":false}}],"
            + "\"standing\":\"OPEN\",\"unread\":[]}]}\n";
        Path root = Files.createTempDirectory(Path.of(System.getProperty("java.io.tmpdir")), "jawata-project-page-");
        Files.writeString(root.resolve("project-control.json"), record);
        return root;
    }
}
