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
            // the set is the engine's (MEMORY_SCREEN), the order the page's: a memory setting the engine gains turns this red until it is placed
            List<String> engines = SettingKeys.all().stream().filter(key -> key.audience() == org.jawata.mcp.engine.SettingKey.Audience.MEMORY_SCREEN)
                .map(org.jawata.mcp.engine.SettingKey::name).toList();
            assertEquals(java.util.Set.copyOf(engines), java.util.Set.copyOf(SIX), "the page holds the engine's memory settings and no others");
            assertEquals(engines.size(), SIX.size(), "each once");
            assertEquals(SIX, MemoryPreferencePage.ORDER.stream().map(org.jawata.mcp.engine.SettingKey::name).toList(), "in the page's own order");
            AtomicReference<List<String>> labels = new AtomicReference<>();
            AtomicReference<String> storeTip = new AtomicReference<>();
            AtomicReference<String> foldersTip = new AtomicReference<>();
            onUserInterface(() -> {
                labels.set(wordsOn(opened.shell()));
                storeTip.set(opened.page().fieldFor(SettingKeys.EXPERIENCE_STORE.name()).control().getToolTipText());
                foldersTip.set(opened.page().fieldFor(SettingKeys.MEMORY_ROOTS.name()).control().getToolTipText());
            });
            assertTrue(foldersTip.get().contains("nothing else is discovered"), "set folders replace what is found on its own: " + foldersTip.get());
            assertTrue(labels.get().containsAll(List.of("Folders to load memory from", "Store", "Backup copies", "Daily backup copies",
                "Story export folder", "Keep the discussion so it can be recalled")), labels.get().toString());
            assertTrue(labels.get().stream().noneMatch(words -> words.startsWith("jawata.")), "no label is a dotted key: " + labels.get());
            assertTrue(storeTip.get().contains("A change takes effect when Eclipse restarts.") && storeTip.get().contains("Setting: jawata.experience.store."),
                storeTip.get());
            AtomicReference<Boolean> kept = new AtomicReference<>();
            AtomicReference<String> stored = new AtomicReference<>();
            onUserInterface(() -> {
                kept.set(((org.eclipse.swt.widgets.Button) opened.page().fieldFor(SettingKeys.TRANSCRIPT_ENABLED.name()).control()).getSelection());
                stored.set(org.eclipse.core.runtime.preferences.InstanceScope.INSTANCE.getNode(PLUGIN).get(SettingKeys.TRANSCRIPT_ENABLED.name(), "(none)"));
            });
            assertTrue(kept.get(), "with nothing stored (" + stored.get() + ") the box shows the engine's default, on");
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
            // and the running engine reads them where it reads every setting
            org.jawata.eclipse.host.EclipseEngine engine = Await.found("the workbench started the engine", org.jawata.eclipse.host.EngineStartup::running);
            java.util.function.Function<org.jawata.mcp.engine.SettingKey, java.util.Optional<String>> read = key -> engine.engine().orElseThrow().host()
                .settings().get(key.name());
            assertEquals(java.util.Optional.of("workspace"), read.apply(SettingKeys.EXPERIENCE_STORE), "the engine reads the store chosen here");
            assertEquals(java.util.Optional.of("/one" + File.pathSeparator + "/two"), read.apply(SettingKeys.MEMORY_ROOTS), "and the folders");
            assertEquals(java.util.Optional.of("4"), read.apply(SettingKeys.BACKUPS_DEPTH), "and the copies kept");
            assertEquals(java.util.Optional.of("false"), read.apply(SettingKeys.TRANSCRIPT_ENABLED), "and that the discussion is not kept");
            assertEquals(java.util.Optional.empty(), read.apply(SettingKeys.STORIES_DIR), "and nothing for the empty field");
        } finally {
            SIX.forEach(node::remove);
            node.flush();
            onUserInterface(opened.shell()::dispose);
        }
    }

    @Test
    public void thePageIsRendered() throws Exception {
        Opened opened = open();
        java.nio.file.Path picture = java.nio.file.Path.of(System.getProperty("jawata.ux.dir", System.getProperty("java.io.tmpdir")), "memory-page.png");
        java.nio.file.Files.createDirectories(picture.getParent());
        try {
            onUserInterface(() -> {
                opened.shell().setLayout(new org.eclipse.swt.layout.FillLayout());
                opened.shell().setSize(640, 480);
                opened.shell().open();
                opened.shell().layout(true, true);
                // let the page paint before it is copied: an empty event queue is not a painted page (a checkbox showed unticked while ticked)
                long until = System.currentTimeMillis() + 1500;
                while (System.currentTimeMillis() < until) {
                    if (!opened.shell().getDisplay().readAndDispatch()) {
                        opened.shell().getDisplay().sleep();
                    }
                }
                org.eclipse.swt.graphics.Image image = new org.eclipse.swt.graphics.Image(opened.shell().getDisplay(), opened.shell().getBounds());
                org.eclipse.swt.graphics.GC gc = new org.eclipse.swt.graphics.GC(opened.shell().getDisplay());
                gc.copyArea(image, opened.shell().getBounds().x, opened.shell().getBounds().y);
                gc.dispose();
                org.eclipse.swt.graphics.ImageLoader loader = new org.eclipse.swt.graphics.ImageLoader();
                loader.data = new org.eclipse.swt.graphics.ImageData[] {image.getImageData()};
                loader.save(picture.toString(), org.eclipse.swt.SWT.IMAGE_PNG);
                image.dispose();
            });
            assertTrue(java.nio.file.Files.size(picture) > 0, "a picture of the page was saved at " + picture);
            System.out.println("jawata-ux picture " + picture);
            onUserInterface(() -> System.out.println("jawata-ux discussion box ticked="
                + ((org.eclipse.swt.widgets.Button) opened.page().fieldFor(SettingKeys.TRANSCRIPT_ENABLED.name()).control()).getSelection() + " stored="
                + org.eclipse.core.runtime.preferences.InstanceScope.INSTANCE.getNode(PLUGIN).get(SettingKeys.TRANSCRIPT_ENABLED.name(), "(none)")));
        } finally {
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
