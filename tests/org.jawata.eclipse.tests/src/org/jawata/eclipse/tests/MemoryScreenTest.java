package org.jawata.eclipse.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Optional;

import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.IViewPart;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.PartInitException;
import org.eclipse.ui.PlatformUI;
import org.jawata.eclipse.access.EngineCalls;
import org.jawata.eclipse.host.EngineStartup;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Plan Stage 25h (Amendment 3): the view jawata Memory, on the page the plug-in ships and the engine inside this Eclipse, whose store is kept in
 * memory for the tests (the test pom), so nothing here reaches the machine's real store.
 */
public class MemoryScreenTest {

    private static final String VIEW = "org.jawata.eclipse.screens.memory";
    private static final ObjectMapper JSON = new ObjectMapper();

    private IViewPart view;

    private static IWorkbenchPage page() {
        return PlatformUI.getWorkbench().getWorkbenchWindows()[0].getActivePage();
    }

    private static long entries() throws Exception {
        return JSON.readTree(EngineCalls.call("experience", "{\"kind\":\"stats\"}")).path("data").path("total").asLong();
    }

    private static Optional<Browser> browser() {
        return UiThread.call(() -> {
            Deque<Control> toVisit = new ArrayDeque<>();
            toVisit.add(PlatformUI.getWorkbench().getWorkbenchWindows()[0].getShell());
            while (!toVisit.isEmpty()) {
                Control control = toVisit.pop();
                if (control instanceof Browser found && found.getUrl().contains("#memory")) {
                    return Optional.of(found);
                }
                if (control instanceof Composite composite) {
                    toVisit.addAll(List.of(composite.getChildren()));
                }
            }
            return Optional.empty();
        });
    }

    private static String script(Browser browser, String body) {
        return UiThread.call(() -> String.valueOf(browser.evaluate(body)));
    }

    private static String text(Browser browser) {
        return script(browser, "return document.body ? document.body.textContent : ''");
    }

    private static void press(Browser browser, String words) {
        script(browser, "const b = [...document.querySelectorAll('button')].find(one => one.textContent === '" + words + "'); b.click(); return 1");
    }

    private static Browser shown() throws InterruptedException {
        return Await.found("the screen to show the store", () -> browser().filter(found -> text(found).contains("What the store holds")));
    }

    /** The question dialog open in the workbench with these words in it, as the person would see it. */
    private static Optional<Shell> question(String words) {
        return UiThread.call(() -> {
            for (Shell shell : PlatformUI.getWorkbench().getDisplay().getShells()) {
                if (shell.isVisible() && "jawata Memory".equals(shell.getText()) && says(shell, words)) {
                    return Optional.of(shell);
                }
            }
            return Optional.empty();
        });
    }

    private static boolean says(Composite composite, String words) {
        for (Control child : composite.getChildren()) {
            if (child instanceof Label label && label.getText().contains(words)) {
                return true;
            }
            if (child instanceof Composite inner && says(inner, words)) {
                return true;
            }
        }
        return false;
    }

    @BeforeEach
    void open() throws Exception {
        Await.found("the workbench started the engine", EngineStartup::running);
        view = UiThread.call(() -> {
            try {
                return page().showView(VIEW);
            } catch (PartInitException failed) {
                throw new IllegalStateException(failed);
            }
        });
    }

    @AfterEach
    void close() {
        UiThread.call(() -> {
            page().hideView(view);
            return null;
        });
    }

    @Test
    public void theShippedPageShowsTheStoreThisEclipseOpens() throws Exception {
        String shown = text(shown());

        assertTrue(shown.contains(entries() + " entries"), "the count is the engine's: " + shown);
        assertTrue(shown.contains("held in memory only"), "the test Eclipse's store is the in-memory one, and the page says so: " + shown);
        assertTrue(shown.contains("No action run yet"), shown);
    }

    @Test
    public void focusingTheViewShowsWhatTheStoreHoldsNow() throws Exception {
        Browser browser = shown();
        // an entry written by someone else while the page is open, which the page cannot know of until it reads again
        String written = EngineCalls.call("experience", "{\"kind\":\"record\",\"type\":\"domain_fact\",\"summary\":\"The Memory view reads the store again when it is focused, so a count changed elsewhere is shown without pressing Reload status.\"}");
        assertTrue(JSON.readTree(written).path("success").asBoolean(), written);
        long now = entries();

        UiThread.call(() -> {
            try {
                page().activate(page().showView("org.eclipse.ui.views.ProblemView"));
                page().activate(view);
                return null;
            } catch (PartInitException failed) {
                throw new IllegalStateException(failed);
            }
        });

        Await.found("the page to show the new count", () -> text(browser).contains(now + " entries") ? Optional.of(true) : Optional.empty());
    }

