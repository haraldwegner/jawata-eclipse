package org.jawata.eclipse.screens;

import org.eclipse.jface.resource.JFaceResources;
import org.eclipse.jface.util.IPropertyChangeListener;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.FontData;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Listener;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.themes.IThemeManager;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

/** The Eclipse theme as a screen needs it (Sprint 28k, Amendment 3): the colours and font of the surface the screen sits on, read from the widget and never assumed. */
final class ScreenTheme {

    private static final ObjectMapper JSON = new ObjectMapper();

    private ScreenTheme() {
    }

    /**
     * The theme as it is now. Must be called on the interface thread.
     *
     * @param surface the composite the screen is shown on
     * @return its colours and font, as JSON text
     */
    static String of(Composite surface) {
        return values(surface).toString();
    }

    /**
     * The event that tells an open screen the theme changed. Must be called on the interface thread.
     *
     * @param surface the composite the screen is shown on
     * @return the event, as JSON text
     */
    static String changed(Composite surface) {
        return values(surface).put("kind", "theme").toString();
    }

    private static ObjectNode values(Composite surface) {
        Color background = surface.getBackground();
        boolean dark = (background.getRed() * 299 + background.getGreen() * 587 + background.getBlue() * 114) / 1000 < 128;
        FontData font = JFaceResources.getDefaultFont().getFontData()[0];
        // the accent is the selection colour, the chat's accent too, so ticked boxes and focus follow the workbench's theme
        return JSON.createObjectNode().put("theme", dark ? "dark" : "light").put("background", hex(background)).put("foreground", hex(surface.getForeground()))
            .put("accent", hex(surface.getDisplay().getSystemColor(SWT.COLOR_LIST_SELECTION)))
            .put("font", "'" + font.getName().replace("'", "").replace("\"", "") + "', sans-serif").put("fontSize", font.getHeight() + "pt");
    }

    /** A colour as the chat writes it, so the chat and the screens read Eclipse's colours one way. */
    private static String hex(Color color) {
        return org.jawata.eclipse.chat.WidgetTheme.hex(color);
    }

    /**
     * Follows the workbench theme and the system's settings.
     *
     * @param display where to listen
     * @param changed told each time either changes
     * @return what stops the following
     */
    static Runnable watch(Display display, Runnable changed) {
        IPropertyChangeListener themeChanged = event -> changed.run();
        Listener settings = event -> changed.run();
        display.addListener(SWT.Settings, settings);
        IThemeManager manager = PlatformUI.isWorkbenchRunning() ? PlatformUI.getWorkbench().getThemeManager() : null;
        if (manager != null) {
            manager.addPropertyChangeListener(themeChanged);
        }
        return () -> {
            if (!display.isDisposed()) {
                display.removeListener(SWT.Settings, settings);
            }
            if (manager != null) {
                manager.removePropertyChangeListener(themeChanged);
            }
        };
    }
}
