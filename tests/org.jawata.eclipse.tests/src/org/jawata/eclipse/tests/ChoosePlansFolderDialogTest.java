package org.jawata.eclipse.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.eclipse.core.runtime.preferences.ConfigurationScope;
import org.eclipse.core.runtime.preferences.IEclipsePreferences;
import org.eclipse.core.runtime.preferences.InstanceScope;
import org.jawata.eclipse.host.EclipseEngine;
import org.jawata.eclipse.host.PlansFolderSetting;
import org.jawata.eclipse.preferences.ChoosePlansFolderHandler;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The dialog branch of the choose-plans-folder command, driven through a recording fake (Sprint 28k, Stage 25p). */
public class ChoosePlansFolderDialogTest {

    private static final String KEY = PlansFolderSetting.KEY;
    private static final String TITLE = "Choose plans folder";

    @TempDir
    Path tmp;

    private IEclipsePreferences instance;
    private IEclipsePreferences configuration;

    /** A Dialogs that returns a configured pick and records every call. */
    static final class RecordingDialogs implements ChoosePlansFolderHandler.Dialogs {

        private final Optional<String> picked;
        final List<String> pickTitles = new ArrayList<>();
        final List<Optional<String>> pickStartAts = new ArrayList<>();
        final List<String> errorTitles = new ArrayList<>();
        final List<String> errorTexts = new ArrayList<>();
        final List<String> infoTitles = new ArrayList<>();
        final List<String> infoTexts = new ArrayList<>();

        RecordingDialogs(Optional<String> picked) {
            this.picked = picked;
        }

        @Override
        public Optional<String> pick(String title, Optional<String> startAt) {
            pickTitles.add(title);
            pickStartAts.add(startAt);
            return picked;
        }

        @Override
        public void showError(String title, String text) {
            errorTitles.add(title);
            errorTexts.add(text);
        }

        @Override
        public void showInformation(String title, String text) {
            infoTitles.add(title);
            infoTexts.add(text);
        }
    }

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

    private ChoosePlansFolderHandler handler() {
        return new ChoosePlansFolderHandler();
    }

    @Test
    void cancelStoresNothingAndShowsNoBox() throws Exception {
        RecordingDialogs dialogs = new RecordingDialogs(Optional.empty());
        Object result = handler().chooseWith(setting(), dialogs);
        assertNull(result);
        assertNull(instance.get(KEY, null));
        assertNull(configuration.get(KEY, null));
        assertTrue(dialogs.errorTexts.isEmpty(), "a cancelled dialog shows no error box");
        assertTrue(dialogs.infoTexts.isEmpty(), "a cancelled dialog shows no information box");
    }

    @Test
    void pickedFolderIsStoredAndConfirmedOnce() throws Exception {
        Path folder = Files.createDirectories(tmp.resolve("plans"));
        String expected = folder.toAbsolutePath().normalize().toString();
        RecordingDialogs dialogs = new RecordingDialogs(Optional.of(folder.toString()));
        Object result = handler().chooseWith(setting(), dialogs);
        assertNull(result);
        assertEquals(Optional.of(expected), setting().current());
        assertEquals(expected, instance.get(KEY, null));
        assertNull(configuration.get(KEY, null));
        assertTrue(dialogs.errorTexts.isEmpty(), "a stored folder shows no error box");
        assertEquals(1, dialogs.infoTexts.size(), "a stored folder shows exactly one information box");
        assertEquals(PlansFolderSetting.confirmation(expected), dialogs.infoTexts.get(0));
        assertTrue(dialogs.infoTexts.get(0).contains(expected));
        assertTrue(dialogs.infoTexts.get(0).contains("takes effect when Eclipse is restarted"));
    }

    @Test
    void refusedFolderShowsOneErrorAndStoresNothing() throws Exception {
        Path missing = tmp.resolve("missing");
        RecordingDialogs dialogs = new RecordingDialogs(Optional.of(missing.toString()));
        Object result = handler().chooseWith(setting(), dialogs);
        assertNull(result);
        assertEquals(1, dialogs.errorTexts.size(), "a refused folder shows exactly one error box");
        assertEquals("The folder " + missing + " does not exist.", dialogs.errorTexts.get(0));
        assertTrue(dialogs.infoTexts.isEmpty(), "a refused folder shows no information box");
        assertNull(instance.get(KEY, null));
        assertNull(configuration.get(KEY, null));
    }

    @Test
    void theFolderDialogCarriesTheTitleAndTheBoxesCarryIt() throws Exception {
        Path folder = Files.createDirectories(tmp.resolve("titled"));
        RecordingDialogs dialogs = new RecordingDialogs(Optional.of(folder.toString()));
        handler().chooseWith(setting(), dialogs);
        assertEquals(List.of(TITLE), dialogs.pickTitles);
        assertEquals(List.of(TITLE), dialogs.infoTitles);
        RecordingDialogs refused = new RecordingDialogs(Optional.of(tmp.resolve("gone").toString()));
        handler().chooseWith(setting(), refused);
        assertEquals(List.of(TITLE), refused.pickTitles);
        assertEquals(List.of(TITLE), refused.errorTitles);
    }

    @Test
    void theErrorAndInformationTextsAreTheLiteralSentences() throws Exception {
        Path folder = Files.createDirectories(tmp.resolve("literal"));
        String stored = folder.toAbsolutePath().normalize().toString();
        RecordingDialogs ok = new RecordingDialogs(Optional.of(folder.toString()));
        handler().chooseWith(setting(), ok);
        assertEquals(1, ok.infoTexts.size(), "a stored folder shows exactly one information box");
        assertEquals("Plans folder set to " + stored + ". It takes effect when Eclipse is restarted.",
            ok.infoTexts.get(0));
        Path missing = tmp.resolve("absent");
        RecordingDialogs refused = new RecordingDialogs(Optional.of(missing.toString()));
        handler().chooseWith(setting(), refused);
        assertEquals(1, refused.errorTexts.size(), "a refused folder shows exactly one error box");
        assertEquals("The folder " + missing + " does not exist.", refused.errorTexts.get(0));
    }

    @Test
    void theStartAtOfTheFolderDialogIsTheStoredFolderWhenOneIsStored() throws Exception {
        Path folder = Files.createDirectories(tmp.resolve("remembered"));
        String stored = folder.toAbsolutePath().normalize().toString();
        instance.put(KEY, stored);
        RecordingDialogs dialogs = new RecordingDialogs(Optional.empty());
        handler().chooseWith(setting(), dialogs);
        assertEquals(List.of(Optional.of(stored)), dialogs.pickStartAts);
    }

    @Test
    void theStartAtOfTheFolderDialogIsEmptyWhenNothingIsStored() throws Exception {
        RecordingDialogs dialogs = new RecordingDialogs(Optional.empty());
        handler().chooseWith(setting(), dialogs);
        assertEquals(List.of(Optional.empty()), dialogs.pickStartAts);
    }
}
