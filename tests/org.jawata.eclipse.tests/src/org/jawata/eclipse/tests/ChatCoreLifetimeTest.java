package org.jawata.eclipse.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

import org.eclipse.core.runtime.preferences.InstanceScope;
import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.IViewPart;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.intro.IIntroManager;
import org.jawata.eclipse.chat.ChatCore;
import org.jawata.eclipse.chat.ChatHost;
import org.jawata.eclipse.chat.ChatPage;
import org.jawata.eclipse.chat.ChatView;
import org.jawata.eclipse.chat.PreferencesChatSettings;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.osgi.service.prefs.BackingStoreException;
import org.osgi.service.prefs.Preferences;

import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Plan 28k, Stage 25p, step S4 (28i's last item: "the connection stays up while the chat view is closed"): the chat's core and the one host
 * that serves it live with the workbench, in a hidden page of their own; every view, the chat view included, is a panel that joins it. Closing
 * the chat view therefore ends nothing of the core: the agent's process runs on, Agent Control still hears the core, the chat view that opens
 * again shows the same session on the same host, and only the workbench shutting down ends the host.
 *
 * <p>
 * The agent is the replay agent of jawata-chat on its recording R1, set the way the person sets one, in the chat's preferences. It is found
 * by its command line among the child processes of this JVM. The core's page is found, not asked for, as the one page that holds a chat (its
 * handle {@code window.jawataChatPage.chat}); Agent Control's page is the page whose address says {@code role=agents}; both are looked for in
 * every shell of the display, the hidden one included.
 */
@ExtendWith({ChatPlacementSetup.class, ChatCoreEnded.class})
public class ChatCoreLifetimeTest {

    /** The id plugin.xml gives Agent Control. */
    private static final String AGENTS_VIEW = "org.jawata.eclipse.chat.agents";
    /** The session R1 opens with session/new: what the replay agent answers. */
    private static final String R1_SESSION = "12649565-f024-4047-adde-8b98f65efa98";

    private static final ObjectMapper JSON = new ObjectMapper();

    private final Preferences node = InstanceScope.INSTANCE.getNode(PreferencesChatSettings.NODE);
    private final List<Path> files = new ArrayList<>();
    private final Set<Long> startedAgents = new TreeSet<>();
    private Runnable putBack = () -> { };
    private ChatHost serving;

    @AfterEach
    public void leaveNothingRunning() throws Exception {
        if (serving != null) {
            try {
                command(serving, "disconnectAgent", Map.of());
            } catch (RuntimeException gone) {
                // the host is already ended: its agents went with it
            }
        }
        for (Long pid : startedAgents) {
            Await.until(() -> !alive(pid));
            ProcessHandle.of(pid).ifPresent(ProcessHandle::destroyForcibly);
        }
        putBack.run();
        IWorkbenchPage page = UiThread.call(ChatCoreLifetimeTest::activePage);
        UiThread.call(() -> {
            for (String id : List.of(ChatView.ID, AGENTS_VIEW)) {
                if (page.findViewReference(id) != null) {
                    page.hideView(page.findViewReference(id));
                }
            }
            return null;
        });
        for (Path file : files) {
            Files.deleteIfExists(file);
        }
    }

    /** The page the views open on, with Eclipse's Welcome page closed: it fills the window in the test workbench. */
    private static IWorkbenchPage activePage() {
        IIntroManager intro = PlatformUI.getWorkbench().getIntroManager();
        if (intro.getIntro() != null) {
            intro.closeIntro(intro.getIntro());
        }
        return PlatformUI.getWorkbench().getActiveWorkbenchWindow().getActivePage();
    }

