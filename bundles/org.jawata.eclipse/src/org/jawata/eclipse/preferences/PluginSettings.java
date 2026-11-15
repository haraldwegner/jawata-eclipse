package org.jawata.eclipse.preferences;

import java.util.Map;

import org.eclipse.core.runtime.preferences.ConfigurationScope;
import org.eclipse.core.runtime.preferences.IEclipsePreferences;
import org.eclipse.core.runtime.preferences.InstanceScope;
import org.jawata.eclipse.host.EclipseSettings;
import org.osgi.service.prefs.BackingStoreException;

/**
 * Where jawata's preference pages read and store the engine's settings (Sprint 28k, Amendment 3, Stage 25k): a machine-wide setting once for
 * the Eclipse installation, every other one per workspace, both as the plug-in's Eclipse preferences, which is where the engine reads them.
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
        IEclipsePreferences chosen = InstanceScope.INSTANCE.getNode(PLUGIN_ID);
        // a machine-wide value is read from the installation's node; one stored per workspace before that is still shown until it is saved again
        return EclipseSettings.MACHINE_WIDE.contains(key) ? ConfigurationScope.INSTANCE.getNode(PLUGIN_ID).get(key, chosen.get(key, ""))
            : chosen.get(key, "");
    }

    /**
     * Stores what a page holds; an empty value removes the setting, so its default applies.
     *
     * @param values the values by setting
     * @throws BackingStoreException when Eclipse cannot save them
     */
    static void write(Map<String, String> values) throws BackingStoreException {
        IEclipsePreferences chosen = InstanceScope.INSTANCE.getNode(PLUGIN_ID);
        IEclipsePreferences shared = ConfigurationScope.INSTANCE.getNode(PLUGIN_ID);
        values.forEach((key, value) -> {
            IEclipsePreferences home = EclipseSettings.MACHINE_WIDE.contains(key) ? shared : chosen;
            if (home != chosen) {
                // a machine-wide value lives in one place only: a copy stored per workspace by an earlier version is dropped
                chosen.remove(key);
            }
            if (value.isEmpty()) {
                home.remove(key);
            } else {
                home.put(key, value);
            }
        });
        chosen.flush();
        shared.flush();
    }
}
