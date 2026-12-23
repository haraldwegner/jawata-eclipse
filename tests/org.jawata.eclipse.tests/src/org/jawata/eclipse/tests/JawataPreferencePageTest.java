package org.jawata.eclipse.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import org.eclipse.core.resources.IProject;
import org.eclipse.core.runtime.preferences.InstanceScope;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.PlatformUI;
import org.jawata.eclipse.host.EclipseEngine;
import org.jawata.eclipse.host.EngineStartup;
import org.jawata.eclipse.preferences.JawataPreferencePage;
import org.jawata.mcp.engine.SettingKey;
import org.jawata.mcp.engine.SettingKeys;
import org.jawata.spi.host.McpEndpoint;
import org.junit.jupiter.api.Test;

/**
 * Plan Stage 17, spec D5: "every setting is on Eclipse's preference pages", and a value typed there is what the engine reads. The
 * page is opened in the running workbench, as the preferences dialog opens it, and compared with the engine's own list of settings;
 * a value typed into it and saved reaches a tool answer a client can read. Stage 25k: each label is in words, never a dotted key, and a
 * setting that is on or off is a checkbox.
 */
public class JawataPreferencePageTest {

    private static final String PLUGIN = "org.jawata.eclipse";

    /** A page created on the user-interface thread, with the shell it sits in, which the caller disposes. */
    private record Opened(JawataPreferencePage page, Shell shell) {
    }

    private static Opened open() {
        Display display = PlatformUI.getWorkbench().getDisplay();
        AtomicReference<Opened> opened = new AtomicReference<>();
        display.syncExec(() -> {
            JawataPreferencePage page = new JawataPreferencePage();
            page.init(PlatformUI.getWorkbench());
            Shell shell = new Shell(display);
            page.createControl(shell);
            opened.set(new Opened(page, shell));
        });
        return opened.get();
    }

    private static void onUserInterface(Runnable work) {
        PlatformUI.getWorkbench().getDisplay().syncExec(work);
    }

    /** Every label and checkbox text on the page, as the person reads them. */
    private static List<String> wordsShown(Control control) {
        List<String> words = new ArrayList<>();
        if (control instanceof Label label && !label.getText().isBlank() && !label.getText().contains(" Default: ")) {
            words.add(label.getText());
        }
        if (control instanceof Button button) {
            words.add(button.getText());
        }
        if (control instanceof Composite composite) {
            for (Control child : composite.getChildren()) {
                words.addAll(wordsShown(child));
            }
        }
        return words;
    }

    @Test
    public void everySettingAPersonCanChangeIsOnThePageAndNoOtherIs() {
        Opened opened = open();
        try {
            // the ones the launcher sets or that are experiments (his ruling of 2026-10-28), the three seat settings and the six memory settings
            // that have pages of their own (28h S18a, 28k Stages 25j and 25k), the switch that seals the seats in the engine (28k Stage 25b),
            // the three whose own words say they are not the person's here (28k Stage 25k), and the plans folder the host sets (28k Stage 25o: the Choose plans folder command), in the engine's order
            List<String> launcherOnes = List.of("jawata.backups.depth", "jawata.backups.scheduled.depth", "jawata.stories.dir",
                "jawata.transcript.enabled", "jawata.experience.store", "jawata.project.path", "jawata.memory.roots", "jawata.tools.dir",
                "jawata.engine.notes.dir", "jawata.dist.root", "jawata.workspace.root", "jawata.embed.symptoms", "jawata.seats.off",
                "jawata.seats.brains", "jawata.seats.workflow", "jawata.seats.sealed", "jawata.plans.folder");
            List<String> registry = SettingKeys.all().stream().map(SettingKey::name).toList();
            assertTrue(registry.containsAll(launcherOnes), "the engine still has them, so their names here are right: " + registry);
            // the engine says who each setting is for; these are exactly the ones it does not mark for the person
            assertEquals(launcherOnes, SettingKeys.all().stream().filter(k -> k.audience() != SettingKey.Audience.PERSON).map(SettingKey::name).toList(),
                "the engine marks these as not for the person, and no other");
            List<String> offered = SettingKeys.all().stream().filter(k -> k.audience() == SettingKey.Audience.PERSON).map(SettingKey::name).toList();
            assertEquals(registry.stream().filter(k -> !launcherOnes.contains(k)).toList(), offered, "so the settings meant for the person are all but those");
            assertEquals(offered, opened.page().shownKeys(), "and the page shows exactly the settings meant for the person, in the engine's order");
            assertTrue(offered.stream().allMatch(k -> opened.page().fieldFor(k) != null && !opened.page().fieldFor(k).control().isDisposed()),
                "and each of them has a live field to type into, not only a name in a list");
            assertTrue(launcherOnes.stream().allMatch(k -> opened.page().fieldFor(k) == null), "and those have no field on this page");
        } finally {
            onUserInterface(opened.shell()::dispose);
        }
    }

