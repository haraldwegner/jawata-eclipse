package org.jawata.eclipse.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Optional;

import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.ui.IViewPart;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.PartInitException;
import org.eclipse.ui.PlatformUI;
import org.jawata.eclipse.access.EngineCalls;
import org.jawata.eclipse.host.EngineStartup;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Plan Stage 25g (Amendment 3): the view jawata Reporting, on the page the plug-in ships and the engine inside this Eclipse. The bundle's
 * {@code page/} is what {@code scripts/build-screens-page.sh} built, so nothing here runs against a stand-in page.
 */
public class ReportingScreenTest {

    private static final String VIEW = "org.jawata.eclipse.screens.reporting";
    private static final ObjectMapper JSON = new ObjectMapper();

    private IViewPart view;

    private static IWorkbenchPage page() {
        return PlatformUI.getWorkbench().getWorkbenchWindows()[0].getActivePage();
    }

    private static JsonNode pile() throws Exception {
        return JSON.readTree(EngineCalls.call("field", "{\"action\":\"pile\",\"limit\":1000000}")).path("data");
    }

    /** The browser showing the screen, found in the workbench window as a person would find it on the screen. */
    private static Optional<Browser> browser() {
        return ScreenPageProbe.page(UiThread.call(() -> PlatformUI.getWorkbench().getWorkbenchWindows()[0].getShell()), "reporting");
    }

    private static Browser shown() throws InterruptedException {
        try {
            return Await.found("the screen to show a reading", () -> browser().filter(found -> {
                String text = ScreenPageProbe.script(found, "return document.body ? document.body.textContent : ''");
                return text.contains("Nothing leaves this machine");
            }));
        } catch (AssertionError missing) {
            throw new AssertionError(missing.getMessage() + " :: " + describe(), missing);
        }
    }

    /** What every browser in the window shows, for the failure message when the screen did not appear. */
    private static String describe() {
        return UiThread.call(() -> {
            StringBuilder seen = new StringBuilder();
            Deque<Control> toVisit = new ArrayDeque<>();
            toVisit.add(PlatformUI.getWorkbench().getWorkbenchWindows()[0].getShell());
            while (!toVisit.isEmpty()) {
                Control control = toVisit.pop();
                if (control instanceof Browser found) {
                    seen.append("[browser ").append(found.getUrl()).append(" | ")
                        .append(found.evaluate("return (window.jawataHostCall ? 'bridge ' : 'NO bridge ') + (document.body ? document.body.innerHTML.slice(0, 300) : 'no body')")).append("] ");
                }
                if (control instanceof Composite composite) {
                    toVisit.addAll(java.util.List.of(composite.getChildren()));
                }
            }
            return "view " + PlatformUI.getWorkbench().getWorkbenchWindows()[0].getActivePage().findView(VIEW) + " :: "
                + (seen.length() == 0 ? "no browser in the window" : seen.toString());
        });
    }