    /**
     * Sets the chat's agent to the replay agent of R1, with no last conversation to reopen, the way the person sets it in the preferences, and
     * keeps what was there to put back.
     */
    private void useTheReplayAgent() throws Exception {
        List<String> command = ChatCheckout.replayCommand("R1");
        Map<String, Object> agent = Map.of("command", command.get(0), "args", command.subList(1, command.size()));
        Map<String, String> before = new HashMap<>();
        for (String key : List.of(PreferencesChatSettings.AGENT, PreferencesChatSettings.WORKING_FOLDER, PreferencesChatSettings.CONTINUE_LAST_CONVERSATION,
            PreferencesChatSettings.LAST_SESSION)) {
            before.put(key, node.get(key, null));
        }
        putBack = () -> {
            before.forEach((key, value) -> {
                if (value == null) {
                    node.remove(key);
                } else {
                    node.put(key, value);
                }
            });
            try {
                node.flush();
            } catch (BackingStoreException unsaved) {
                // the test's own settings stay until the workbench ends
            }
        };
        node.put(PreferencesChatSettings.AGENT, JSON.writeValueAsString(agent));
        node.put(PreferencesChatSettings.WORKING_FOLDER, System.getProperty("java.io.tmpdir"));
        node.putBoolean(PreferencesChatSettings.CONTINUE_LAST_CONVERSATION, false);
        node.remove(PreferencesChatSettings.LAST_SESSION);
        node.flush();
    }

    /** The replay agents that run now: the child processes of this JVM whose command line names the replay script. */
    private static Set<Long> replayAgents() {
        return ProcessHandle.current().descendants()
            .filter(process -> process.info().commandLine().orElse("").contains("replay.js"))
            .map(ProcessHandle::pid)
            .collect(Collectors.toCollection(TreeSet::new));
    }

    private static boolean alive(long pid) {
        return ProcessHandle.of(pid).map(ProcessHandle::isAlive).orElse(false);
    }

    /** Waits for the one replay agent the chat starts and remembers it, so the test's end leaves none running. */
    private long awaitTheAgent(Set<Long> before) throws InterruptedException {
        long pid = Await.found("the replay agent's process", () -> {
            Set<Long> now = replayAgents();
            now.removeAll(before);
            return now.size() == 1 ? Optional.of(now.iterator().next()) : Optional.empty();
        });
        startedAgents.add(pid);
        return pid;
    }

    private static void collect(Control control, List<ChatPage> found) {
        if (control instanceof ChatPage page) {
            found.add(page);
        } else if (control instanceof Composite composite) {
            for (Control child : composite.getChildren()) {
                collect(child, found);
            }
        }
    }

    /** Every chat page of the display, in every shell, the hidden ones included. */
    private static List<ChatPage> pages() {
        return UiThread.call(() -> {
            List<ChatPage> found = new ArrayList<>();
            for (Shell shell : Display.getDefault().getShells()) {
                collect(shell, found);
            }
            return found;
        });
    }

    private static Browser browserOf(ChatPage page) {
        return UiThread.call(() -> (Browser) page.getChildren()[0]);
    }

    private static Object evaluate(ChatPage page, String script) {
        return UiThread.call(() -> {
            try {
                return browserOf(page).evaluate(script);
            } catch (RuntimeException notReady) {
                return null;
            }
        });
    }

    /** The page that runs the core: the one that holds the chat itself. */
    private static Optional<ChatPage> corePage() {
        return pages().stream()
            .filter(page -> Boolean.TRUE.equals(evaluate(page, "return typeof window.jawataChatPage === 'object' && !!window.jawataChatPage.chat;")))
            .findFirst();
    }

    private static ChatPage awaitCorePage() throws InterruptedException {
        return Await.found("the page that runs the chat's core", ChatCoreLifetimeTest::corePage);
    }

    /** Agent Control's page: the page whose address names its role, once it can be told things. */
    private static ChatPage awaitAgentsPage() throws InterruptedException {
        return Await.found("Agent Control's page", () -> pages().stream()
            .filter(page -> String.valueOf(UiThread.call(() -> browserOf(page).getUrl())).contains("role=agents"))
            .filter(page -> Boolean.TRUE.equals(evaluate(page, "return typeof window.jawataHostDeliver === 'function';")))
            .findFirst());
    }

