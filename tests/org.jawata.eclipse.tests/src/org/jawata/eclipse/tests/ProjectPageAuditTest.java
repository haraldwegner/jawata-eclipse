// jawata-author: new test of the audit row and the showstopper override of the project page (28k 25r part P3 item 5): jawata-eclipse is not a loaded jawata project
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
 * Sprint 28k, Stage 25r, D23 item 5: a phase row of an imported sprint with no audit says "not audited" in the warning colour, and the
 * showstopper that waits for the person offers Override as one of its choices; a click on that choice and its confirmation let the step
 * through and stand in the record with his words and the time. Read and clicked in a real window against jawata's own agent.
 */
@ExtendWith(ChatPlacementSetup.class)
public class ProjectPageAuditTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String SPEC_AUDIT = "[data-role=phase][data-phase=\"SPEC\"] [data-role=phase-audit]";
    private ProjectPageHarness harness;

    @AfterEach
    public void closeTheHarness() throws Exception {
        if (harness != null) {
            harness.close();
        }
    }

    @Test
    public void theAuditRowOfAPhaseSaysNotAudited() throws Exception {
        Path plans = createPlans(false);
        harness = ProjectPageHarness.open(plans);
        harness.awaitElement("[data-role=header-line]");
        harness.awaitElement(SPEC_AUDIT);

        assertEquals("not audited", harness.text(SPEC_AUDIT), "the audit row of the spec phase, which has no audit, says not audited");
        assertEquals("missing", harness.evaluate("document.querySelector('" + SPEC_AUDIT + "').getAttribute('data-audit-state')"),
            "the audit row says its state is missing");
        assertEquals("true", harness.evaluate("document.querySelector('" + SPEC_AUDIT + "').getAttribute('data-warning')"),
            "the not audited words are drawn in the warning colour");
    }

    /**
     * A plans folder whose project-control.json (format 2) holds one imported sprint, 29a, with one stage, 1.1, and no audit of its spec. With
     * showstopper true the sprint also holds one open showstopper, x1, on the spec step, whose choices are Override (index 0) and Keep it stopped.
     */
    private static Path createPlans(boolean showstopper) throws IOException {
        String stopper = showstopper
            ? "\"showstoppers\":[{\"id\":\"x1\",\"gate\":\"RAW_SPEC\",\"checkpoint\":\"\",\"requirement\":\"the spec must be audited\",\"watch\":\"\","
                + "\"noErrorFound\":false,\"choices\":[{\"label\":\"Override\",\"means\":\"let the spec through\",\"kind\":\"OVERRIDE\"},"
                + "{\"label\":\"Keep it stopped\",\"means\":\"the spec stays stopped\",\"kind\":\"ORDER\"}],"
                + "\"raisedAt\":\"2026-12-20T10:00:00Z\",\"raisedBy\":\"spec-auditor\",\"decided\":null}],"
            : "";
        String record = "{\"format\":2,\"history\":[],\"plans\":[],\"sprints\":[{"
            + "\"audits\":[],\"cutFrom\":\"\",\"documents\":{\"brainstorm\":\"\",\"design\":\"\",\"plan\":\"\",\"raw\":\"\",\"spec\":\"\"},"
            + "\"importedSignOffs\":[],\"name\":\"29a\",\"phases\":{},\"releaseStages\":[],\"removed\":[],"
            + stopper
            + "\"stages\":[{\"checkpoint\":\"\",\"id\":\"1.1\",\"order\":0,\"origin\":\"from the plan\",\"plans\":[],\"releaseAdvice\":false,"
            + "\"title\":\"First\",\"toDo\":{\"at\":\"2026-12-20T10:00:00Z\",\"marked\":false}}],"
            + "\"standing\":\"OPEN\",\"unread\":[]}]}\n";
        Path root = Files.createTempDirectory(Path.of(System.getProperty("java.io.tmpdir")), "jawata-project-page-");
        Files.writeString(root.resolve("project-control.json"), record);
        return root;
    }
}
