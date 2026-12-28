package org.jawata.eclipse.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

/**
 * Sprint 28k, Stage 25r, part P1 item 4: the project page's header line and its empty page, read in a real window against jawata's
 * own agent. The texts are the page's own (ProjectView.tsx, headerLine and the empty page), not the spec's words.
 */
@ExtendWith(ChatPlacementSetup.class)
public class ProjectPageHeaderTest {

    private ProjectPageHarness harness;

    @AfterEach
    public void closeTheHarness() throws Exception {
        if (harness != null) {
            harness.close();
        }
    }

    @Test
    public void theEmptyPageShowsItsTextAndButtons() throws Exception {
        Path plans = createPlans("{\"format\":2,\"sprints\":[]}\n");
        harness = ProjectPageHarness.open(plans);
        harness.awaitElement("[data-role=header-line]");
        harness.awaitElement("[data-role=empty-start]");

        assertEquals("", harness.text("[data-role=header-line]"), "a valid record with no sprint has an empty header line");
        assertTrue(harness.text("[data-role=empty-start]").startsWith("This workspace has no project plan yet."),
            "the empty page says there is no project plan yet; it shows: " + harness.text("[data-role=empty-start]"));
        assertEquals(1, harness.count("[data-role=empty-start] [data-role=set-up-project]"), "the set-up button is on the empty page");
        assertEquals(0, harness.count("[data-role=empty-start] [data-role=import-existing]"), "the empty page holds no import button (ruling 16)");
        assertEquals(1, harness.count("[data-role=empty-start] [data-role=new-startup-document]"),
            "the new start-up document button is on the empty page");
    }

    /** A plans folder holding one project-control.json with the given text. */
    private static Path createPlans(String recordText) throws IOException {
        Path root = Files.createTempDirectory(Path.of(System.getProperty("java.io.tmpdir")), "jawata-project-page-");
        Files.writeString(root.resolve("project-control.json"), recordText);
        return root;
    }
}
