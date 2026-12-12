package org.jawata.eclipse.host;

import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.Optional;

import org.eclipse.core.runtime.preferences.IEclipsePreferences;

/**
 * The plans folder this Eclipse workspace keeps (Sprint 28k, Stage 25o). It is stored in the workspace's plug-in preferences under
 * {@link #KEY} and takes effect when Eclipse is restarted. Its key must equal org.jawata.mcp.engine.SettingKeys.PLANS_FOLDER.name()
 * from engine v4.6.38 on; the pinned engine 4.6.10 has no such key, so a value stored here is read back but not yet used by the engine.
 */
public final class PlansFolderSetting {

    /** The preference key, the same name the engine gives its plans folder from v4.6.38 on. */
    public static final String KEY = "jawata.plans.folder";

    private final IEclipsePreferences workspace;
    private final IEclipsePreferences installation;

    /**
     * @param workspace    the plug-in's node for this workspace, where the value is kept
     * @param installation the plug-in's node in the installation's configuration scope, which must hold no value for {@link #KEY}
     */
    public PlansFolderSetting(IEclipsePreferences workspace, IEclipsePreferences installation) {
        this.workspace = workspace;
        this.installation = installation;
    }

    /**
     * Stores a folder as the plans folder. A refused folder stores nothing.
     *
     * @param path the folder the person chose
     * @return empty when the folder was stored, else a one-line reason it was refused or could not be saved
     */
    public Optional<String> choose(String path) {
        if (path == null || path.isBlank()) {
            return Optional.of("No folder was given.");
        }
        Path folder;
        try {
            folder = Path.of(path);
        } catch (InvalidPathException e) {
            return Optional.of("The path is not a valid folder path.");
        }
        if (!Files.exists(folder)) {
            return Optional.of("The folder " + path + " does not exist.");
        }
        if (!Files.isDirectory(folder)) {
            return Optional.of(path + " is not a folder.");
        }
        String stored = folder.toAbsolutePath().normalize().toString();
        IEclipsePreferences home = EclipseSettings.home(KEY, workspace, installation);
        home.put(KEY, stored);
        try {
            home.flush();
        } catch (Exception e) {
            return Optional.of("The folder could not be saved.");
        }
        return Optional.empty();
    }

    /** @return the stored plans folder, or empty when none is stored */
    public Optional<String> current() {
        return Optional.ofNullable(EclipseSettings.stored(KEY, workspace, installation));
    }

    /**
     * @param path the stored folder
     * @return the sentence shown after a choice
     */
    public static String confirmation(String path) {
        return "Plans folder set to " + path + ". It takes effect when Eclipse is restarted.";
    }
}
