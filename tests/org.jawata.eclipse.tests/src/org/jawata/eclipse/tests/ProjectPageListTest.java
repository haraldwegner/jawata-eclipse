package org.jawata.eclipse.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

/**
 * Sprint 28k, Stage 25r, part P1 item 3: a long list of found sprints scrolls inside the project page's view, so its last row can be
 * reached, read in a real window against jawata's own agent.
 */
@ExtendWith(ChatPlacementSetup.class)
public class ProjectPageListTest {

    private ProjectPageHarness harness;

    @AfterEach
    public void closeTheHarness() throws Exception {
        if (harness != null) {
            harness.close();
        }
    }

    @Test
    public void aListLongerThanTheViewScrollsToItsLastRow() throws Exception {
        List<String> names = new ArrayList<>();
        for (int sprint = 1; sprint <= 60; sprint++) {
            names.add(String.format("s%02d", sprint));
        }
        Path plans = createPlans(names);
        harness = ProjectPageHarness.open(plans);
        harness.awaitElement("[data-role=header-line]");
        harness.awaitElement("[data-role=found-sprint]");

        assertEquals(60, harness.foundSprintNames().size(), "the page lists the sixty found sprints");

        harness.evaluate("(function () { const d = document.querySelector('[data-role=not-in-record]'); d.open = true; return true; })()");
        Boolean overflows = (Boolean) harness.evaluate("(function () { const v = document.querySelector('.project-view');"
            + " return v.scrollHeight > v.clientHeight; })()");
        assertTrue(overflows, "the list is taller than the view, so the view scrolls");

        harness.evaluate("(function () { const v = document.querySelector('.project-view'); v.scrollTop = v.scrollHeight; return true; })()");
        Boolean lastInside = (Boolean) harness.evaluate("(function () { const rows = document.querySelectorAll('[data-role=found-sprint]');"
            + " const r = rows[rows.length - 1].getBoundingClientRect(); return r.top >= 0 && r.bottom <= window.innerHeight; })()");
        assertTrue(lastInside, "after scrolling to the end, the last found sprint lies inside the window");

        String pageText = harness.text("body");
        assertTrue(!pageText.contains("plan-"), "the page shows no plan id of the form plan-; it shows: " + pageText);
        assertTrue(!pageText.matches("(?s).*[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}.*"),
            "the page shows no UUID-shaped plan id");
    }

    /** A plans folder whose project-control.json (format 2) lists the given sprints, each a found sprint with no stages. */
    private static Path createPlans(List<String> names) throws IOException {
        StringBuilder json = new StringBuilder("{\"format\":2,\"sprints\":[");
        for (int i = 0; i < names.size(); i++) {
            if (i > 0) {
                json.append(',');
            }
            json.append("{\"name\":\"").append(names.get(i))
                .append("\",\"standing\":\"FOUND\",\"documentSteps\":{},\"phases\":[],\"stages\":[]}");
        }
        json.append("]}\n");
        Path root = Files.createTempDirectory(Path.of(System.getProperty("java.io.tmpdir")), "jawata-project-page-");
        Files.writeString(root.resolve("project-control.json"), json.toString());
        return root;
    }
}
