package org.jawata.eclipse.preferences;

import java.util.Map;

import org.eclipse.core.runtime.preferences.ConfigurationScope;
import org.eclipse.core.runtime.preferences.IEclipsePreferences;
import org.eclipse.core.runtime.preferences.InstanceScope;
import org.jawata.eclipse.host.EclipseSettings;
import org.osgi.service.prefs.BackingStoreException;

/**
 * Where jawata's preference pages read and store the engine's settings (Sprint 28k, Amendment 3, Stage 25k): the plug-in's Eclipse preferences
 * of this workspace and of this installation, with {@link EclipseSettings#stored} and {@link EclipseSettings#home} deciding which holds a
 * setting, the same rule the engine reads them by.
 */
final class PluginSettings {

    private static final String PLUGIN_ID = "org.jawata.eclipse";

    private PluginSettings() {
    }

    /**
     * What a page shows for a setting: its stored value, or empty when none is set.
     *
     * @param key the setting
     * @return the value
     */
    static String read(String key) {
        String stored = EclipseSettings.stored(key, InstanceScope.INSTANCE.getNode(PLUGIN_ID), ConfigurationScope.INSTANCE.getNode(PLUGIN_ID));
        return stored == null ? "" : stored;
    }

    /**
     * Stores what a page holds; an empty value removes the setting, so its default applies.
     *
     * @param values the values by setting
     * @throws BackingStoreException when Eclipse cannot save them
     */
    static void write(Map<String, String> values) throws BackingStoreException {
        IEclipsePreferences workspace = InstanceScope.INSTANCE.getNode(PLUGIN_ID);
        IEclipsePreferences installation = ConfigurationScope.INSTANCE.getNode(PLUGIN_ID);
        values.forEach((key, value) -> {
            IEclipsePreferences home = EclipseSettings.home(key, workspace, installation);
            if (home != workspace) {
                // a machine-wide value lives in one place only: a copy stored per workspace by an earlier version is dropped
                workspace.remove(key);
            }
            if (value.isEmpty()) {
                home.remove(key);
            } else {
                home.put(key, value);
            }
        });
        workspace.flush();
        installation.flush();
    }
}
