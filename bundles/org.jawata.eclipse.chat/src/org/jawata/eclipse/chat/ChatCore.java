package org.jawata.eclipse.chat;

import java.io.IOException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.eclipse.swt.SWT;
import org.eclipse.swt.dnd.Clipboard;
import org.eclipse.swt.dnd.ImageTransfer;
import org.eclipse.swt.graphics.ImageData;
import org.eclipse.swt.graphics.ImageLoader;
import org.eclipse.swt.layout.FillLayout;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.IViewPart;
import org.eclipse.ui.IWorkbench;
import org.eclipse.ui.IWorkbenchListener;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.IWorkbenchWindow;
import org.eclipse.ui.PlatformUI;
import org.jawata.eclipse.access.EngineAddress;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * The chat's core and its one host, which live with the workbench and not with any view (plan 28k, Stage 25p, step S4). The core runs in the
 * role-less {@link ChatPage} that this class keeps in a shell that is never shown; every view, the chat view included, is a page with a role
 * that joins the core as a panel. Closing a view therefore ends nothing of the core: only the workbench shutting down ends the host, its agent
 * and the page.
 *
 * <p>
 * The one core is created on the user interface thread on first use, by whichever view joins first, Agent Control alone included.
 */
public final class ChatCore {

    /** The views beside the chat that are open, by role. Their pages only show: the core is in the chat's page, reached through the chat's host. */
    static final Map<String, ChatPage> PANELS = new ConcurrentHashMap<>();
    /** The host that serves the core's page now: the one the page's start was told to, or none before it started. */
    static volatile ChatHost chat;

    private static final ObjectMapper JSON = new ObjectMapper();
    private static volatile ChatCore instance;

    private final Shell shell;
    private final ChatPage page;
    private final ChatHost host;
    private final IWorkbench workbench;
    private final IWorkbenchListener ending = new IWorkbenchListener() {
        @Override
        public boolean preShutdown(IWorkbench closing, boolean forced) {
            return true;
        }

        @Override
        public void postShutdown(IWorkbench closed) {
            shutdown();
        }
    };

    private ChatCore() {
        shell = new Shell(Display.getCurrent(), SWT.NO_TRIM);
        shell.setLayout(new FillLayout());
        page = new ChatPage(shell);
        host = new ChatHost(page, new PreferencesChatSettings(), ChatPlacement::log, EngineAddress::url,
            new WorkbenchDialogs(() -> dialogShell(shell), ChatCore::statusLine));
        workbench = PlatformUI.isWorkbenchRunning() ? PlatformUI.getWorkbench() : null;
        if (workbench != null) {
            workbench.addWorkbenchListener(ending);
        }
    }

    /**
     * The core of this workbench, made on first use.
     *
     * @return the one core
     * @throws IllegalStateException when there is none yet and this is not the user interface thread
     */
    public static ChatCore get() {
        ChatCore core = instance;
        if (core == null) {
            if (Display.getCurrent() == null) {
                throw new IllegalStateException("the chat's core is created on the user interface thread");
            }
            core = new ChatCore();
            instance = core;
        }
        return core;
    }

    /**
     * Whether a core runs now.
     *
     * @return true from the first use until the core is shut down
     */
    public static boolean isRunning() {
        return instance != null;
    }

    /**
     * The one host of this core, the same object for as long as the core runs.
     *
     * @return the host
     */
    public ChatHost host() {
        return host;
    }

    /**
     * The hidden page that runs the core.
     *
     * @return the page
     */
    public ChatPage page() {
        return page;
    }

    /** Ends the host and with it every agent, and disposes the page and its shell. The workbench shutting down calls this; a view closing never does. */
    public void shutdown() {
        if (instance == this) {
            instance = null;
        }
        if (workbench != null) {
            workbench.removeWorkbenchListener(ending);
        }
        host.close();
        if (!shell.isDisposed()) {
            shell.dispose();
        }
    }

    /** A view beside the chat has its page ready: the chat's core starts serving it, now or when the chat starts. */
    static void panelJoined(String role, ChatPage panel) {
        PANELS.put(role, panel);
        get();
        ChatHost serving = chat;
        if (serving != null) {
            serving.deliver(Map.of("kind", "panelOpen", "role", role));
        }
    }

    /** A view beside the chat has closed. */
    static void panelLeft(String role) {
        PANELS.remove(role);
        ChatHost serving = chat;
        if (serving != null) {
            serving.deliver(Map.of("kind", "panelClosed", "role", role));
        }
    }

    /** What a view beside the chat asked, on its way to the core. */
    static void panelAsked(String role, JsonNode intent) {
        ChatHost serving = chat;
        if (serving != null) {
            serving.deliver(Map.of("kind", "panelIntent", "role", role, "intent", intent));
        }
    }

    /** The core's page has started: every view already open beside it is joined to it. */
    static void started(ChatHost serving) {
        chat = serving;
        PANELS.keySet().forEach(role -> serving.deliver(Map.of("kind", "panelOpen", "role", role)));
    }

    /**
     * The picture on the clipboard as a PNG for the agent.
     *
     * @param display the display whose clipboard is read
     * @return the picture as JSON text with its mime type and its data, or null when the clipboard holds none
     * @throws IOException when the picture cannot be written as a PNG
     */
    static String clipboardPicture(Display display) throws IOException {
        Clipboard clipboard = new Clipboard(display);
        try {
            ImageData picture = (ImageData) clipboard.getContents(ImageTransfer.getInstance());
            if (picture == null) {
                return null;
            }
            ImageLoader saver = new ImageLoader();
            saver.data = new ImageData[] {picture};
            java.io.ByteArrayOutputStream png = new java.io.ByteArrayOutputStream();
            saver.save(png, SWT.IMAGE_PNG);
            return JSON.writeValueAsString(Map.of("mimeType", "image/png", "data", java.util.Base64.getEncoder().encodeToString(png.toByteArray())));
        } finally {
            clipboard.dispose();
        }
    }

    /** The window the core's questions belong to: the active workbench window, or the core's own shell when there is none. */
    private static Shell dialogShell(Shell hidden) {
        IWorkbenchWindow window = PlatformUI.isWorkbenchRunning() ? PlatformUI.getWorkbench().getActiveWorkbenchWindow() : null;
        return window == null ? hidden : window.getShell();
    }

    /** Shows one line in the status line of the part the person works in, when that part has one. */
    private static void statusLine(String message) {
        IWorkbenchWindow window = PlatformUI.isWorkbenchRunning() ? PlatformUI.getWorkbench().getActiveWorkbenchWindow() : null;
        IWorkbenchPage active = window == null ? null : window.getActivePage();
        if (active != null && active.getActivePart() instanceof IViewPart view) {
            view.getViewSite().getActionBars().getStatusLineManager().setMessage(message);
        }
    }
}