    @BeforeEach
    void open() throws Exception {
        Await.found("the workbench started the engine", EngineStartup::running);
        // a failure the recording holds, which a tool can be asked for and the page must then show
        EngineCalls.call("field", "{\"action\":\"no_such_action\"}");
        Await.found("the failure to be recorded", () -> {
            try {
                return pile().path("shapeCount").asInt() > 0 ? Optional.of(true) : Optional.empty();
            } catch (Exception unreadable) {
                return Optional.empty();
            }
        });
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
    public void theShippedPageShowsTheFailuresTheEngineRecorded() throws Exception {
        String text = ScreenPageProbe.script(shown(), "return document.body.textContent");

        assertTrue(text.contains("INVALID_PARAMETER"), "the failure this test recorded is on the screen: " + text);
        assertTrue(text.contains("failure shape"), text);
        assertTrue(text.contains("Go silent about failures"), text);
    }

    @Test
    public void aPageLeftOpenAddsNothingToTheRecordingItShows() throws Exception {
        Browser browser = shown();
        // the reading the focus of opening asked for, so that what is counted below is polls and nothing else
        ScreenPageProbe.script(browser, "window.jawataScreensPage.refresh(); return 1");
        Thread.sleep(1500);
        long before = pile().path("events").asLong();
        for (int poll = 0; poll < 20; poll++) {
            ScreenPageProbe.script(browser, "window.jawataScreensPage.refresh(); return 1");
            Thread.sleep(50);
        }
        Thread.sleep(1500);
        long grew = pile().path("events").asLong() - before;

        assertTrue(grew <= 2, "twenty polls wrote nothing; the two reads of this test's own count are all: " + grew);
    }

    @Test
    public void focusingTheViewReadsAgain() throws Exception {
        Browser browser = shown();
        ScreenPageProbe.script(browser, "window.jawataScreensPage.refresh(); return 1");
        Thread.sleep(1500);
        long before = pile().path("events").asLong();

        UiThread.call(() -> {
            try {
                IViewPart other = page().showView("org.eclipse.ui.views.ProblemView");
                page().activate(other);
                page().activate(view);
                return null;
            } catch (PartInitException failed) {
                throw new IllegalStateException(failed);
            }
        });
        ScreenPageProbe.script(browser, "window.jawataScreensPage.refresh(); return 1");
        Thread.sleep(3000);
        // the one row of the first read above, and the two a fresh reading writes (the recording and the store check); this test reads once so as not to add its own
        long grew = pile().path("events").asLong() - before;

        assertTrue(grew >= 3, "focusing the view read again: " + grew);
    }

    @Test
    public void theSwitchReachesTheEngineAndTheScreenShowsIt() throws Exception {
        Browser browser = shown();
        boolean was = pile().path("silenced").asBoolean();
        try {
            ScreenPageProbe.script(browser, "document.querySelector('input[type=checkbox]').click(); return 1");
            // one read of the engine after a wait, not a poll of it: each read is a row in the recording, and the recording grows slower to read
            Thread.sleep(3000);
            assertEquals(!was, pile().path("silenced").asBoolean(), "the engine holds the switch the page was asked to set");
            // the screen shows it once the host's fresh reading is back; waiting on the page asks nothing of the engine
            Await.found("the screen to show the switch", () -> String.valueOf(!was).equals(ScreenPageProbe.script(browser, "return String(document.querySelector('input[type=checkbox]').checked)")) ? Optional.of(true) : Optional.empty());
        } finally {
            EngineCalls.call("field", "{\"action\":\"silence\",\"silenced\":" + was + "}");
        }
    }

    @Test
    public void theScreenSitsInTheEclipseTheme() throws Exception {
        Browser browser = shown();
        String theme = ScreenPageProbe.script(browser, "return document.documentElement.dataset.theme");
        org.eclipse.swt.graphics.Color surface = UiThread.call(() -> browser.getParent().getBackground());
        String expected = (surface.getRed() * 299 + surface.getGreen() * 587 + surface.getBlue() * 114) / 1000 < 128 ? "dark" : "light";

        assertEquals(expected, theme, "the screen is as light or dark as the surface it sits on");
        assertEquals(String.format("#%02x%02x%02x", surface.getRed(), surface.getGreen(), surface.getBlue()),
            ScreenPageProbe.script(browser, "return document.documentElement.style.getPropertyValue('--screen-background')"), "the colour comes from the widget");
    }

    @Test
    public void aChangeOfTheWorkbenchThemeRestylesAnOpenScreen() throws Exception {
        // D21 on Eclipse's light and dark themes: background, text and accent follow the workbench, and the page tells the browser its scheme,
        // so the browser's own buttons, boxes and lists are light or dark with it (no dark page in a light workbench, nor the reverse)
        Browser browser = shown();
        org.eclipse.swt.graphics.Color before = UiThread.call(() -> browser.getParent().getBackground());
        org.eclipse.swt.graphics.Color beforeText = UiThread.call(() -> browser.getParent().getForeground());
        String accent = UiThread.call(() -> {
            org.eclipse.swt.graphics.RGB selection = browser.getDisplay().getSystemColor(org.eclipse.swt.SWT.COLOR_LIST_SELECTION).getRGB();
            return String.format("#%02x%02x%02x", selection.red, selection.green, selection.blue);
        });
        try {
            for (String scheme : java.util.List.of("light", "dark")) {
                int ground = "light".equals(scheme) ? org.eclipse.swt.SWT.COLOR_WHITE : org.eclipse.swt.SWT.COLOR_BLACK;
                int text = "light".equals(scheme) ? org.eclipse.swt.SWT.COLOR_BLACK : org.eclipse.swt.SWT.COLOR_WHITE;
                UiThread.call(() -> {
                    browser.getParent().setBackground(browser.getDisplay().getSystemColor(ground));
                    browser.getParent().setForeground(browser.getDisplay().getSystemColor(text));
                    // the system's own announcement that its settings changed, which SWT sends to a display's listeners with this method
                    try {
                        java.lang.reflect.Method send = org.eclipse.swt.widgets.Display.class.getDeclaredMethod("sendEvent", int.class, org.eclipse.swt.widgets.Event.class);
                        send.setAccessible(true);
                        send.invoke(browser.getDisplay(), org.eclipse.swt.SWT.Settings, new org.eclipse.swt.widgets.Event());
                    } catch (ReflectiveOperationException cannot) {
                        throw new IllegalStateException(cannot);
                    }
                    return null;
                });
                String background = "light".equals(scheme) ? "#ffffff" : "#000000";
                Await.found("the screen to turn " + scheme, () -> background.equals(ScreenPageProbe.script(browser,
                    "return document.documentElement.style.getPropertyValue('--screen-background')")) ? Optional.of(true) : Optional.empty());
                assertEquals(scheme, ScreenPageProbe.script(browser, "return document.documentElement.dataset.theme"), "the screen is " + scheme);
                assertEquals("light".equals(scheme) ? "#000000" : "#ffffff", ScreenPageProbe.script(browser,
                    "return document.documentElement.style.getPropertyValue('--screen-foreground')"), "its text is the workbench's");
                assertEquals(accent, ScreenPageProbe.script(browser, "return document.documentElement.style.getPropertyValue('--screen-accent')"),
                    "its accent is the workbench's selection colour");
                assertEquals(scheme, ScreenPageProbe.script(browser, "return getComputedStyle(document.documentElement).colorScheme"),
                    "the browser draws its own controls " + scheme);
            }
        } finally {
            UiThread.call(() -> {
                browser.getParent().setBackground(before);
                browser.getParent().setForeground(beforeText);
                return null;
            });
        }
    }

    /**
     * D17: the 20 Reporting blocks the ux report removes (section 6 item 5: R6, R12 to R19, R23, R24, R33 to R41) are not on the screen. Each
     * is looked for by the studio's own words (jawata-studio v4.6.3, quoted in {@code 28k-CR3-evidence/25l-comparison.md} section 3); a
     * block whose text is only the engine's (a project's key, path, problem or remedy, a channel's role) can only appear under its section's
     * heading, so that heading's absence answers for it.
     */
    @Test
    public void theBlocksTheUxReportRemovesAreNotShown() throws Exception {
        String text = ScreenPageProbe.script(shown(), "return document.body.textContent + ' ' + [...document.querySelectorAll('[title]')].map(e => e.title).join(' ')");
        java.util.Map<String, String> removed = new java.util.LinkedHashMap<>();
        removed.put("R6 share through JAWATA", "went through JAWATA");
        removed.put("R12 to R19 projects needing attention", "Projects needing attention");
        removed.put("R12 to R19, in the verdict", "need attention");
        removed.put("R16 unresolved count", "cannot be read");
        removed.put("R23 recalled knowledge", "Recalled knowledge");
        removed.put("R24 recall sentence", "taken and never answered");
        removed.put("R24, when nothing was seen", "Not observed yet");
        removed.put("R33 channel reach", "Channel reach");
        removed.put("R33 to R41, in the verdict", "dead channel");
        removed.put("R34 no-hook line", "No hook has ever run here");
        removed.put("R35 dead list", "Dead:");
        removed.put("R36 no-dead line", "No dead channels");
        removed.put("R37 quiet line", "Quiet by design");
        removed.put("R38 every channel", "Every channel");
        removed.put("R40 ran and emitted", "put text into the session");
        java.util.List<String> found = removed.entrySet().stream().filter(entry -> text.contains(entry.getValue()))
            .map(entry -> entry.getKey() + " (\"" + entry.getValue() + "\")").toList();
        assertEquals(java.util.List.of(), found, "removed blocks on the screen");
        assertTrue(text.contains("Go silent about failures"), "and the screen it looked at is the Reporting screen: " + text);
    }

    @Test
    public void thePageCannotBeLedAwayFromItsFolder() throws Exception {
        Browser browser = shown();
        ScreenPageProbe.script(browser, "window.location.href = 'file:///etc/hostname'; return 1");
        Thread.sleep(1500);

        assertEquals(true, UiThread.call(() -> browser.getUrl().contains("#reporting")), "the page stayed where it was");
    }
}
