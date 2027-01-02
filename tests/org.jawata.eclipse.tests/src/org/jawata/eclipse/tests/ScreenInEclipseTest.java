package org.jawata.eclipse.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import org.eclipse.jface.preference.PreferenceDialog;
import org.eclipse.swt.SWT;
import org.eclipse.swt.SWTException;
import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.custom.ScrolledComposite;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.IViewPart;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.PartInitException;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.dialogs.PreferencesUtil;
import org.jawata.eclipse.chat.ChatPage;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;

/**
 * Plan Stage 25c (M0), Amendment 3: whether a web page in the chat's own widget behaves inside Eclipse's modal Preferences dialog and inside
 * a view, on four counts: its size, the keyboard, closing it while a call is out, and how wide the dialog is by default. The dialog remembers
 * its size between openings, so the two width rows run first. The lines starting {@code M0:} are the measurements written down for C25c.
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
public class ScreenInEclipseTest {

    private static final String ROOT_PAGE = "org.jawata.eclipse.preferences.jawata";

    /** Opens the real dialog in its own modal event loop, as it opens for a person; only this thread stays free to watch it. */
    private static PreferenceDialog openDialog(String pageId) throws InterruptedException {
        PreferenceDialog dialog = UiThread.call(() -> {
            Shell parent = PlatformUI.getWorkbench().getWorkbenchWindows()[0].getShell();
            return PreferencesUtil.createPreferenceDialogOn(parent, pageId, new String[] {pageId}, null);
        });
        Display.getDefault().asyncExec(dialog::open);
        return Await.found("the dialog to open", () -> UiThread.call(() -> dialog.getShell() != null && dialog.getShell().isVisible()) ? Optional.of(dialog) : Optional.empty());
    }

    private static void close(PreferenceDialog dialog) {
        UiThread.call(() -> {
            if (dialog.getShell() != null && !dialog.getShell().isDisposed()) {
                dialog.close();
            }
            return null;
        });
    }

    private static IWorkbenchPage workbenchPage() {
        return PlatformUI.getWorkbench().getWorkbenchWindows()[0].getActivePage();
    }

    private static IViewPart showView() {
        return UiThread.call(() -> {
            try {
                return workbenchPage().showView(StubScreenView.ID);
            } catch (PartInitException failed) {
                throw new IllegalStateException(failed);
            }
        });
    }

    private static void hide(IViewPart view) {
        UiThread.call(() -> {
            workbenchPage().hideView(view);
            return null;
        });
    }

    private static ChatPage loaded(AtomicReference<ChatPage> shown) throws InterruptedException {
        return Await.found("the stub page to load", () -> {
            ChatPage page = shown.get();
            return page != null && !UiThread.call(page::isDisposed) && UiThread.call(page::isLoaded) ? Optional.of(page) : Optional.empty();
        });
    }

    private static Point widgetSize(ChatPage page) {
        return UiThread.call(page::getSize);
    }

    private static int inner(ChatPage page, String what) {
        return UiThread.call(() -> ((Number) StubScreen.browserOf(page).evaluate("return window." + what + ";")).intValue());
    }

    private static void assertFills(ChatPage page, String where) {
        Point size = widgetSize(page);
        int width = inner(page, "innerWidth");
        int height = inner(page, "innerHeight");
        Point room = UiThread.call(() -> new Point(page.getParent().getClientArea().width, page.getParent().getClientArea().height));
        System.out.println("M0: " + where + " widget " + size.x + "x" + size.y + ", page sees " + width + "x" + height + ", the room around it " + room.x + "x" + room.y);
        assertTrue(size.x >= 200 && size.y >= 100, where + ": the widget has room: " + size);
        assertTrue(size.x >= room.x * 0.9 && size.y >= room.y * 0.9, where + ": the widget fills the room it is given: " + size + " in " + room);
        assertTrue(Math.abs(size.x - width) <= 20 && Math.abs(size.y - height) <= 20, where + ": the page sees the room the widget has: " + size + " against " + width + "x" + height);
    }

    private static void assertFollowsResize(ChatPage page, Shell shell, String where) throws InterruptedException {
        int before = inner(page, "innerWidth");
        UiThread.call(() -> {
            Point now = shell.getSize();
            shell.setSize(now.x + 200, now.y);
            return null;
        });
        // the window grows by 200; a view gets only its share of that from the workbench's layout, measured 148 beside the editor area
        assertTrue(Await.until(() -> inner(page, "innerWidth") >= before + 100), where + ": the page follows a wider window: " + before + " to " + inner(page, "innerWidth"));
    }

    /** Puts the keyboard in the page's input field, presses one key and waits for it to land there. */
    private static void assertTakesTyping(ChatPage page, String where) throws InterruptedException {
        Browser browser = UiThread.call(() -> StubScreen.browserOf(page));
        UiThread.call(() -> {
            page.getShell().forceActive();
            browser.setFocus();
            browser.execute("document.getElementById('field').focus();");
            return null;
        });
        Thread.sleep(500);
        // TEMPORARY diagnostic (Eclipse 0.1.1 release, passes here, fails on GitHub): which widget SWT hands the key to, and whether the page sees a keydown at all
        List<String> swtKeys = new java.util.concurrent.CopyOnWriteArrayList<>();
        org.eclipse.swt.widgets.Listener keyFilter = event -> swtKeys.add(String.valueOf(event.widget));
        String[] posted = new String[2];
        UiThread.call(() -> {
            Display display = page.getDisplay();
            display.addFilter(SWT.KeyDown, keyFilter);
            browser.execute("window.__keys = []; document.addEventListener('keydown', e => window.__keys.push(e.key + '@' + (document.activeElement && document.activeElement.id)), true);");
            Event key = new Event();
            key.type = SWT.KeyDown;
            key.character = 'a';
            key.keyCode = 'a';
            posted[0] = String.valueOf(display.post(key));
            key = new Event();
            key.type = SWT.KeyUp;
            key.character = 'a';
            key.keyCode = 'a';
            posted[1] = String.valueOf(display.post(key));
            return null;
        });
        boolean typed = Await.until(() -> "a".equals(UiThread.call(() -> browser.evaluate("return document.getElementById('field').value;"))));
        UiThread.call(() -> { page.getDisplay().removeFilter(SWT.KeyDown, keyFilter); return null; });
        System.out.println("M0-DIAG: " + where + " post down/up " + posted[0] + "/" + posted[1] + ", SWT KeyDown went to " + swtKeys
            + ", page keydowns " + UiThread.call(() -> browser.evaluate("return JSON.stringify(window.__keys || null);"))
            + ", the page's shell is the active shell " + UiThread.call(() -> page.getDisplay().getActiveShell() == page.getShell())
            + ", shells " + UiThread.call(() -> java.util.Arrays.toString(page.getDisplay().getShells())));
        String state = UiThread.call(() -> "focus control " + page.getDisplay().getFocusControl() + ", page has focus " + browser.evaluate("return document.hasFocus();")
            + ", field holds '" + browser.evaluate("return document.getElementById('field').value;") + "'");
        System.out.println("M0: " + where + " typing: " + typed + ", " + state);
        assertTrue(typed, where + ": a key pressed lands in the page's field: " + state);
    }

    /** Makes a call the host keeps open, as a screen's ticket is, and waits until the host has it. */
    private static void callOut(ChatPage page, List<String> calls) throws InterruptedException {
        int before = calls.size();
        UiThread.call(() -> {
            StubScreen.browserOf(page).execute("jawataHostCall(JSON.stringify({op: 'slow'}));");
            return null;
        });
        assertTrue(Await.until(() -> calls.size() > before), "the host received the call");
    }

    /** An answer arriving after the page has gone, from another thread, as a ticket's answer would. */
    private static void lateAnswerLeavesEclipseWorking(ChatPage page, String where) {
        Throwable late = null;
        try {
            page.deliver("{\"kind\":\"late\"}");
        } catch (RuntimeException thrown) {
            late = thrown;
        }
        System.out.println("M0: " + where + " late answer after close: " + (late == null ? "accepted" : late));
        assertTrue(late == null || late instanceof SWTException, where + ": the late answer is ignored or refused as a disposed widget: " + late);
        assertTrue(UiThread.call(page::isDisposed), where + ": the page is gone");
        assertTrue(UiThread.call(() -> PlatformUI.getWorkbench().getWorkbenchWindows().length) > 0, where + ": Eclipse still answers");
    }

    @Test
    @Order(1)
    public void theDialogsDefaultWidthIsWrittenDown() throws Exception {
        PreferenceDialog dialog = openDialog(ROOT_PAGE);
        try {
            Point size = UiThread.call(() -> dialog.getShell().getSize());
            System.out.println("M0: the Preferences dialog opens at " + size.x + "x" + size.y + " on a fresh workspace");
            assertTrue(size.x >= 400, "the dialog is at least its minimum page wide: " + size);
        } finally {
            close(dialog);
        }
    }

    @Test
    @Order(2)
    public void aPageThatAsksForTheWorkflowChartsWidthGetsItFromTheDialog() throws Exception {
        StubScreenPage.wantedWidth = 791;
        StubScreenPage.SHOWN.set(null);
        PreferenceDialog dialog = openDialog(StubScreenPage.ID);
        try {
            ChatPage page = loaded(StubScreenPage.SHOWN);
            Point size = widgetSize(page);
            int[] visible = UiThread.call(() -> {
                Composite ancestor = page.getParent();
                while (ancestor != null && !(ancestor instanceof ScrolledComposite)) {
                    ancestor = ancestor.getParent();
                }
                if (ancestor == null) {
                    return new int[] {page.getParent().getClientArea().width, 0};
                }
                return new int[] {ancestor.getClientArea().width, ancestor.getHorizontalBar() != null && ancestor.getHorizontalBar().isVisible() ? 1 : 0};
            });
            System.out.println("M0: asking for 791 wide, the page got " + size.x + ", the person sees " + visible[0] + " of it, sideways scrollbar "
                + (visible[1] == 1) + ", the dialog is " + UiThread.call(() -> dialog.getShell().getSize()));
            assertTrue(size.x >= 791, "the page has the width it asked for: " + size);
            assertTrue(visible[0] >= 791 || visible[1] == 1, "all 791 can be reached, shown or by scrolling sideways: " + visible[0] + " shown, scrollbar " + visible[1]);
        } finally {
            StubScreenPage.wantedWidth = 0;
            close(dialog);
        }
    }

    @Test
    @Order(3)
    public void aPageInTheDialogFillsItsRoomAndFollowsAResize() throws Exception {
        StubScreenPage.SHOWN.set(null);
        PreferenceDialog dialog = openDialog(StubScreenPage.ID);
        try {
            ChatPage page = loaded(StubScreenPage.SHOWN);
            assertFills(page, "dialog");
            assertFollowsResize(page, UiThread.call(dialog::getShell), "dialog");
        } finally {
            close(dialog);
        }
    }

    @Test
    @Order(4)
    public void aPageInAViewFillsItsRoomAndFollowsAResize() throws Exception {
        StubScreenView.SHOWN.set(null);
        IViewPart view = showView();
        try {
            ChatPage page = loaded(StubScreenView.SHOWN);
            assertFills(page, "view");
            assertFollowsResize(page, UiThread.call(page::getShell), "view");
        } finally {
            hide(view);
        }
    }

    @Test
    @Order(5)
    public void aPageInTheDialogTakesTheKeyboard() throws Exception {
        StubScreenPage.SHOWN.set(null);
        PreferenceDialog dialog = openDialog(StubScreenPage.ID);
        try {
            assertTakesTyping(loaded(StubScreenPage.SHOWN), "dialog");
        } finally {
            close(dialog);
        }
    }

    @Test
    @Order(6)
    public void aPageInAViewTakesTheKeyboard() throws Exception {
        StubScreenView.SHOWN.set(null);
        IViewPart view = showView();
        try {
            assertTakesTyping(loaded(StubScreenView.SHOWN), "view");
        } finally {
            hide(view);
        }
    }

    @Test
    @Order(7)
    public void closingTheDialogWhileACallIsOutLeavesEclipseWorking() throws Exception {
        StubScreenPage.SHOWN.set(null);
        PreferenceDialog dialog = openDialog(StubScreenPage.ID);
        try {
            ChatPage page = loaded(StubScreenPage.SHOWN);
            callOut(page, StubScreenPage.CALLS);
            close(dialog);
            assertEquals(true, Await.until(() -> UiThread.call(page::isDisposed)), "the dialog closes with a call out");
            lateAnswerLeavesEclipseWorking(page, "dialog");
        } finally {
            close(dialog);
        }
    }

    @Test
    @Order(8)
    public void closingAViewWhileACallIsOutLeavesEclipseWorking() throws Exception {
        StubScreenView.SHOWN.set(null);
        IViewPart view = showView();
        ChatPage page = loaded(StubScreenView.SHOWN);
        callOut(page, StubScreenView.CALLS);
        hide(view);
        assertEquals(true, Await.until(() -> UiThread.call(page::isDisposed)), "the view closes with a call out");
        lateAnswerLeavesEclipseWorking(page, "view");
    }
}