    @Test
    public void aCandidatePromotedOnThePageIsAcceptedInTheEngine() throws Exception {
        // no quote mark in it: the summary is put into a script the page runs
        String summary = "The round trip test of the Memory view promotes this entry, written " + System.nanoTime() + ", from the page.";
        String written = EngineCalls.call("experience", "{\"kind\":\"record\",\"type\":\"domain_fact\",\"summary\":\"" + summary + "\"}");
        assertTrue(JSON.readTree(written).path("success").asBoolean(), written);
        assertEquals("candidate", statusOf(summary), "the entry starts unvouched");
        Browser browser = shown();
        press(browser, "Curation…");
        // the entry the engine holds is listed by the page, which a host that answered nothing could not do
        Await.found("the page to list the entry", () -> text(browser).contains(summary) ? Optional.of(true) : Optional.empty());

        script(browser, "const row = [...document.querySelectorAll('li')].find(li => li.textContent.includes('" + summary + "'));"
            + " [...row.querySelectorAll('button')].find(b => b.textContent === 'Promote').click(); return 1");

        Await.found("the engine to hold the entry as accepted", () -> {
            try {
                return "accepted".equals(statusOf(summary)) ? Optional.of(true) : Optional.empty();
            } catch (Exception unreadable) {
                return Optional.empty();
            }
        });
        Await.found("the page to say what it did", () -> text(browser).contains("Promoted to accepted.") ? Optional.of(true) : Optional.empty());
    }

    /** The status the engine's own list gives the entry with this summary, or empty text when it lists none. */
    private static String statusOf(String summary) throws Exception {
        for (com.fasterxml.jackson.databind.JsonNode entry : JSON.readTree(EngineCalls.call("experience", "{\"kind\":\"list\",\"limit\":200}")).path("data").path("entries")) {
            if (summary.equals(entry.path("summary").asText())) {
                return entry.path("status").asText();
            }
        }
        return "";
    }

    @Test
    public void aWipeAsksInAnEclipseDialogAndNoChangesNothing() throws Exception {
        Browser browser = shown();
        long before = entries();
        press(browser, "Wipe…");

        Shell asked = Await.found("Eclipse to ask before the wipe", () -> question("wipe removes EVERY entry from this store."));
        UiThread.call(() -> {
            asked.close();
            return null;
        });

        Await.found("the page to say nothing changed", () -> text(browser).contains("Cancelled: nothing was changed.") ? Optional.of(true) : Optional.empty());
        assertEquals(before, entries(), "the store holds what it held");
    }

    @Test
    public void theAgentsRouteAndTheWorkbenchAnswerWhileALoadRuns() throws Exception {
        Browser browser = shown();
        // the chat's agent reaches the engine over its MCP endpoint, and what it asks most is a recall of the store the Load is writing
        var at = Await.found("the listener came up", () -> EngineStartup.running().flatMap(engine -> engine.endpoint().reached()));
        McpClient agent = McpClient.connect(at.url());
        // each probe has a time limit: a Load run inside the page's call holds the interface thread, and a probe without one would
        // wait with it instead of failing (the planted break of C25h hung for 43 minutes)
        long pressed = System.nanoTime();
        java.util.concurrent.CompletableFuture.runAsync(() -> press(browser, "Load")).get(1, java.util.concurrent.TimeUnit.SECONDS);
        long pressMillis = (System.nanoTime() - pressed) / 1_000_000;

        int answeredWhileRunning = 0;
        long slowest = 0;
        long giveUp = System.nanoTime() + java.util.concurrent.TimeUnit.MINUTES.toNanos(5);
        while (java.util.concurrent.CompletableFuture.supplyAsync(() -> text(browser)).get(2, java.util.concurrent.TimeUnit.SECONDS).contains("running “load”…")
            && System.nanoTime() < giveUp) {
            long started = System.nanoTime();
            java.util.concurrent.CompletableFuture.runAsync(() -> UiThread.call(() -> null)).get(2, java.util.concurrent.TimeUnit.SECONDS);
            com.fasterxml.jackson.databind.JsonNode recalled = agent.call("experience",
                "{\"kind\":\"recall\",\"lane\":\"experience\",\"symptom\":\"the memory view load test\",\"budget_ms\":10000}");
            slowest = Math.max(slowest, (System.nanoTime() - started) / 1_000_000);
            assertTrue(!McpClient.failed(recalled), "the agent's recall was answered: " + McpClient.text(recalled));
            answeredWhileRunning++;
        }

        assertTrue(pressMillis < 1000, "pressing Load returned at once, the Load is not run inside the page's call: " + pressMillis + " ms");
        assertTrue(answeredWhileRunning > 0, "the Load was still running when the agent's route and the workbench were asked");
        assertTrue(slowest < 2000, "neither waited on the Load: the slowest answer took " + slowest + " ms");
        Await.found("the Load to say what it did", () -> text(browser).contains("Status of “load”") && !text(browser).contains("running") ? Optional.of(true) : Optional.empty());
    }
}