    /** Stage 25k (ux report section 5): the label is the words a person uses, with the dotted key in the mouseover, and on or off is a checkbox. */
    @Test
    public void noLabelIsADottedKeyAndEverySettingHasWords() {
        Opened opened = open();
        try {
            List<SettingKey> offered = JawataPreferencePage.offeredToThePerson(SettingKeys.all());
            assertTrue(offered.stream().noneMatch(key -> SettingKeys.labelOf(key).equals(key.name())),
                "every setting the page offers has the engine's words: " + offered.stream().filter(key -> SettingKeys.labelOf(key).equals(key.name()))
                    .map(SettingKey::name).toList());
            AtomicReference<List<String>> shown = new AtomicReference<>();
            onUserInterface(() -> shown.set(wordsShown(opened.page().getControl())));
            assertTrue(shown.get().stream().noneMatch(words -> words.startsWith("jawata.")), "no label is a dotted key: " + shown.get());
            assertTrue(shown.get().contains("Seconds a health check waits for the workspace"), shown.get().toString());

            AtomicReference<String> tip = new AtomicReference<>();
            AtomicReference<Boolean> isBox = new AtomicReference<>();
            onUserInterface(() -> {
                tip.set(opened.page().fieldFor(SettingKeys.TIMEOUT_SECONDS.name()).control().getToolTipText());
                isBox.set(opened.page().fieldFor(SettingKeys.ABSOLUTE_PATHS.name()).control() instanceof Button);
            });
            assertTrue(tip.get().endsWith("Setting: jawata.timeout.seconds."), "the key is in the mouseover: " + tip.get());
            assertTrue(isBox.get(), "an on-or-off setting is a checkbox");
        } finally {
            onUserInterface(opened.shell()::dispose);
        }
    }

    /**
     * Plan 25a.6 (ledger 28k-A17-1, -2): who a setting is for is the engine's word and not a list kept here, so a setting the engine marks for
     * the person is offered even if the old hard-coded list names it, and one it marks for the launcher or as an experiment is not, whatever
     * its name.
     */
    @Test
    public void whatIsOfferedFollowsTheAudienceTheEngineGivesEachSettingAndNotItsName() {
        SettingKey named = new SettingKey("jawata.dist.root", "none", "A folder the person now chooses", null, SettingKey.Audience.PERSON);
        SettingKey newLauncher = new SettingKey("jawata.some.new.launcher.setting", "none", "Set by the launcher", null, SettingKey.Audience.LAUNCHER);
        SettingKey newExperiment = new SettingKey("jawata.some.new.arm", "false", "A measurement arm", null, SettingKey.Audience.EXPERIMENT);
        SettingKey ordinary = new SettingKey("jawata.some.new.person.setting", "1", "How many", null, SettingKey.Audience.PERSON);

        List<SettingKey> offered = JawataPreferencePage.offeredToThePerson(List.of(named, newLauncher, newExperiment, ordinary));

        assertEquals(List.of(named, ordinary), offered, "the person's settings in the engine's order, whatever they are called");
    }

    /**
     * Plan 25a.6 (ledger 28k-A17-1, -2): the words a setting is explained in are put together for this host from the key's own parts. Eclipse
     * reads no environment variable for a setting, so the sentence about one is not on the page, and a meaning that is one clause ends in a full
     * stop before the default is named.
     */
    @Test
    public void aSettingIsExplainedInEclipsesWordsWithNoEnvironmentVariableAndAFullStopBeforeTheDefault() {
        SettingKey clause = new SettingKey("jawata.some.setting", "30", "How many seconds an answer may take", "JAWATA_SOME_SECONDS", SettingKey.Audience.PERSON);
        SettingKey sentence = new SettingKey("jawata.other.setting", "off", "Whether it is on.", null, SettingKey.Audience.PERSON);

        String explained = JawataPreferencePage.explanationOf(clause, "30", false, null);

        assertEquals("How many seconds an answer may take. Default: 30.", explained, "the engine's meaning for a host with no environment, then the default");
        assertFalse(explained.contains("JAWATA_SOME_SECONDS") || explained.contains("environment variable"), "no variable is named: " + explained);
        assertEquals("Whether it is on. Default: off.", JawataPreferencePage.explanationOf(sentence, "off", false, null), "a sentence is not given a second stop");
        assertTrue(JawataPreferencePage.explanationOf(clause, "30", true, "7").endsWith(
            " Kept once for this Eclipse installation: every workspace of it uses the value typed here. Eclipse was started with -Djawata.some.setting=7, "
                + "which applies until a value is typed here."), "the two host sentences are Eclipse's own and follow");
    }

