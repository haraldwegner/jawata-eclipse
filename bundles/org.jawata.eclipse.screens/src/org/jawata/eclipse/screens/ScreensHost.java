package org.jawata.eclipse.screens;

import java.util.function.Function;

import org.eclipse.swt.SWT;
import org.eclipse.swt.SWTException;
import org.eclipse.swt.widgets.Composite;
import org.jawata.eclipse.chat.ChatPage;

/**
 * One web screen of jawata inside Eclipse (Sprint 28k, Amendment 3, Stage 25f): the chat's own page widget with its bridge, and nothing of
 * the engine, so a screen reaches the engine only as JSON text. The dependency runs from screens to chat and never the reverse.
 */
public final class ScreensHost {

    private final ChatPage page;

    /**
     * Shows a screen.
     *
     * @param parent where the screen is shown
     * @param url    the page's address
     * @param calls  answers one call from the page, given and returned as JSON text; null means the answer follows later through {@link #deliver}
     */
    public ScreensHost(Composite parent, String url, Function<String, String> calls) {
        page = new ChatPage(parent, url);
        page.setHandler(calls);
    }

    /** The widget showing the screen. */
    public Composite control() {
        return page;
    }

    /**
     * Tells the page something. May be called from any thread. An answer that arrives after the screen closed goes nowhere: the widget
     * refuses it as disposed, measured at C25c, and that case and no other is dropped here.
     *
     * @param message one event as JSON text
     */
    public void deliver(String message) {
        try {
            page.deliver(message);
        } catch (SWTException refused) {
            if (refused.code != SWT.ERROR_WIDGET_DISPOSED) {
                throw refused;
            }
        }
    }
}