    /** The id of the conversation the core holds now, or null when it holds none. */
    private static String sessionIdOfTheCore() throws InterruptedException {
        ChatPage core = awaitCorePage();
        Object id = evaluate(core, "var s = window.jawataChatPage.chat.controller.snapshot().session; return s ? s.sessionId : null;");
        return id == null ? null : String.valueOf(id);
    }

    private static void command(ChatHost host, String name, Map<String, String> args) {
        UiThread.call(() -> {
            host.command(name, args);
            return null;
        });
    }

    /** Shows a view the way the person does, and gives the view. */
    private static IViewPart show(IWorkbenchPage page, String id) {
        return UiThread.call(() -> {
            try {
                return page.showView(id);
            } catch (Exception cannotShow) {
                throw new AssertionError("the view " + id + " cannot be shown: " + cannotShow, cannotShow);
            }
        });
    }

    private static void close(IWorkbenchPage page, String id) {
        UiThread.call(() -> {
            page.hideView(page.findViewReference(id));
            return null;
        });
    }

    /** Whether the workbench's core runs, a failure of the test and not an error where there is no core to ask. */
    private static boolean running() {
        try {
            return ChatCore.isRunning();
        } catch (UnsupportedOperationException noCore) {
            fail("there is no core of the workbench to ask: " + noCore.getMessage());
            return false;
        }
    }

    /** The workbench's core, a failure of the test and not an error where there is none. */
    private static ChatCore core() {
        try {
            return UiThread.call(ChatCore::get);
        } catch (UnsupportedOperationException noCore) {
            fail("there is no core of the workbench: " + noCore.getMessage());
            return null;
        }
    }

    /** Connects the agent through the host the chat view has, and waits until the core holds the conversation. */
    private String connect(ChatView view) throws Exception {
        serving = view.host();
        Set<Long> before = replayAgents();
        ChatPage core = awaitCorePage();
        command(serving, "connectAgent", Map.of());
        try {
            awaitTheAgent(before);
            return Await.found("the core's conversation", () -> {
                try {
                    return Optional.ofNullable(sessionIdOfTheCore());
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    return Optional.empty();
                }
            });
        } catch (AssertionError notReached) {
            // a red run shows what the core's page held, not only that it never held the conversation
            throw new AssertionError(notReached.getMessage() + "; the core's snapshot: "
                + evaluate(core, "return JSON.stringify(window.jawataChatPage.chat.controller.snapshot()).slice(0, 1500);")
                + "; replay agents now: " + replayAgents() + ", before: " + before, notReached);
        }
    }

    @Test
    public void agentControlAloneCreatesTheCoreAndTheCoreHoldsExactlyOneHost() throws Exception {
        if (running()) {
            UiThread.call(() -> {
                core().shutdown();
                return null;
            });
        }
        assertFalse(running(), "no core runs before anything opens");
        IWorkbenchPage page = UiThread.call(ChatCoreLifetimeTest::activePage);
        show(page, AGENTS_VIEW);
        Await.found("the core, created by Agent Control joining", () -> running() ? Optional.of(true) : Optional.empty());
        ChatCore core = core();
        assertNotNull(core);
        assertSame(core, core(), "one core for the workbench");
        ChatHost host = core.host();
        assertNotNull(host, "the core holds a host");
        assertSame(host, core.host(), "and always the same one");
        assertFalse(UiThread.call(() -> core.page().getShell().isVisible()), "the page that runs the core is hidden");
        assertNotNull(awaitAgentsPage(), "Agent Control joined without the chat view having been shown");
        serving = host;
        ChatView chat = (ChatView) show(page, ChatView.ID);
        assertSame(host, chat.host(), "the chat view, shown after, joins that one host and does not make another");
    }

    @Test
    public void theAgentsProcessKeepsRunningAfterTheChatViewCloses() throws Exception {
        useTheReplayAgent();
        IWorkbenchPage page = UiThread.call(ChatCoreLifetimeTest::activePage);
        show(page, AGENTS_VIEW);
        ChatView view = (ChatView) show(page, ChatView.ID);
        connect(view);
        long pid = startedAgents.iterator().next();
        assertTrue(alive(pid), "the agent runs while the chat view is open");

        close(page, ChatView.ID);
        Thread.sleep(2000);
        assertTrue(alive(pid), "the agent's process still runs after the chat view closed");
    }