    /** A setting the page does not offer keeps its stored value when the page is saved: saving the page must not wipe what it never showed. */
    @Test
    public void savingThePageLeavesAStoredValueOfAHiddenSettingAlone() throws Exception {
        org.eclipse.core.runtime.preferences.IEclipsePreferences node = InstanceScope.INSTANCE.getNode(PLUGIN);
        node.put("jawata.embed.symptoms", "false");
        Opened opened = open();
        try {
            onUserInterface(() -> opened.page().performOk());
            assertEquals("false", node.get("jawata.embed.symptoms", null), "the stored value of a setting the page does not offer is still there");
        } finally {
            node.remove("jawata.embed.symptoms");
            onUserInterface(opened.shell()::dispose);
        }
    }

    /**
     * A machine-wide setting typed on the page is kept once for the installation (the configuration scope), not once per workspace, and a
     * copy an earlier version stored in the workspace is dropped; every other setting stays in the workspace's own node.
     */
    @Test
    public void aMachineWideSettingIsKeptOncePerInstallationAndTheOthersPerWorkspace() throws Exception {
        String machine = SettingKeys.DATA_HOME.name();
        String perWorkspace = SettingKeys.TIMEOUT_SECONDS.name();
        org.eclipse.core.runtime.preferences.IEclipsePreferences workspaceNode = InstanceScope.INSTANCE.getNode(PLUGIN);
        org.eclipse.core.runtime.preferences.IEclipsePreferences installationNode = org.eclipse.core.runtime.preferences.ConfigurationScope.INSTANCE.getNode(PLUGIN);
        // the installation's settings live on disk and outlast a test run, so the test starts from nothing and leaves nothing
        installationNode.remove(machine);
        installationNode.remove(perWorkspace);
        installationNode.flush();
        workspaceNode.put(machine, "/old/per/workspace");
        Opened opened = open();
        try {
            AtomicReference<String> shown = new AtomicReference<>();
            onUserInterface(() -> shown.set(opened.page().fieldFor(machine).stored()));
            assertEquals("/old/per/workspace", shown.get(), "a value an earlier version stored per workspace is still shown");

            onUserInterface(() -> {
                opened.page().fieldFor(machine).show("/shared/home");
                opened.page().fieldFor(perWorkspace).show("33");
                opened.page().performOk();
            });
            assertEquals("/shared/home", installationNode.get(machine, null), "the machine-wide setting is stored for the installation");
            org.junit.jupiter.api.Assertions.assertNull(workspaceNode.get(machine, null), "and the per-workspace copy is gone");
            assertEquals("33", workspaceNode.get(perWorkspace, null), "another setting is stored for the workspace");
            org.junit.jupiter.api.Assertions.assertNull(installationNode.get(perWorkspace, null), "and not for the installation");
        } finally {
            workspaceNode.remove(machine);
            workspaceNode.remove(perWorkspace);
            installationNode.remove(machine);
            installationNode.remove(perWorkspace);
            workspaceNode.flush();
            installationNode.flush();
            onUserInterface(opened.shell()::dispose);
        }
    }

