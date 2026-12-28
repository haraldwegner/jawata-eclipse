package org.jawata.eclipse.screens;

import java.util.Map;

import org.eclipse.jface.util.IPropertyChangeListener;
import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Listener;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.themes.IThemeManager;
import org.jawata.eclipse.chat.ChatTheme;
import org.jawata.eclipse.chat.WidgetTheme;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

/** The Eclipse theme as a screen needs it (Sprint 28k, Amendment 3): the colours and font of the surface the screen sits on, read from the widget and never assumed. */
final class ScreenTheme {

    private static final ObjectMapper JSON = new ObjectMapper();

    /** The screen's theme keys and the chat's theme value each one is read from; the accent is the selection colour, as the chat's is. */
    private static final Map<String, ChatTheme.Value> THEME = Map.of(
            "background", ChatTheme.Value.BACKGROUND,
            "foreground", ChatTheme.Value.FOREGROUND,
            "accent", ChatTheme.Value.SELECTION_BACKGROUND,
            "font", ChatTheme.Value.DEFAULT_FONT,
            "fontSize", ChatTheme.Value.FONT_SIZE);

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
        var read = WidgetTheme.reader(surface);
        String background = read.apply(ChatTheme.Value.BACKGROUND);
        int red = Integer.parseInt(background.substring(1, 3), 16);
        int green = Integer.parseInt(background.substring(3, 5), 16);
        int blue = Integer.parseInt(background.substring(5, 7), 16);
        boolean dark = (red * 299 + green * 587 + blue * 114) / 1000 < 128;
        ObjectNode values = JSON.createObjectNode().put("theme", dark ? "dark" : "light");
        THEME.forEach((key, value) -> values.put(key, read.apply(value)));
        return values;
    }

    /**
     * Follows the workbench theme and the system's settings.
     *
     * @param surface the composite the screen is shown on, whose display is listened to
     * @param changed told each time either changes
     * @return what stops the following
     */
    static Runnable watch(Composite surface, Runnable changed) {
        var display = surface.getDisplay();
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
