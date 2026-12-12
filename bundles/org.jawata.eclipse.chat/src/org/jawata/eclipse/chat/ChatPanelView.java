package org.jawata.eclipse.chat;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.Map;

import org.eclipse.core.commands.Command;
import org.eclipse.core.commands.ParameterizedCommand;
import org.eclipse.core.commands.common.CommandException;
import org.eclipse.core.filesystem.EFS;
import org.eclipse.core.runtime.IConfigurationElement;
import org.eclipse.core.runtime.IExecutableExtension;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.IWorkbenchWindow;
import org.eclipse.ui.PartInitException;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.commands.ICommandService;
import org.eclipse.ui.handlers.IHandlerService;
import org.eclipse.ui.ide.IDE;
import org.eclipse.ui.part.ViewPart;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * A view of the chat's right stack (Sprint 28h, D53 (r)): the shared page in the role plugin.xml names, Agent Control or btw. It holds no conversation
 * of its own; what it hears and asks goes to the chat's page through {@link ChatHost}, and the chat is opened when this view is the first to open.
 */
public final class ChatPanelView extends ViewPart implements IExecutableExtension {

    /** The id plugin.xml gives the btw view. */
    static final String BTW_ID = "org.jawata.eclipse.chat.btw";

    /** The id the Choose plans folder command is registered under. */
    private static final String CHOOSE_PLANS_FOLDER = "org.jawata.eclipse.choosePlansFolder";

    private final ObjectMapper json = new ObjectMapper();
    private ChatDialogs dialogs;
    private String role = "agents";
    private ChatPage page;

    /** The view the workbench creates: its questions go to Eclipse's own dialogs, on this view's shell and status line. */
    public ChatPanelView() {
        dialogs = new WorkbenchDialogs(() -> getSite().getShell(),
                message -> getViewSite().getActionBars().getStatusLineManager().setMessage(message));
    }

    /**
     * @param dialogs the chat's questions to the person
     */
    public ChatPanelView(ChatDialogs dialogs) {
        this.dialogs = dialogs;
    }

    @Override
    public void setInitializationData(IConfigurationElement config, String propertyName, Object data) {
        if (data instanceof String given) {
            role = given;
        }
    }

    @Override
    public void createPartControl(Composite parent) {
        page = new ChatPage(parent, ChatPage.panelUrl(role));
        page.setHandler(this::handle);
    }

    private String handle(String call) {
        try {
            JsonNode op = json.readTree(call);
            switch (op.path("op").asText()) {
                case "theme":
                    return json.writeValueAsString(Map.of("css", WidgetTheme.css(page)));
                case "panelReady":
                    ChatHost.panelJoined(role, page);
                    openTheChat();
                    return null;
                case "fromPanel":
                    ChatHost.panelAsked(role, op.path("intent"));
                    return null;
                case "choosePlansFolder":
                    chooseThePlansFolder(op.path("folder"));
                    return null;
                case "chooseFile":
                    return chooseAFile(op.path("title"));
                case "openPath":
                    openThePath(op.path("path"));
                    return null;
                default:
                    return null;
            }
        } catch (IOException unreadable) {
            return null;
        }
    }

    /** The panel has nothing to show without the chat, so the chat is created, in the background, if it is not open yet. */
    private void openTheChat() {
        page.getDisplay().asyncExec(() -> {
            try {
                getSite().getPage().showView(ChatView.ID, null, IWorkbenchPage.VIEW_CREATE);
            } catch (PartInitException cannotOpen) {
                // the panel stays empty and the error is in the workbench's own log
            }
        });
    }

    /** Runs the Choose plans folder command with the folder given, for the project role only. */
    private void chooseThePlansFolder(JsonNode folder) {
        if (!"project".equals(role)) {
            return;
        }
        String given = folder.isTextual() ? folder.asText() : null;
        PlatformUI.getWorkbench().getDisplay().asyncExec(() -> runChoosePlansFolder(given));
    }

    /** Executes the registered command, its one parameter set to the folder when one is given. */
    private static void runChoosePlansFolder(String given) {
        try {
            Command command = PlatformUI.getWorkbench().getService(ICommandService.class).getCommand(CHOOSE_PLANS_FOLDER);
            ParameterizedCommand run = given == null
                    ? ParameterizedCommand.generateCommand(command, null)
                    : ParameterizedCommand.generateCommand(command, Map.of(command.getParameters()[0].getId(), given));
            PlatformUI.getWorkbench().getService(IHandlerService.class).executeCommand(run, null);
        } catch (CommandException refused) {
            // the command's own refusal is shown by the command
        }
    }

    /**
     * Asks the person to pick an existing file and answers its path as JSON text, {"path": ...}, for the project role only. Answers
     * null when the title is missing or not text (nothing is opened) or when the person cancelled.
     */
    private String chooseAFile(JsonNode title) throws IOException {
        if (!"project".equals(role) || !title.isTextual()) {
            return null;
        }
        var chosen = dialogs.chooseFile(title.asText());
        return chosen.isPresent() ? json.writeValueAsString(Map.of("path", chosen.get())) : null;
    }

    /** Opens an existing regular file in an editor, for the project role only; anything else opens nothing. */
    private void openThePath(JsonNode path) {
        if (!"project".equals(role) || !path.isTextual()) {
            return;
        }
        Path file;
        try {
            file = Path.of(path.asText()).toAbsolutePath().normalize();
        } catch (InvalidPathException notAPath) {
            return;
        }
        if (!Files.isRegularFile(file)) {
            return;
        }
        URI uri = file.toUri();
        PlatformUI.getWorkbench().getDisplay().asyncExec(() -> openTheFile(uri));
    }

    /** Opens the file at the URI in an editor of the active window's active page, if there is one. */
    private static void openTheFile(URI uri) {
        IWorkbenchWindow window = PlatformUI.getWorkbench().getActiveWorkbenchWindow();
        if (window == null || window.getActivePage() == null) {
            return;
        }
        try {
            IDE.openEditorOnFileStore(window.getActivePage(), EFS.getLocalFileSystem().getStore(uri));
        } catch (PartInitException cannotOpen) {
            // the editor did not open and the error is in the workbench's own log
        }
    }

    @Override
    public void setFocus() {
        if (page != null) {
            page.setFocus();
        }
    }

    @Override
    public void dispose() {
        ChatHost.panelLeft(role);
        super.dispose();
    }
}
