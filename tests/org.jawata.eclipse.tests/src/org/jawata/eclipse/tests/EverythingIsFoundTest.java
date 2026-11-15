package org.jawata.eclipse.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.eclipse.core.commands.Command;
import org.eclipse.core.commands.ParameterizedCommand;
import org.eclipse.core.runtime.IConfigurationElement;
import org.eclipse.core.runtime.Platform;
import org.eclipse.jface.preference.PreferenceDialog;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.commands.ICommandService;
import org.eclipse.ui.handlers.IHandlerService;
import org.junit.jupiter.api.Test;
import org.osgi.framework.Bundle;

/**
 * Plan Stage 25k (ux report section 5): where everything jawata adds is found. The logo's arrow holds six entries and each opens what it names;
 * no word is added to the menu bar; both views are in the Java perspective's Show View list; the Help book is there and the Help entry points at
 * it; the chat's page is called Chat and says what an empty agent field does.
 */
public class EverythingIsFoundTest {

    /** The entries of the logo's arrow, in order: label, command, and its one parameter. */
    private record Entry(String label, String tooltip, String command, String parameter, String value) {
    }

    private static List<Entry> logoEntries() {
        List<Entry> entries = new ArrayList<>();
        for (IConfigurationElement contribution : Platform.getExtensionRegistry().getConfigurationElementsFor("org.eclipse.ui.menus")) {
            if (!"menu:org.jawata.eclipse.chat.logo".equals(contribution.getAttribute("locationURI"))) {
                continue;
            }
            for (IConfigurationElement command : contribution.getChildren("command")) {
                IConfigurationElement parameter = command.getChildren("parameter")[0];
                entries.add(new Entry(command.getAttribute("label"), command.getAttribute("tooltip"), command.getAttribute("commandId"),
                    parameter.getAttribute("name"), parameter.getAttribute("value")));
            }
        }
        return entries;
    }

    private static void run(Entry entry) throws Exception {
        ICommandService commands = PlatformUI.getWorkbench().getService(ICommandService.class);
        IHandlerService handlers = PlatformUI.getWorkbench().getService(IHandlerService.class);
        Command command = commands.getCommand(entry.command());
        handlers.executeCommand(ParameterizedCommand.generateCommand(command, Map.of(entry.parameter(), entry.value())), null);
    }

    private static Optional<PreferenceDialog> openPreferences() {
        return UiThread.call(() -> Arrays.stream(Display.getDefault().getShells()).filter(shell -> shell.isVisible() && shell.getData() instanceof PreferenceDialog)
            .map(shell -> (PreferenceDialog) shell.getData()).findFirst());
    }

    @Test
    public void theLogosArrowHoldsTheSixEntriesEachOpeningWhatItNames() throws Exception {
        List<Entry> entries = logoEntries();
        assertEquals(List.of("Memory", "Reporting", "Seats...", "Workflow...", "Preferences...", "Help"), entries.stream().map(Entry::label).toList());
        assertTrue(entries.stream().allMatch(entry -> entry.tooltip() != null && !entry.tooltip().isBlank()), "each has a mouseover");

        // the views
        for (Entry view : entries.subList(0, 2)) {
            UiThread.call(() -> {
                try {
                    run(view);
                } catch (Exception failed) {
                    throw new IllegalStateException(failed);
                }
                return null;
            });
            IWorkbenchPage page = UiThread.call(() -> PlatformUI.getWorkbench().getActiveWorkbenchWindow().getActivePage());
            assertNotNull(UiThread.call(() -> page.findView(view.value())), view.label() + " opens its view");
            UiThread.call(() -> {
                page.hideView(page.findView(view.value()));
                return null;
            });
        }
        // the three pages of Preferences
        Map<String, String> pageClasses = new LinkedHashMap<>(Map.of("Seats...", "ScreenPreferencePage", "Workflow...", "ScreenPreferencePage",
            "Preferences...", "JawataPreferencePage"));
        for (Entry pages : entries.subList(2, 5)) {
            Display.getDefault().asyncExec(() -> {
                try {
                    run(pages);
                } catch (Exception failed) {
                    throw new IllegalStateException(failed);
                }
            });
            PreferenceDialog dialog = Await.found(pages.label() + " to open Preferences", EverythingIsFoundTest::openPreferences);
            String shown = UiThread.call(() -> dialog.getSelectedPage().getClass().getSimpleName());
            UiThread.call(dialog::close);
            assertEquals(pageClasses.get(pages.label()), shown, pages.label() + " opens Preferences on its page (" + pages.value() + ")");
        }
        assertEquals("org.eclipse.ui.help.displayHelp", entries.get(5).command(), "Help opens Eclipse's Help");
        assertEquals("/org.jawata.eclipse/help/index.html", entries.get(5).value(), "at the jawata book");
        IConfigurationElement logo = Arrays.stream(Platform.getExtensionRegistry().getConfigurationElementsFor("org.eclipse.ui.menus"))
            .flatMap(contribution -> Arrays.stream(contribution.getChildren("toolbar"))).flatMap(toolbar -> Arrays.stream(toolbar.getChildren("command")))
            .filter(command -> "org.jawata.eclipse.chat.logo".equals(command.getAttribute("id"))).findFirst().orElseThrow();
        assertEquals("org.jawata.eclipse.chat.openChat", logo.getAttribute("commandId"), "a click on the logo still opens the chat");
        assertEquals("pulldown", logo.getAttribute("style"), "and it has the arrow");
    }

