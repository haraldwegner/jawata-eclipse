// jawata-author 25qg-fix dev hire
package org.jawata.eclipse.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

import org.eclipse.swt.SWT;
import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.browser.ProgressAdapter;
import org.eclipse.swt.browser.ProgressEvent;
import org.eclipse.swt.layout.FillLayout;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Shell;
import org.jawata.eclipse.chat.ChatPage;
import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * The order in which a chat page receives what is sent to it before it has loaded: the messages held while it loads reach the page
 * after what its own start causes, in the order they were sent, and a page disposed as it loads receives nothing held.
 */
public class ChatPageFlushOrderTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    /** A page whose start asks Java for a panel-open message; it reports every message it receives back to Java. */
    private static final String STARTED = "<html><body><script>"
        + "window.jawataHostDeliver = function (text) { window.jawataHostCall(JSON.stringify({ op: 'received', text: text })); };"
        + "window.addEventListener('jawata-host-ready', function () { window.jawataHostCall(JSON.stringify({ op: 'started' })); });"
        + "</script></body></html>";

    /** A page whose start causes nothing; it reports every message it receives back to Java. */
    private static final String QUIET = "<html><body><script>"
        + "window.jawataHostDeliver = function (text) { window.jawataHostCall(JSON.stringify({ op: 'received', text: text })); };"
        + "</script></body></html>";

    /** One page shown by a test, with what it received, as the kinds of its messages in order. */
    private static final class Fixture {
        private final List<String> received = new CopyOnWriteArrayList<>();
        private final AtomicBoolean disposed = new AtomicBoolean();
        private Shell shell;
        private ChatPage page;

        private String handle(String call) {
            try {
                JsonNode sent = JSON.readTree(call);
                String op = sent.path("op").asText();
                if (op.equals("started")) {
                    page.deliver("{\"kind\":\"panelOpen\",\"role\":\"chat\"}");
                } else if (op.equals("received")) {
                    received.add(JSON.readTree(sent.path("text").asText()).path("kind").asText());
                }
            } catch (IOException unreadable) {
                throw new AssertionError("the page sent a call that cannot be read: " + call, unreadable);
            }
            return null;
        }

        private void close() {
            UiThread.call(() -> {
                if (!shell.isDisposed()) {
                    shell.dispose();
                }
                return null;
            });
        }
    }

    /**
     * Shows a page from the given HTML before it can load, delivers the given messages in the same user interface task, and lets the
     * caller act on the browser before the load can finish.
     */
    private static Fixture open(String html, Consumer<Browser> beforeLoad, String... messages) throws IOException {
        Path file = Files.createTempFile("25qg-flush", ".html");
        Files.writeString(file, html);
        String url = file.toUri().toString();
        Fixture fixture = new Fixture();
        UiThread.call(() -> {
            fixture.shell = new Shell(Display.getDefault(), SWT.SHELL_TRIM);
            fixture.shell.setLayout(new FillLayout());
            fixture.page = new ChatPage(fixture.shell, url);
            fixture.page.setHandler(fixture::handle);
            if (beforeLoad != null) {
                beforeLoad.accept((Browser) fixture.page.getChildren()[0]);
            }
            for (String message : messages) {
                fixture.page.deliver(message);
            }
            fixture.shell.setSize(600, 400);
            fixture.shell.open();
            return null;
        });
        return fixture;
    }

    @Test
    public void aCommandHeldBeforeTheLoadArrivesAfterThePanelOpenThatTheStartCauses() throws Exception {
        Fixture fixture = open(STARTED, null, "{\"kind\":\"command\",\"name\":\"attachFile\"}");
        try {
            assertTrue(Await.until(() -> fixture.received.size() >= 2), "the page received two messages");
            assertEquals(List.of("panelOpen", "command"), fixture.received);
        } finally {
            fixture.close();
        }
    }

    @Test
    public void heldMessagesArriveInTheOrderSentAndALaterOneAfterThem() throws Exception {
        Fixture fixture = open(QUIET, null, "{\"kind\":\"a\"}", "{\"kind\":\"b\"}");
        try {
            assertTrue(Await.until(() -> fixture.received.size() >= 2), "the page received the two held messages");
            fixture.page.deliver("{\"kind\":\"c\"}");
            assertTrue(Await.until(() -> fixture.received.size() >= 3), "the page received the later message");
            assertEquals(List.of("a", "b", "c"), fixture.received);
        } finally {
            fixture.close();
        }
    }

    @Test
    public void aPageDisposedAsItLoadsReceivesNothingHeld() throws Exception {
        AtomicBoolean disposed = new AtomicBoolean();
        Fixture fixture = open(QUIET, browser -> browser.addProgressListener(new ProgressAdapter() {
            @Override
            public void completed(ProgressEvent event) {
                // runs after the page's own load handling, in the same event: the page is gone before anything asynchronous runs
                ((Browser) event.widget).getParent().dispose();
                disposed.set(true);
            }
        }), "{\"kind\":\"held\"}");
        assertTrue(Await.until(disposed::get), "the page was disposed as it loaded");
        Thread.sleep(1000);
        assertTrue(fixture.received.isEmpty(), "nothing held reached a disposed page, but got " + fixture.received);
    }
}
