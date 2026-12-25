package org.jawata.eclipse.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Optional;

import org.eclipse.jface.resource.JFaceResources;
import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.graphics.FontData;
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

/**
 * Sprint 28k, the theme fold (Stage 25i): the screen's font and font size come from the workbench's default font, the same reader the chat
 * uses. The view and its setup are copied from ReportingScreenTest, whose helpers are private.
 */
public class ScreenThemeFontTest {

    private static final String VIEW = "org.jawata.eclipse.screens.reporting";

    private IViewPart view;

    private static IWorkbenchPage page() {
        return PlatformUI.getWorkbench().getWorkbenchWindows()[0].getActivePage();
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
    public void theScreenFontIsTheWorkbenchDefaultFont() throws Exception {
        Browser browser = shown();
        String expected = UiThread.call(() -> {
            FontData font = JFaceResources.getDefaultFont().getFontData()[0];
            return "\"" + font.getName() + "\", sans-serif";
        });

        assertEquals(expected, ScreenPageProbe.script(browser, "return document.documentElement.style.getPropertyValue('--screen-font')"),
            "the screen's font is the workbench's default font, a double-quoted family followed by sans-serif");
    }

    @Test
    public void theScreenFontSizeIsTheWorkbenchDefaultFontHeight() throws Exception {
        Browser browser = shown();
        String expected = UiThread.call(() -> JFaceResources.getDefaultFont().getFontData()[0].getHeight() + "pt");

        assertEquals(expected, ScreenPageProbe.script(browser, "return document.documentElement.style.getPropertyValue('--screen-font-size')"),
            "the screen's font size is the workbench's default font height in points");
    }
}
