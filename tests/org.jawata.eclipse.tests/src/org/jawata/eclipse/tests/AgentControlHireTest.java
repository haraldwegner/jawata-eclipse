// jawata-author: new test of Agent Control (28k 25r part A item 8): a lead and a running hire under it show on the page: jawata-eclipse is not a loaded jawata project
package org.jawata.eclipse.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.PartInitException;
import org.eclipse.ui.PlatformUI;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * Sprint 28k, Stage 25r, D23 item 8: Agent Control shows a running hire under its lead. The Agent Control page is opened as its view, one
 * team event that names a lead and one running hire under it is delivered to the page, and the page's rows are read: the lead's row, and
 * beneath it the hire's row, marked running.
 */
@ExtendWith(ChatPlacementSetup.class)
public class AgentControlHireTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String AGENTS_VIEW = "org.jawata.eclipse.chat.agents";
    private static final String LEAD = "lead-1";
    private static final String HIRE = "hire-1";

    /** The trace: every host message the page receives, with the page's own "N agents working" text; and the page's first mount. */
    private static final String TRACE_INSTALL = "window.__trace = []; window.__lastMessage = Date.now();"
        + " window.__count = function () { var m = /\\d+ agents? working/.exec(document.body.innerText); return m ? m[0] : 'none'; };"
        + " var orig = window.jawataHostDeliver;"
        + " window.jawataHostDeliver = function (text) {"
        + "   var result = orig.apply(this, arguments); var kind = '?'; var type = '?';"
        + "   try { var m = JSON.parse(text); kind = m.kind; type = m.message && m.message.type; } catch (e) { }"
        + "   window.__lastMessage = Date.now();"
        + "   window.__trace.push({t: Date.now(), kind: kind, type: type, count: window.__count()}); return result; };"
        + " var mounted = false; var last = '';"
        + " setInterval(function () {"
        + "   var c = window.__count();"
        + "   if (!mounted && (c !== 'none' || document.querySelector('.hire'))) { mounted = true; window.__trace.push({t: Date.now(), kind: 'PAGE', type: 'chat view first seen mounted', count: c}); }"
        + "   if (c !== last) { last = c; window.__trace.push({t: Date.now(), kind: 'PAGE', type: 'count text changed', count: c}); } }, 50);"
        + " return 'installed';";

    private ProjectPageHarness harness;

    @AfterEach
    public void closeTheHarness() throws Exception {
        try {
            boolean stillOpen = UiThread.call(() -> {
                IWorkbenchPage page = PlatformUI.getWorkbench().getActiveWorkbenchWindow().getActivePage();
                if (page.findViewReference(AGENTS_VIEW) != null) {
                    page.hideView(page.findViewReference(AGENTS_VIEW));
                }
                return page.findViewReference(AGENTS_VIEW) != null;
            });
            assertTrue(!stillOpen, "the Agent Control view is still open after the test");
        } finally {
            if (harness != null) {
                harness.close();
            }
        }
    }

    @Test
    public void aLeadAndItsRunningHireShowOnAgentControl() throws Exception {
        harness = ProjectPageHarness.open(createPlans());
        UiThread.call(() -> {
            try {
                PlatformUI.getWorkbench().getActiveWorkbenchWindow().getActivePage().showView(AGENTS_VIEW);
            } catch (PartInitException failed) {
                throw new AssertionError("Agent Control cannot be shown: " + failed, failed);
            }
            return null;
        });
        Browser agents = Await.found("Agent Control's page to take messages", () -> {
            Browser found = UiThread.call(() -> findAgentsBrowser());
            return Optional.ofNullable(found).filter(b -> "true".equals(run(b, "return String(typeof window.jawataHostDeliver === 'function');")));
        });

        run(agents, TRACE_INSTALL);
        // The page's chat view mounts after the page can take messages and asks the core for a snapshot that replaces its whole state; a
        // frame delivered earlier is dropped or wiped (measured, S9b-C). So wait until the chat view is mounted and no host message has
        // come for two seconds.
        try {
            Await.found("Agent Control's page to settle (chat view mounted, no host message for two seconds)", () -> "true".equals(run(agents,
                "return String(window.__count() !== 'none' && Date.now() - window.__lastMessage >= 2000);"))
                    ? Optional.of(Boolean.TRUE) : Optional.empty());
        } catch (AssertionError failed) {
            throw new AssertionError(failed.getMessage() + "; " + pageAndTrace(agents), failed);
        }

        ObjectNode message = JSON.createObjectNode();
        message.put("type", "teamTruth");
        ArrayNode running = message.putArray("running");
        running.add(hire(LEAD, null, "pm", "Ada", "Plan the work"));
        running.add(hire(HIRE, LEAD, "dev", "Bo", "Write the test"));
        message.putArray("ended");
        ObjectNode envelope = JSON.createObjectNode();
        envelope.put("kind", "view");
        envelope.set("message", message);
        String delivered = JSON.writeValueAsString(JSON.writeValueAsString(envelope));
        run(agents, "window.__trace.push({t: Date.now(), kind: 'TEST', type: 'test delivers its teamTruth frame', count: window.__count()});"
            + " window.jawataHostDeliver(" + delivered + "); return 'sent';");

        try {
            Await.found("the rows of the lead and its hire and the count 2 agents working", () -> "true".equals(run(agents,
            "return String(!!document.querySelector('.hire[data-plan-id=\"" + LEAD + "\"]') && !!document.querySelector('.hire[data-plan-id=\"" + HIRE + "\"]')"
                + " && window.__count() === '2 agents working');"))
                ? Optional.of(Boolean.TRUE) : Optional.empty());
        } catch (AssertionError failed) {
            throw new AssertionError(failed.getMessage() + "; " + pageAndTrace(agents), failed);
        }

        assertTrue("true".equals(run(agents, rowsScript("l >= 0 && h > l"))),
            "the hire's row is beneath the lead's row on Agent Control");
        assertTrue("true".equals(run(agents, rowsScript("rows[l].classList.contains('running')"))),
            "the lead's row is marked running");
        assertEquals("true", run(agents, rowsScript("rows[h].classList.contains('running')")),
            "the hire's row is marked running");
    }

    /** A plans folder holding an empty project record, which the project page harness needs to open. */
    private static Path createPlans() throws IOException {
        Path plans = Files.createTempDirectory("agent-control-plans");
        Files.writeString(plans.resolve("project-control.json"), "{\"format\":2,\"sprints\":[]}");
        return plans;
    }

    private static String rowsScript(String condition) {
        return "var rows = [...document.querySelectorAll('.hire')];"
            + " var l = rows.findIndex(function (e) { return e.getAttribute('data-plan-id') === '" + LEAD + "'; });"
            + " var h = rows.findIndex(function (e) { return e.getAttribute('data-plan-id') === '" + HIRE + "'; });"
            + " return String(" + condition + ");";
    }

    private static ObjectNode hire(String planId, String parent, String seat, String name, String task) {
        ObjectNode node = JSON.createObjectNode();
        node.put("planId", planId);
        if (parent != null) {
            node.put("parentPlanId", parent);
        }
        node.put("seat", seat);
        node.put("name", name);
        node.put("seatCommand", "/" + seat);
        node.put("task", task);
        node.put("brain", "claude");
        node.put("model", "model");
        node.put("state", "running");
        node.put("elapsedMs", 1000);
        node.put("tokens", 0);
        return node;
    }

    /** What a failed wait shows: the page's text and the host messages it received, with times and the count text after each. */
    private static String pageAndTrace(Browser browser) {
        return "the page shows: " + run(browser, "return String(document.body.innerText).slice(0, 800);")
            + "; the trace: " + run(browser, "return JSON.stringify(window.__trace);");
    }

    private static String run(Browser browser, String script) {
        return String.valueOf(UiThread.call(() -> browser.evaluate(script)));
    }

    /** The Browser of the page whose address names its role as Agent Control. */
    private static Browser findAgentsBrowser() {
        for (Shell shell : Display.getDefault().getShells()) {
            Browser found = findIn(shell);
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    private static Browser findIn(Composite parent) {
        for (Control child : parent.getChildren()) {
            if (child instanceof Browser && ((Browser) child).getUrl().contains("role=agents")) {
                return (Browser) child;
            }
            if (child instanceof Composite) {
                Browser found = findIn((Composite) child);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }
}
