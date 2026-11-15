package org.jawata.eclipse.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import org.eclipse.core.runtime.preferences.IEclipsePreferences;
import org.eclipse.core.runtime.preferences.InstanceScope;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.PlatformUI;
import org.jawata.eclipse.preferences.MemoryPreferencePage;
import org.jawata.mcp.engine.SettingKeys;
import org.junit.jupiter.api.Test;

/**
 * Plan Stage 25k (ux report section 5): the memory settings on their own page, in the report's order and in words, with Apply storing what the
 * engine reads; the store says a change waits for a restart.
 */
public class MemoryPreferencePageTest {

    private static final String PLUGIN = "org.jawata.eclipse";
    private static final List<String> SIX = List.of(SettingKeys.MEMORY_ROOTS.name(), SettingKeys.EXPERIENCE_STORE.name(), SettingKeys.BACKUPS_DEPTH.name(),
        SettingKeys.BACKUPS_SCHEDULED_DEPTH.name(), SettingKeys.STORIES_DIR.name(), SettingKeys.TRANSCRIPT_ENABLED.name());

    private record Opened(MemoryPreferencePage page, Shell shell) {
    }

    private static Opened open() {
        AtomicReference<Opened> opened = new AtomicReference<>();
        Display.getDefault().syncExec(() -> {
            MemoryPreferencePage page = new MemoryPreferencePage();
            page.init(PlatformUI.getWorkbench());
            Shell shell = new Shell(Display.getDefault());
            page.createControl(shell);
            opened.set(new Opened(page, shell));
        });
        return opened.get();
    }

    private static void onUserInterface(Runnable work) {
        Display.getDefault().syncExec(work);
    }

    @Test
    public void theSixMemorySettingsAreShownInTheUxReportsOrderInWords() {
        Opened opened = open();
        try {
            assertEquals(SIX, opened.page().shownSettings());
            AtomicReference<List<String>> labels = new AtomicReference<>();
            AtomicReference<String> storeTip = new AtomicReference<>();
            onUserInterface(() -> {
                labels.set(wordsOn(opened.shell()));
                storeTip.set(opened.page().fieldFor(SettingKeys.EXPERIENCE_STORE.name()).control().getToolTipText());
            });
            assertTrue(labels.get().containsAll(List.of("Folders to load memory from", "Store", "Backup copies", "Daily backup copies",
                "Story export folder", "Keep the discussion so it can be recalled")), labels.get().toString());
            assertTrue(labels.get().stream().noneMatch(words -> words.startsWith("jawata.")), "no label is a dotted key: " + labels.get());
            assertTrue(storeTip.get().contains("A change takes effect when Eclipse restarts.") && storeTip.get().contains("Setting: jawata.experience.store."),
                storeTip.get());
        } finally {
            onUserInterface(opened.shell()::dispose);
        }
    }

    @Test
    public void applyStoresWhatThePageHolds() throws Exception {
        IEclipsePreferences node = InstanceScope.INSTANCE.getNode(PLUGIN);
        Opened opened = open();
        try {
            onUserInterface(() -> {
                Combo store = (Combo) opened.page().fieldFor(SettingKeys.EXPERIENCE_STORE.name()).control();
                assertEquals("shared, one store for your whole user (default)", store.getText(), "nothing stored shows the default");
                store.select(1);
                opened.page().fieldFor(SettingKeys.MEMORY_ROOTS.name()).show("/one" + File.pathSeparator + "/two");
                opened.page().fieldFor(SettingKeys.BACKUPS_DEPTH.name()).show("4");
                opened.page().fieldFor(SettingKeys.TRANSCRIPT_ENABLED.name()).show("false");
                opened.page().performOk();
            });
            assertEquals("workspace", node.get(SettingKeys.EXPERIENCE_STORE.name(), null));
            assertEquals("/one" + File.pathSeparator + "/two", node.get(SettingKeys.MEMORY_ROOTS.name(), null));
            assertEquals("4", node.get(SettingKeys.BACKUPS_DEPTH.name(), null));
            assertEquals("false", node.get(SettingKeys.TRANSCRIPT_ENABLED.name(), null), "unticked, the discussion is not kept");
            assertNull(node.get(SettingKeys.STORIES_DIR.name(), null), "an empty field stores nothing");
        } finally {
            SIX.forEach(node::remove);
            node.flush();
            onUserInterface(opened.shell()::dispose);
        }
    }

    private static List<String> wordsOn(org.eclipse.swt.widgets.Control control) {
        List<String> words = new java.util.ArrayList<>();
        if (control instanceof org.eclipse.swt.widgets.Label label) {
            words.add(label.getText());
        }
        if (control instanceof org.eclipse.swt.widgets.Button button && (button.getStyle() & org.eclipse.swt.SWT.CHECK) != 0) {
            words.add(button.getText());
        }
        if (control instanceof org.eclipse.swt.widgets.Composite composite) {
            for (org.eclipse.swt.widgets.Control child : composite.getChildren()) {
                words.addAll(wordsOn(child));
            }
        }
        return words;
    }
}