    /** The first scrolled area inside a control, which is where the page's form lives. */
    private static org.eclipse.swt.custom.ScrolledComposite scrolledAreaIn(org.eclipse.swt.widgets.Control control) {
        if (control instanceof org.eclipse.swt.custom.ScrolledComposite scrolled) {
            return scrolled;
        }
        if (control instanceof org.eclipse.swt.widgets.Composite composite) {
            for (org.eclipse.swt.widgets.Control child : composite.getChildren()) {
                org.eclipse.swt.custom.ScrolledComposite found = scrolledAreaIn(child);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    @Test
    public void thePageIsReachableByScrollingAndIsRendered() throws Exception {
        Opened opened = open();
        try {
            java.nio.file.Path picture = java.nio.file.Path.of(System.getProperty("jawata.ux.dir", System.getProperty("java.io.tmpdir")),
                "preference-page.png");
            java.nio.file.Files.createDirectories(picture.getParent());
            AtomicReference<Boolean> reachable = new AtomicReference<>(false);
            onUserInterface(() -> {
                opened.shell().setLayout(new org.eclipse.swt.layout.FillLayout());
                opened.shell().setSize(640, 480);
                opened.shell().open();
                opened.shell().layout(true, true);
                org.eclipse.swt.custom.ScrolledComposite scroll = scrolledAreaIn(opened.page().getControl());
                reachable.set(scroll != null && scroll.getVerticalBar() != null && scroll.getVerticalBar().isVisible()
                    && scroll.getVerticalBar().getMaximum() > scroll.getVerticalBar().getThumb());
                org.eclipse.swt.widgets.Display display = opened.shell().getDisplay();
                while (display.readAndDispatch()) {
                    // let the page paint before it is copied
                }
                org.eclipse.swt.graphics.Image image = new org.eclipse.swt.graphics.Image(display, opened.shell().getBounds());
                org.eclipse.swt.graphics.GC gc = new org.eclipse.swt.graphics.GC(display);
                gc.copyArea(image, opened.shell().getBounds().x, opened.shell().getBounds().y);
                gc.dispose();
                org.eclipse.swt.graphics.ImageLoader loader = new org.eclipse.swt.graphics.ImageLoader();
                loader.data = new org.eclipse.swt.graphics.ImageData[] { image.getImageData() };
                loader.save(picture.toString(), org.eclipse.swt.SWT.IMAGE_PNG);
                image.dispose();
            });
            assertTrue(reachable.get(), "the form is taller than the page and scrolls, so every setting can be reached");
            assertTrue(java.nio.file.Files.size(picture) > 0, "and a picture of the page was saved at " + picture);
            System.out.println("jawata-ux picture " + picture);
        } finally {
            onUserInterface(opened.shell()::dispose);
        }
    }

    @Test
    public void aLaunchPropertyIsNamedOnThePageBecauseItAppliesWhileTheFieldIsEmpty() {
        String key = SettingKeys.TIMEOUT_SECONDS.name();
        System.setProperty(key, "77");
        Opened opened = open();
        try {
            AtomicReference<String> shown = new AtomicReference<>();
            onUserInterface(() -> shown.set(opened.page().fieldFor(key).control().getToolTipText()));
            assertTrue(shown.get().contains("-D" + key + "=77"),
                "an empty field would otherwise read as the default while Eclipse was started with 77: " + shown.get());
        } finally {
            System.clearProperty(key);
            onUserInterface(opened.shell()::dispose);
        }
    }

    @Test
    public void aValueTypedOnThePageIsWhatTheEngineReadsAndShowsInAToolAnswer() throws Exception {
        EclipseEngine engine = Await.found("the workbench started the engine", EngineStartup::running);
        McpEndpoint at = Await.found("the listener came up", () -> engine.endpoint().reached());
        McpClient client = McpClient.connect(at.url());
        String key = SettingKeys.ABSOLUTE_PATHS.name();
        IProject project = WorkspaceProjects.java("jawata-prefs-");
        Opened opened = open();
        try {
            Await.found("the engine sees the project", () -> {
                try {
                    return McpClient.text(client.call("search_symbols", "{\"query\":\"Greeter\"}")).contains("qualifiedName")
                        ? Optional.of(true) : Optional.empty();
                } catch (Exception e) {
                    return Optional.empty();
                }
            });
            com.fasterxml.jackson.databind.ObjectMapper json = new com.fasterxml.jackson.databind.ObjectMapper();
            String timeout = SettingKeys.TIMEOUT_SECONDS.name();
            // health_check reports the configuration it is running with, so a changed setting shows there
            com.fasterxml.jackson.databind.JsonNode before = json.readTree(McpClient.text(client.call("health_check", "{}")))
                .path("data").path("configuration");
            assertFalse(before.path("absolutePaths").asBoolean(true), "before the change absolute paths are off: " + before);
            assertNotEquals(45, before.path("timeoutSeconds").asInt(), "and the timeout is not 45 already: " + before);

            onUserInterface(() -> {
                // ticking the checkbox, as a person does
                opened.page().fieldFor(key).show("true");
                opened.page().fieldFor(timeout).show("45");
                opened.page().performOk();
            });
            assertEquals("true", InstanceScope.INSTANCE.getNode(PLUGIN).get(key, null), "the page stores the value as the plug-in's preference");
            assertEquals(Optional.of("true"), engine.engine().orElseThrow().host().settings().get(key), "and the engine's settings answer it");

            com.fasterxml.jackson.databind.JsonNode after = json.readTree(McpClient.text(client.call("health_check", "{}")))
                .path("data").path("configuration");
            assertTrue(after.path("absolutePaths").asBoolean(false), "a client sees absolute paths turned on in the next health_check: " + after);
            assertEquals(45, after.path("timeoutSeconds").asInt(), "and the timeout typed on the page: " + after);
        } finally {
            onUserInterface(() -> {
                opened.page().fieldFor(key).show("");
                opened.page().fieldFor(SettingKeys.TIMEOUT_SECONDS.name()).show("");
                opened.page().performOk();
                opened.shell().dispose();
            });
            WorkspaceProjects.deleteQuietly(project);
        }
        assertEquals(Optional.empty(), engine.engine().orElseThrow().host().settings().get(key), "an emptied field is a setting that is not set");
    }
}