    @Test
    public void noNewWordInTheMenuBar() {
        List<String> words = UiThread.call(() -> {
            Shell window = PlatformUI.getWorkbench().getWorkbenchWindows()[0].getShell();
            return Arrays.stream(window.getMenuBar().getItems()).map(item -> item.getText().replace("&", "")).toList();
        });
        assertTrue(words.stream().noneMatch(word -> word.toLowerCase(java.util.Locale.ROOT).contains("jawata")), "the menu bar is Eclipse's own: " + words);
    }

    /**
     * Both views are under Window > Show View > jawata, and the Java perspective lists them in its own Show View. The test Eclipse carries no
     * Java perspective to switch to, so the perspective's list is read from the declaration Eclipse builds it from.
     */
    @Test
    public void bothViewsAreInTheJavaPerspectivesShowView() {
        List<String> views = List.of("org.jawata.eclipse.screens.memory", "org.jawata.eclipse.screens.reporting");
        for (String view : views) {
            org.eclipse.ui.views.IViewDescriptor descriptor = PlatformUI.getWorkbench().getViewRegistry().find(view);
            assertNotNull(descriptor, view + " is a view");
            assertEquals("jawata", descriptor.getCategoryPath()[0], view + " sits under Show View > jawata");
        }
        List<String> shortcuts = Arrays.stream(Platform.getExtensionRegistry().getConfigurationElementsFor("org.eclipse.ui.perspectiveExtensions"))
            .filter(extension -> "org.eclipse.jdt.ui.JavaPerspective".equals(extension.getAttribute("targetID")))
            .flatMap(extension -> Arrays.stream(extension.getChildren("viewShortcut"))).map(shortcut -> shortcut.getAttribute("id")).toList();
        assertTrue(shortcuts.containsAll(views), "the Java perspective's Show View lists both: " + shortcuts);
    }

    @Test
    public void theHelpBookIsThereAndTheEntryPointsAtIt() throws Exception {
        IConfigurationElement toc = Arrays.stream(Platform.getExtensionRegistry().getConfigurationElementsFor("org.eclipse.help.toc"))
            .filter(element -> "org.jawata.eclipse".equals(element.getContributor().getName())).findFirst().orElseThrow();
        Bundle bundle = Platform.getBundle("org.jawata.eclipse");
        String text;
        try (InputStream in = bundle.getEntry(toc.getAttribute("file")).openStream()) {
            text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        assertTrue(text.contains("label=\"jawata\"") && text.contains("topic=\"help/index.html\""), "a book called jawata, opening at its index: " + text);
        for (String page : List.of("help/index.html", "help/chat.html", "help/seats.html", "help/memory.html", "help/preferences.html")) {
            assertNotNull(bundle.getEntry(page), page + " ships in the plug-in");
        }
    }

    @Test
    public void theChatPageIsCalledChatAndSaysWhatAnEmptyAgentDoes() {
        IConfigurationElement chat = Arrays.stream(Platform.getExtensionRegistry().getConfigurationElementsFor("org.eclipse.ui.preferencePages"))
            .filter(page -> "org.jawata.eclipse.chat.preferences".equals(page.getAttribute("id"))).findFirst().orElseThrow();
        assertEquals("Chat", chat.getAttribute("name"));
        String words = UiThread.call(() -> {
            org.jawata.eclipse.chat.ChatPreferencePage page = new org.jawata.eclipse.chat.ChatPreferencePage();
            page.init(PlatformUI.getWorkbench());
            Shell shell = new Shell(Display.getDefault());
            page.createControl(shell);
            StringBuilder all = new StringBuilder();
            collect(shell, all);
            shell.dispose();
            return all.toString();
        });
        assertTrue(words.contains("Leave it empty to talk to jawata's own agent; its brain is set on the Seats page, under main."), words);
    }

    private static void collect(org.eclipse.swt.widgets.Control control, StringBuilder all) {
        if (control instanceof org.eclipse.swt.widgets.Label label) {
            all.append(label.getText()).append('\n');
        }
        if (control instanceof org.eclipse.swt.widgets.Composite composite) {
            for (org.eclipse.swt.widgets.Control child : composite.getChildren()) {
                collect(child, all);
            }
        }
    }
}
