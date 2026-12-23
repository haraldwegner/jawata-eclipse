package org.jawata.eclipse.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;

import org.eclipse.core.runtime.preferences.ConfigurationScope;
import org.eclipse.core.runtime.preferences.IEclipsePreferences;
import org.eclipse.core.runtime.preferences.InstanceScope;
import org.jawata.eclipse.host.EclipseEngine;
import org.jawata.eclipse.host.EclipseSettings;
import org.jawata.eclipse.host.PlansFolderSetting;
import org.jawata.mcp.engine.SettingKeys;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The plans folder setting: what is stored, where, and what is refused (Sprint 28k, Stage 25o). */
public class PlansFolderSettingTest {

    private static final String KEY = PlansFolderSetting.KEY;

    @TempDir
    Path tmp;

    private IEclipsePreferences instance;
    private IEclipsePreferences configuration;

    @BeforeEach
    void forgetBefore() throws Exception {
        instance = InstanceScope.INSTANCE.getNode(EclipseEngine.PLUGIN_ID);
        configuration = ConfigurationScope.INSTANCE.getNode(EclipseEngine.PLUGIN_ID);
        forget();
    }

    @AfterEach
    void forgetAfter() throws Exception {
        forget();
    }

    private void forget() throws Exception {
        instance.remove(KEY);
        configuration.remove(KEY);
        instance.flush();
        configuration.flush();
    }

    private PlansFolderSetting setting() {
        return new PlansFolderSetting(instance, configuration);
    }

    private void assertNothingStored() {
        assertNull(instance.get(KEY, null));
        assertNull(configuration.get(KEY, null));
    }

    private static void assertOneLineReason(Optional<String> reason) {
        assertTrue(reason.isPresent());
        assertFalse(reason.get().isEmpty());
        assertFalse(reason.get().contains("\n"));
    }

    @Test
    void storedPathIsReadBackThroughEclipseSettingsUnderThePlansFolderKey() throws Exception {
        Path folder = Files.createDirectories(tmp.resolve("plans"));
        Files.createDirectories(tmp.resolve("sub"));
        Path dotted = tmp.resolve("sub").resolve("..").resolve("plans");
        assertTrue(setting().choose(dotted.toString()).isEmpty());
        String expected = folder.toAbsolutePath().normalize().toString();
        String read = new EclipseSettings(instance, configuration, Map.of(), key -> null, key -> null).get(KEY).orElse(null);
        assertEquals(expected, read);
        assertEquals("jawata.plans.folder", KEY);
    }

    @Test
    void plansFolderKeyIsTheEnginesSettingKey() throws Exception {
        // read through reflection: KEY is a compile-time constant and javac would copy its value into this class
        Object eclipseKey = PlansFolderSetting.class.getField("KEY").get(null);
        assertEquals(SettingKeys.PLANS_FOLDER.name(), eclipseKey,
            "the Eclipse key " + eclipseKey + " is not the engine's setting key " + SettingKeys.PLANS_FOLDER.name());
    }

    @Test
    void confirmationNamesThePathAndTheRestart() {
        String path = tmp.resolve("plans").toString();
        assertEquals("Plans folder set to " + path + ". It takes effect when Eclipse is restarted.",
            PlansFolderSetting.confirmation(path));
    }

    @Test
    void refusesNull() throws Exception {
        assertOneLineReason(setting().choose(null));
        assertNothingStored();
    }

    @Test
    void refusesBlank() throws Exception {
        assertOneLineReason(setting().choose("   "));
        assertNothingStored();
    }

    @Test
    void refusesAFolderThatDoesNotExist() throws Exception {
        assertOneLineReason(setting().choose(tmp.resolve("missing").toString()));
        assertNothingStored();
    }

    @Test
    void refusesAFileThatIsNotAFolder() throws Exception {
        Path file = Files.writeString(tmp.resolve("notes.txt"), "not a folder");
        assertOneLineReason(setting().choose(file.toString()));
        assertNothingStored();
    }

    @Test
    void acceptsAFolderThatIsNotAGitRepository() throws Exception {
        Path plain = Files.createDirectories(tmp.resolve("plain"));
        assertTrue(setting().choose(plain.toString()).isEmpty());
    }

    @Test
    void theValueSitsInTheWorkspaceNodeAndTheConfigurationNodeHoldsNone() throws Exception {
        Path folder = Files.createDirectories(tmp.resolve("plans"));
        assertTrue(setting().choose(folder.toString()).isEmpty());
        assertEquals(folder.toAbsolutePath().normalize().toString(), instance.get(KEY, null));
        assertNull(configuration.get(KEY, null));
        assertFalse(EclipseSettings.MACHINE_WIDE.contains(KEY));
    }
}
