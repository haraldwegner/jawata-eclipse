package org.jawata.eclipse.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

/**
 * Sprint 28k, Stage 25r, D23 item 2: the project page's import wizard lists the sprints of the plans folder and imports one, read
 * and clicked on the page itself in a real window against jawata's own agent.
 */
@ExtendWith(ChatPlacementSetup.class)
public class ProjectPageImportTest {

    private ProjectPageHarness harness;

    @AfterEach
    public void closeTheHarness() throws Exception {
        if (harness != null) {
            harness.close();
        }
    }

    @Test
    public void theImportWizardListsTheSprintsOfTheFixturePlansFolderAndImportsOne() throws Exception {
        Path plans = ProjectPageHarness.PlansFixture.create();
        harness = ProjectPageHarness.open(plans);
        harness.awaitElement("[data-role=header-line]");

        assertEquals(List.of("29a", "29b"), harness.foundSprintNames(),
            "the page lists exactly the two found sprints; plans folder answer: " + harness.plansFolderAnswer() + "; header-line: "
                + harness.text("[data-role=header-line]") + "; empty-start: " + harness.text("[data-role=empty-start]"));

        harness.clickInFoundSprint("29a", "import-sprint");
        harness.click("[data-role=question] [data-role=confirm-question]");
        harness.awaitElement("section[data-role=sprint][data-sprint=\"29a\"]");

        assertEquals(List.of("29b"), harness.foundSprintNames(), "the imported sprint leaves the found list, the other stays");
        assertEquals("Not in the record yet (1)", harness.text("[data-role=not-in-record] > summary"),
            "the summary counts the one sprint not in the record yet");
    }
}
