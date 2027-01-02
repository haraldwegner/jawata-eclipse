package org.jawata.eclipse.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;

import org.eclipse.core.runtime.preferences.IEclipsePreferences;
import org.eclipse.core.runtime.preferences.InstanceScope;
import org.eclipse.jface.preference.PreferenceDialog;
import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.dialogs.PreferencesUtil;
import org.jawata.eclipse.access.EngineCalls;
import org.jawata.eclipse.host.EclipseEngine;
import org.jawata.eclipse.host.EngineStartup;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Plan Stage 25j: the Seats and Workflow pages of Preferences, on the page the plug-in ships and the engine inside this Eclipse. A change is
 * held until Apply, which writes the workspace's preferences and the engine then uses; Cancel leaves them alone; a tree the engine refuses is
 * refused with the engine's words; Reset takes a seat's preferences back.
 */
public class SeatsPagesTest {

    private static final String SEATS = "org.jawata.eclipse.screens.seats";
    private static final String WORKFLOW = "org.jawata.eclipse.screens.workflow";
    private static final List<String> KEYS = List.of("jawata.seats.off", "jawata.seats.brains", "jawata.seats.workflow", "jawata.agent.hireBrains");

    private IEclipsePreferences preferences;
    private PreferenceDialog dialog;

    @BeforeEach
    public void clean() throws Exception {
        Await.found("the workbench started the engine", EngineStartup::running);
        preferences = InstanceScope.INSTANCE.getNode(EclipseEngine.PLUGIN_ID);
        KEYS.forEach(preferences::remove);
        preferences.flush();
    }

    @AfterEach
    public void closeAndClean() throws Exception {
        if (dialog != null) {
            UiThread.call(() -> {
                if (dialog.getShell() != null && !dialog.getShell().isDisposed()) {
                    dialog.close();
                }
                return null;
            });
        }
        KEYS.forEach(preferences::remove);
        preferences.flush();
    }

    /** Opens Preferences at this page in its own event loop, as it opens for a person, and waits for the screen to show. */
    private Browser open(String pageId, String screen, String shownWhen) throws InterruptedException {
        dialog = UiThread.call(() -> {
            Shell parent = PlatformUI.getWorkbench().getWorkbenchWindows()[0].getShell();
            return PreferencesUtil.createPreferenceDialogOn(parent, pageId, new String[] {pageId}, null);
        });
        Display.getDefault().asyncExec(dialog::open);
        Shell shell = Await.found("the dialog to open", () -> UiThread.call(() -> dialog.getShell() != null && dialog.getShell().isVisible())
            ? Optional.of(dialog.getShell()) : Optional.empty());
        return Await.found("the " + screen + " screen to show", () -> ScreenPageProbe.page(shell, screen).filter(page -> ScreenPageProbe.text(page).contains(shownWhen)));
    }

    private static String rowClass(Browser page, String seat) {
        return ScreenPageProbe.script(page, "const row = [...document.querySelectorAll('.seat-line')].find(line => line.querySelector('.seat-name').textContent.startsWith('"
            + seat + " ')); return row ? row.className : 'none'");
    }

    private static void untick(Browser page, String seat) {
        ScreenPageProbe.script(page, "const row = [...document.querySelectorAll('.seat-line')].find(line => line.querySelector('.seat-name').textContent.startsWith('"
            + seat + " ')); row.querySelector('input[type=checkbox]').click(); return 1");
    }

    private static Optional<Boolean> when(boolean condition) {
        return condition ? Optional.of(true) : Optional.empty();
    }

    /**
     * D17: the Seats block the ux report removes (section 6 item 5: T2, the seat counts) is not on the page, looked for by the studio's own words
     * (jawata-studio v4.6.3, quoted in {@code 28k-CR3-evidence/25l-comparison.md} section 3).
     */
    @Test
    public void theSeatCountsAreNotShown() throws Exception {
        Browser page = open(SEATS, "seats", "architect (/architect)");
        String text = ScreenPageProbe.script(page, "return document.body.textContent + ' ' + [...document.querySelectorAll('[title]')].map(e => e.title).join(' ')");
        for (String studioWords : java.util.List.of("hired by other seats", "you type ·", "narrow engineering role", "Open a row for when")) {
            assertTrue(!text.contains(studioWords), "T2, the seat counts, is not on the page: \"" + studioWords + "\" is");
        }
    }

