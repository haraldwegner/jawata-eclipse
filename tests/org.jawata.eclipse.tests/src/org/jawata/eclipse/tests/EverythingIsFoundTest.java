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

    /** The entries of the logo's arrow, in order: label, command, its one parameter, and the bundle that contributes it. */
    private record Entry(String label, String tooltip, String command, String parameter, String value, String bundle) {
    }

    /** The places the chat bundle keeps in the arrow, in the order they are shown. */
    private static final List<String> PLACES = List.of("menu:org.jawata.eclipse.chat.logo?after=screens", "menu:org.jawata.eclipse.chat.logo?after=settings");

    private static List<IConfigurationElement> contributions() {
        return Arrays.asList(Platform.getExtensionRegistry().getConfigurationElementsFor("org.eclipse.ui.menus"));
    }

    private static List<Entry> logoEntries() {
        List<Entry> entries = new ArrayList<>();
        for (String place : PLACES) {
            for (IConfigurationElement contribution : contributions()) {
                if (!place.equals(contribution.getAttribute("locationURI"))) {
                    continue;
                }
                for (IConfigurationElement command : contribution.getChildren("command")) {
                    IConfigurationElement parameter = command.getChildren("parameter")[0];
                    entries.add(new Entry(command.getAttribute("label"), command.getAttribute("tooltip"), command.getAttribute("commandId"),
                        parameter.getAttribute("name"), parameter.getAttribute("value"), contribution.getContributor().getName()));
                }
            }
        }
        return entries;
    }

    /** The chat bundle's own contribution to the arrow holds the two places and no entry of another bundle's. */
    @Test
    public void theChatBundleKeepsThePlacesAndEachBundleAddsItsOwnEntries() {
        List<IConfigurationElement> own = contributions().stream()
            .filter(contribution -> "menu:org.jawata.eclipse.chat.logo".equals(contribution.getAttribute("locationURI"))).toList();
        assertEquals(1, own.size(), "one contribution keeps the places");
        assertEquals("org.jawata.eclipse.chat", own.get(0).getContributor().getName());
        assertEquals(0, own.get(0).getChildren("command").length, "the chat bundle names no entry of the others");
        assertEquals(List.of("screens", "settings"), Arrays.stream(own.get(0).getChildren("separator")).map(place -> place.getAttribute("name")).toList());
        Map<String, String> owners = new LinkedHashMap<>();
        logoEntries().forEach(entry -> owners.put(entry.label(), entry.bundle()));
        assertEquals(Map.of("Memory", "org.jawata.eclipse.screens", "Reporting", "org.jawata.eclipse.screens", "Seats...", "org.jawata.eclipse.screens",
            "Workflow...", "org.jawata.eclipse.screens", "Preferences...", "org.jawata.eclipse", "Help", "org.jawata.eclipse"), owners);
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
        // the three pages of Preferences, told apart by the id of the page Preferences opened on, not its class: Seats and Workflow share one.
        // The page each label must open is written here, so an entry pointing at the wrong page cannot agree with itself.
        Map<String, String> pageOfLabel = Map.of("Seats...", "org.jawata.eclipse.screens.seats", "Workflow...", "org.jawata.eclipse.screens.workflow",
            "Preferences...", "org.jawata.eclipse.preferences.jawata");
        for (Entry pages : entries.subList(2, 5)) {
            assertEquals(pageOfLabel.get(pages.label()), pages.value(), pages.label() + " names its own page");
            Display.getDefault().asyncExec(() -> {
                try {
                    run(pages);
                } catch (Exception failed) {
                    throw new IllegalStateException(failed);
                }
            });
            PreferenceDialog dialog = Await.found(pages.label() + " to open Preferences", EverythingIsFoundTest::openPreferences);
            String shown = UiThread.call(() -> ((org.eclipse.jface.preference.IPreferenceNode) ((org.eclipse.jface.viewers.IStructuredSelection) dialog
                .getTreeViewer().getSelection()).getFirstElement()).getId());
            UiThread.call(dialog::close);
            assertEquals(pages.value(), shown, pages.label() + " opens Preferences on its own page");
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
        // and no jawata bundle adds a menu of its own to the bar, whatever it is called
        List<String> ownMenus = contributions().stream().filter(contribution -> contribution.getContributor().getName().startsWith("org.jawata"))
            .map(contribution -> contribution.getAttribute("locationURI")).filter(location -> location.startsWith("menu:org.eclipse.ui.main.menu")).toList();
        assertEquals(List.of(), ownMenus, "no jawata contribution to the menu bar itself");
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
    public void theChatPageIsCalledChatAndSaysWhatAnEmptyAgentDoes() throws Exception {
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
        // and a picture of the page as Preferences shows it, for the ux look
        Entry chatPage = new Entry("Chat", "", "org.eclipse.ui.window.preferences", "preferencePageId", "org.jawata.eclipse.chat.preferences", "");
        Display.getDefault().asyncExec(() -> {
            try {
                run(chatPage);
            } catch (Exception failed) {
                throw new IllegalStateException(failed);
            }
        });
        PreferenceDialog dialog = Await.found("Preferences to open at the Chat page", EverythingIsFoundTest::openPreferences);
        try {
            UiThread.call(() -> {
                dialog.getShell().setSize(749, dialog.getShell().getSize().y);
                dialog.getShell().layout(true, true);
                return null;
            });
            UxPicture.picture("chat-page.png");
        } finally {
            UiThread.call(dialog::close);
        }
    }

    /**
     * Preferences opens 749 wide on a person's Eclipse and does not grow for its page (C25c), so each of jawata's native pages must ask for no
     * more width than it is shown; otherwise its sentences sit behind a sideways scroller. (Seats and Workflow are drawn by the screens and widen
     * the dialog themselves, SeatsPagesTest.)
     */
    @Test
    public void everyNativeJawataPageFitsThePreferencesDialog() throws Exception {
        for (String id : List.of("org.jawata.eclipse.chat.preferences", "org.jawata.eclipse.preferences.memory", "org.jawata.eclipse.preferences.jawata")) {
            Entry page = new Entry(id, "", "org.eclipse.ui.window.preferences", "preferencePageId", id, "");
            Display.getDefault().asyncExec(() -> {
                try {
                    run(page);
                } catch (Exception failed) {
                    throw new IllegalStateException(failed);
                }
            });
            PreferenceDialog dialog = Await.found("Preferences to open at " + id, EverythingIsFoundTest::openPreferences);
            try {
                String opened = UiThread.call(() -> ((org.eclipse.jface.preference.IPreferenceNode) ((org.eclipse.jface.viewers.IStructuredSelection) dialog
                    .getTreeViewer().getSelection()).getFirstElement()).getId());
                assertEquals(id, opened, "Preferences opened on the page it was asked for");
                int[] wantsAndShown = UiThread.call(() -> {
                    Shell shell = dialog.getShell();
                    shell.setSize(749, shell.getSize().y);
                    shell.layout(true, true);
                    org.eclipse.swt.widgets.Control control = ((org.eclipse.jface.preference.IPreferencePage) dialog.getSelectedPage()).getControl();
                    int shown = control.getSize().x;
                    for (org.eclipse.swt.widgets.Composite above = control.getParent(); above != null;
                        above = above instanceof Shell ? null : above.getParent()) {
                        shown = Math.min(shown, above.getClientArea().width);
                    }
                    return new int[] {control.computeSize(org.eclipse.swt.SWT.DEFAULT, org.eclipse.swt.SWT.DEFAULT).x, shown};
                });
                assertTrue(wantsAndShown[0] <= wantsAndShown[1], id + " asks for " + wantsAndShown[0] + " points across and the person sees "
                    + wantsAndShown[1]);
            } finally {
                UiThread.call(dialog::close);
            }
        }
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