    @Test
    public void agentControlStillHearsTheCoreAfterTheChatViewCloses() throws Exception {
        IWorkbenchPage page = UiThread.call(ChatCoreLifetimeTest::activePage);
        show(page, AGENTS_VIEW);
        ChatView view = (ChatView) show(page, ChatView.ID);
        serving = view.host();
        awaitCorePage();
        ChatPage agents = awaitAgentsPage();
        // the page's own door for what Java tells it, wrapped to keep a copy of each message
        evaluate(agents, "window.__seen = []; var told = window.jawataHostDeliver; window.jawataHostDeliver = function (m) { window.__seen.push(m); return told(m); }; return true;");

        close(page, ChatView.ID);
        Path file = Files.createTempFile("jawata-core-", ".txt");
        files.add(file);
        try {
            command(serving, "attachFile", Map.of("path", file.toString()));
        } catch (RuntimeException ended) {
            fail("the core's host cannot be told anything after the chat view closed: " + ended);
        }
        Await.found("Agent Control told of the file the core attached", () -> {
            String seen = String.valueOf(evaluate(agents, "return JSON.stringify(window.__seen);"));
            return seen.contains("file-attached") ? Optional.of(seen) : Optional.empty();
        });
    }

    @Test
    public void aChatViewThatOpensAgainShowsTheSameSessionAndStartsNoSecondAgent() throws Exception {
        useTheReplayAgent();
        IWorkbenchPage page = UiThread.call(ChatCoreLifetimeTest::activePage);
        show(page, AGENTS_VIEW);
        ChatView first = (ChatView) show(page, ChatView.ID);
        String before = connect(first);
        long pid = startedAgents.iterator().next();
        assertEquals(R1_SESSION, before, "the replay agent opened R1's session");

        close(page, ChatView.ID);
        ChatView second = (ChatView) show(page, ChatView.ID);
        awaitCorePage();
        assertEquals(before, sessionIdOfTheCore(), "the chat that opens again shows the session it had");
        assertEquals(Set.of(pid), replayAgents(), "and the one agent that ran before is the only one that runs");
        assertNotNull(second.host());
    }

    @Test
    public void closingTheChatViewDoesNotEndTheHost() throws Exception {
        IWorkbenchPage page = UiThread.call(ChatCoreLifetimeTest::activePage);
        ChatView first = (ChatView) show(page, ChatView.ID);
        ChatHost host = first.host();
        assertNotNull(host, "the chat view has its host");
        serving = host;

        close(page, ChatView.ID);
        ChatView second = (ChatView) show(page, ChatView.ID);
        assertNotSame(first, second, "a view that was closed is a new view when it opens again");
        assertSame(host, second.host(), "and the host it is given is the one of before: closing the view ended nothing");
    }

    @Test
    public void theWorkbenchShuttingDownEndsTheHostAndItsAgentAndANewCoreIsAnotherObject() throws Exception {
        useTheReplayAgent();
        ChatCore old = core();
        ChatHost oldHost = old.host();
        serving = oldHost;
        Set<Long> before = replayAgents();
        awaitCorePage();
        command(oldHost, "connectAgent", Map.of());
        long pid = awaitTheAgent(before);
        assertTrue(alive(pid), "the agent runs");

        UiThread.call(() -> {
            old.shutdown();
            return null;
        });
        assertFalse(running(), "after the shutdown no core runs");
        assertTrue(Await.until(() -> !alive(pid)), "the host that was ended ended its agent");
        serving = null;

        ChatCore fresh = core();
        assertNotSame(old, fresh, "the core that is created again is another object");
        assertNotSame(oldHost, fresh.host(), "with a host of its own");
        assertTrue(running());
    }
}