    @Test
    public void aSwitchWaitsForApplyAndTheEngineThenRefusesTheSeat() throws Exception {
        Browser page = open(SEATS, "seats", "architect (/architect)");
        untick(page, "architect");
        Await.found("the row to show the seat off", () -> when(rowClass(page, "architect").contains("seat-off")));
        assertNull(preferences.get("jawata.seats.off", null), "the change is held by the page, not written before Apply");

        assertTrue(ScreenPageProbe.press(dialog.getShell(), "Apply"), "the page has an Apply button");
        Await.found("Apply to write the preference", () -> when("architect".equals(preferences.get("jawata.seats.off", null))));
        String hire = EngineCalls.call("hire", "{\"hirer\":\"main\",\"seat\":\"architect\",\"brief\":\"Review nothing.\",\"task\":\"reviewing nothing\",\"workingDirectory\":\""
            + System.getProperty("java.io.tmpdir") + "\",\"steps\":[{\"tool\":\"health_check\",\"arguments\":{}}]}");
        assertTrue(hire.contains("switched off"), "the engine refuses the seat the page switched off: " + hire);
    }

    @Test
    public void cancelLeavesThePreferencesAsTheyWere() throws Exception {
        Browser page = open(SEATS, "seats", "architect (/architect)");
        untick(page, "architect");
        Await.found("the row to show the seat off", () -> when(rowClass(page, "architect").contains("seat-off")));

        assertTrue(ScreenPageProbe.press(dialog.getShell(), "Cancel"), "the dialog has a Cancel button");
        Await.found("the dialog to close", () -> when(UiThread.call(() -> dialog.getShell() == null || dialog.getShell().isDisposed())));
        assertNull(preferences.get("jawata.seats.off", null), "Cancel wrote nothing");
    }

    @Test
    public void resetTakesTheSeatsPreferencesBack() throws Exception {
        preferences.put("jawata.seats.off", "architect");
        preferences.flush();
        Browser page = open(SEATS, "seats", "architect (/architect)");
        assertTrue(rowClass(page, "architect").contains("seat-off"), "the stored switch is shown");

        ScreenPageProbe.script(page, "const row = [...document.querySelectorAll('.seat-line')].find(line => line.querySelector('.seat-name').textContent.startsWith('architect '));"
            + " row.querySelector('details').open = true; [...row.querySelectorAll('button')].find(b => b.textContent === 'Reset to shipped').click(); return 1");
        Await.found("the row to show the seat on again", () -> when(!rowClass(page, "architect").contains("seat-off")));
        assertTrue(ScreenPageProbe.press(dialog.getShell(), "Apply"), "the page has an Apply button");
        Await.found("Apply to take the preference back", () -> when(preferences.get("jawata.seats.off", "").isEmpty()));
    }

    @Test
    public void aTreeTheEngineRefusesIsRefusedWithTheEnginesWordsAndNothingIsHeld() throws Exception {
        Browser page = open(WORKFLOW, "workflow", "developer");
        ScreenPageProbe.script(page, "[...document.querySelectorAll('button')].find(b => b.textContent === 'Locked').click(); return 1");
        Await.found("the chart to unlock", () -> when(ScreenPageProbe.text(page).contains("Unlocked")));
        // developer changes code, so making it a reviewer breaks a rule of the tree
        ScreenPageProbe.script(page, "const box = [...document.querySelectorAll('.wf-box')].find(b => b.querySelector('.wf-name').textContent === 'developer');"
            + " box.querySelector('.wf-role').click(); return 1");
        Await.found("the engine's refusal on the page", () -> when(ScreenPageProbe.text(page).contains("only a worker may")));

        assertTrue(ScreenPageProbe.press(dialog.getShell(), "Apply"), "the page has an Apply button");
        assertEquals("", preferences.get("jawata.seats.workflow", ""), "a refused change is not held, so Apply writes no workflow");
    }

    /** How much of the page's width the person sees: the narrowest client area between the page and its window, a scroller's included. */
    private static int shownWidth(Browser page) {
        return UiThread.call(() -> {
            int shown = page.getSize().x;
            for (org.eclipse.swt.widgets.Composite above = page.getParent(); above != null; above = above instanceof Shell ? null : above.getParent()) {
                shown = Math.min(shown, above.getClientArea().width);
            }
            return shown;
        });
    }

