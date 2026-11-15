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
    private static final List<String> KEYS = List.of("jawata.seats.off", "jawata.seats.brains", "jawata.seats.workflow");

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

    @Test
    public void aSwitchWaitsForApplyAndTheEngineThenRefusesTheSeat() throws Exception {
        Browser page = open(SEATS, "seats", "architect (/refactor)");
        untick(page, "architect");
        Await.found("the row to show the seat off", () -> when(rowClass(page, "architect").contains("seat-off")));
        assertNull(preferences.get("jawata.seats.off", null), "the change is held by the page, not written before Apply");

        assertTrue(ScreenPageProbe.press(dialog.getShell(), "Apply"), "the page has an Apply button");
        Await.found("Apply to write the preference", () -> when("architect".equals(preferences.get("jawata.seats.off", null))));
        String hire = EngineCalls.call("hire", "{\"hirer\":\"main\",\"seat\":\"architect\",\"brief\":\"Review nothing.\",\"workingDirectory\":\""
            + System.getProperty("java.io.tmpdir") + "\",\"steps\":[{\"tool\":\"health_check\",\"arguments\":{}}]}");
        assertTrue(hire.contains("switched off"), "the engine refuses the seat the page switched off: " + hire);
    }

    @Test
    public void cancelLeavesThePreferencesAsTheyWere() throws Exception {
        Browser page = open(SEATS, "seats", "architect (/refactor)");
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
        Browser page = open(SEATS, "seats", "architect (/refactor)");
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

    @Test
    public void theWorkflowPageWidensTheDialogUntilTheChartIsShownWhole() throws Exception {
        Browser page = open(WORKFLOW, "workflow", "developer");
        int shown = UiThread.call(() -> page.getSize().x);
        assertTrue(shown >= 791, "the chart needs 791 points across and the page shows " + shown);
    }
}
