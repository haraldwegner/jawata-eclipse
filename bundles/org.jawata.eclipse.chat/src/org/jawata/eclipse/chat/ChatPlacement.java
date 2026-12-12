package org.jawata.eclipse.chat;

import java.io.IOException;
import java.util.Map;

import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.Platform;
import org.eclipse.core.runtime.Status;
import org.eclipse.swt.widgets.Composite;
import org.osgi.framework.Bundle;
import org.osgi.framework.FrameworkUtil;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * What the chat is wherever Eclipse places it (plan Stage 23, spec D10; plan 28k, Stage 25p, step S4): one {@link ChatPage} in the role
 * {@code chat}, built in the composite a view or an editor gives it, that joins the workbench's {@link ChatCore} as a panel. The core and
 * its one {@link ChatHost} belong to the workbench, not to this placement: closing the placement leaves the core and ends nothing of it.
 */
final class ChatPlacement {

    private static final String ROLE = "chat";

    private final ChatPage page;
    private final ObjectMapper json = new ObjectMapper();

    /**
     * @param parent the composite of the view or editor that shows the chat
     */
    ChatPlacement(Composite parent) {
        page = new ChatPage(parent, ChatPage.panelUrl(ROLE));
        page.setHandler(this::handle);
    }

    /** Answers one call from this panel page: the theme, the page's joining, what it asks, and the clipboard's picture. */
    private String handle(String call) {
        try {
            JsonNode op = json.readTree(call);
            return switch (op.path("op").asText()) {
                case "theme" -> json.writeValueAsString(Map.of("css", WidgetTheme.css(page)));
                case "panelReady" -> {
                    ChatCore.panelJoined(ROLE, page);
                    yield null;
                }
                case "fromPanel" -> {
                    ChatCore.panelAsked(ROLE, op.path("intent"));
                    yield null;
                }
                case "clipboardPicture" -> ChatCore.clipboardPicture(page.getDisplay());
                default -> {
                    log("The chat page sent a call this view does not know: " + call);
                    yield null;
                }
            };
        } catch (IOException unreadable) {
            log("The chat page sent a call this view cannot read: " + unreadable.getMessage());
            return null;
        }
    }

    ChatPage page() {
        return page;
    }

    /**
     * The host of the workbench's core, which serves this page and keeps running when it closes.
     *
     * @return the core's one host
     */
    ChatHost host() {
        return ChatCore.get().host();
    }

    /** Gives the chat the keyboard focus, after bringing it up to date with a theme that may have changed while it was hidden. */
    void focus() {
        host().refreshTheme();
        page.setFocus();
    }

    /** Leaves the core when the part that holds this page closes: the core, its host and its agent go on. */
    void close() {
        ChatCore.panelLeft(ROLE);
    }

    static void log(String message) {
        Bundle bundle = FrameworkUtil.getBundle(ChatPlacement.class);
        Platform.getLog(bundle).log(new Status(IStatus.INFO, bundle.getSymbolicName(), message));
    }
}