    @Test
    public void theWorkflowPageWidensTheDialogUntilTheChartIsShownWhole() throws Exception {
        // as a person gets there: Preferences sized for the page it opened on, then Workflow chosen in its tree (C25c measured this case)
        dialog = UiThread.call(() -> PreferencesUtil.createPreferenceDialogOn(PlatformUI.getWorkbench().getWorkbenchWindows()[0].getShell(), SEATS,
            new String[] {SEATS, WORKFLOW}, null));
        Display.getDefault().asyncExec(dialog::open);
        Shell shell = Await.found("the dialog to open", () -> UiThread.call(() -> dialog.getShell() != null && dialog.getShell().isVisible())
            ? Optional.of(dialog.getShell()) : Optional.empty());
        Await.found("the seats screen to show", () -> ScreenPageProbe.page(shell, "seats"));
        UiThread.call(() -> {
            // the test workbench's display opens the dialog wider than a person's Eclipse does; C25c measured 749 there, so start from that
            shell.setSize(749, shell.getSize().y);
            shell.layout(true, true);
            for (Object node : dialog.getPreferenceManager().getElements(org.eclipse.jface.preference.PreferenceManager.PRE_ORDER)) {
                if (WORKFLOW.equals(((org.eclipse.jface.preference.IPreferenceNode) node).getId())) {
                    dialog.getTreeViewer().setSelection(new org.eclipse.jface.viewers.StructuredSelection(node), true);
                }
            }
            return null;
        });
        Browser page = Await.found("the workflow screen to show", () -> ScreenPageProbe.page(shell, "workflow")
            .filter(found -> ScreenPageProbe.text(found).contains("developer")));
        int shown = shownWidth(page);
        assertTrue(shown >= 791, "the chart needs 791 points across and the person sees " + shown + " of them");
    }

    /** Sends a change to the host as the page itself does when the person makes it, without the page's own test run through a brain. */
    private static void send(Browser page, String seat, String change) {
        ScreenPageProbe.script(page, "jawataHostCall(JSON.stringify({call: 'seatChange', ticket: 'test', args: {seat: '" + seat + "', change: " + change
            + "}})); return 1");
    }

    /** Presses Apply until the preference holds the value: the change is answered off the interface thread, so the first press may come early. */
    private void applyUntil(String key, String value) throws InterruptedException {
        Await.found("Apply to write " + key + "=" + value, () -> {
            ScreenPageProbe.press(dialog.getShell(), "Apply");
            return when(value.equals(preferences.get(key, null)));
        });
    }

    @Test
    public void aBrainAppliedOnThePageIsTheOneTheEngineGivesTheSeat() throws Exception {
        Browser page = open(SEATS, "seats", "architect (/architect)");
        send(page, "architect", "{setting: 'brain', brain: 'codex', model: null}");
        applyUntil("jawata.seats.brains", "architect=codex");

        EclipseEngine engine = EngineStartup.running().orElseThrow();
        String brain = engine.engine().orElseThrow().api().seats().seats().seats().stream().filter(seat -> seat.name().equals("architect"))
            .map(org.jawata.mcp.engine.SeatSettings.Seat::brain).findFirst().orElseThrow();
        assertEquals("codex", brain, "the engine gives the seat the brain the page applied");
    }

    /**
     * Stage 25m (28h D56 (f)): main's Brain list offers the models its brain's own session offers, read by the engine from that brain's adapter
     * when the person opens main's row and not before. The adapter is the engine's stand-in ACP agent, so no paid program starts.
     */
    @Test
    public void aConversationBrainsModelsAreTheOnesItsOwnSessionOffersAskedWhenItsRowOpens() throws Exception {
        java.nio.file.Path agentDir = java.nio.file.Files.createTempDirectory("jawata-seats-models-");
        try {
            try (java.io.InputStream in = SeatsPagesTest.class.getResourceAsStream("/test-resources/acp/FakeAcpAgent.java.txt")) {
                assertTrue(in != null, "the stand-in agent is in the engine's contracts jar");
                java.nio.file.Files.write(agentDir.resolve("FakeAcpAgent.java"), in.readAllBytes());
            }
            com.fasterxml.jackson.databind.node.ObjectNode registry = new com.fasterxml.jackson.databind.ObjectMapper().createObjectNode();
            com.fasterxml.jackson.databind.node.ObjectNode claude = registry.putObject("claude-code");
            claude.putArray("command").add(java.nio.file.Path.of(System.getProperty("java.home"), "bin", "java").toString())
                .add(agentDir.resolve("FakeAcpAgent.java").toString());
            claude.putObject("env").put("FAKE_ACP_STATE", agentDir.toString()).put("FAKE_ACP_MODELS", "default=Default,opus=Opus Stand-in,sonnet=Sonnet Stand-in");
            preferences.put("jawata.agent.hireBrains", registry.toString());
            preferences.flush();

            Browser page = open(SEATS, "seats", "architect (/architect)");
            String options = "const row = [...document.querySelectorAll('.seat-line')].find(line => line.querySelector('.seat-name').textContent.startsWith('main'));"
                + " const list = row && row.querySelector('select'); return list ? [...list.options].map(o => o.textContent).join('|') : 'none'";
            String before = Await.found("main's brain list", () -> Optional.of(ScreenPageProbe.script(page, options)).filter(text -> !text.equals("none")));
            assertTrue(!before.contains("Stand-in"), "no model is listed before the list is opened: " + before);

            // the person opens main's row, as they would to look at its brain: the models are asked then, before the list is clicked
            ScreenPageProbe.script(page, "const row = [...document.querySelectorAll('.seat-line')].find(line => line.querySelector('.seat-name').textContent.startsWith('main'));"
                + " row.querySelector('details').open = true; row.closest('section').scrollIntoView(); return 1");
            String after = Await.found("the models of main's brain", () -> Optional.of(ScreenPageProbe.script(page, options)).filter(text -> text.contains("Sonnet Stand-in")));
            // each entry may end in the brain's login note, e.g. " (connection not checkable)" on a machine without Claude Code; the models are what is asked here
            java.util.List<String> entries = java.util.Arrays.stream(after.split("\\|")).map(entry -> entry.replaceFirst(" \\((not connected|connection not checkable)\\)$", "")).toList();
            assertTrue(entries.stream().anyMatch(entry -> entry.endsWith("— its default model")) && entries.stream().anyMatch(entry -> entry.endsWith("— Opus Stand-in"))
                && entries.stream().noneMatch(entry -> entry.endsWith("— Default")),
                "the brain's own default first, then each model its session offers, less the default's own entry: " + after);

            // and a picture of main's row opened, as the page shows it, for the ux look; the dialog's width is what the page made it
            System.out.println("SEATS-DIALOG-WIDTH " + UiThread.call(() -> dialog.getShell().getSize().x));
            Thread.sleep(500);
            UxPicture.picture("seats-conversation-brains.png");
        } finally {
            preferences.remove("jawata.agent.hireBrains");
            preferences.flush();
            try (java.util.stream.Stream<java.nio.file.Path> walk = java.nio.file.Files.walk(agentDir)) {
                walk.sorted(java.util.Comparator.reverseOrder()).forEach(path -> path.toFile().delete());
            }
        }
    }

    @Test
    public void theDoorAnswersWhatThePagesNeedFromTheEngineItself() throws Exception {
        com.fasterxml.jackson.databind.JsonNode seats = new com.fasterxml.jackson.databind.ObjectMapper().readTree(
            org.jawata.eclipse.access.SeatDoor.ofTheEngine().seats(java.util.Map.of()));
        java.util.function.Function<String, com.fasterxml.jackson.databind.JsonNode> row = name -> java.util.stream.StreamSupport
            .stream(seats.path("seats").spliterator(), false).filter(seat -> seat.path("name").asText().equals(name)).findFirst().orElseThrow();
        assertTrue(row.apply("btw").path("acceptsUncontainedWrites").asBoolean(), "the side discussion's file accepts such a brain: " + row.apply("btw"));
        assertTrue(row.apply("architect").has("acceptsUncontainedWrites") && !row.apply("architect").path("acceptsUncontainedWrites").asBoolean(),
            "the architect's does not: " + row.apply("architect"));

        preferences.put("jawata.seats.workflow", "architect=nobody,reviewer");
        preferences.flush();
        Browser page = open(WORKFLOW, "workflow", "is no seat");
        assertEquals("The engine refuses a tree that breaks a rule and uses the default one in its place.", ScreenPageProbe.script(page,
            "return [...document.querySelectorAll('p')].find(line => line.textContent.includes('is no seat')).title"),
            "a stored tree the engine refuses reaches the page as a refusal, with why the default tree is shown");
    }

    @Test
    public void aPlaceAppliedOnTheWorkflowPageDecidesWhoTheEngineLetsHire() throws Exception {
        Browser page = open(WORKFLOW, "workflow", "developer");
        send(page, "architect", "{setting: 'workflow', parent: 'pm', role: 'reviewer', escalatesTo: null}");
        applyUntil("jawata.seats.workflow", "architect=pm,reviewer");
        // the engine checks the seat's brain before the hirer: a brain the registry offers, with a model, is stored for the seat
        preferences.put("jawata.agent.hireBrains", "{\"codex\":{\"command\":[\"false\"],\"model\":\"stand-in-model\"}}");
        preferences.put("jawata.seats.brains", "architect=codex/stand-in-model");
        preferences.flush();

        String hire = EngineCalls.call("hire", "{\"hirer\":\"main\",\"seat\":\"architect\",\"brief\":\"Review nothing.\",\"task\":\"reviewing nothing\",\"workingDirectory\":\""
            + System.getProperty("java.io.tmpdir") + "\",\"steps\":[{\"tool\":\"health_check\",\"arguments\":{}}]}");
        assertTrue(hire.contains("its hirer is pm"), "main may no longer hire the seat the page moved under pm: " + hire);
    }
}
