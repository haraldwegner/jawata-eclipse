package org.jawata.eclipse.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import org.eclipse.core.runtime.IConfigurationElement;
import org.eclipse.core.runtime.Platform;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.PlatformUI;
import org.jawata.eclipse.chat.ChatCore;
import org.jawata.eclipse.chat.ChatView;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

/**
 * Sprint 28k, Stage 25p, step S2: the Jawata Project Manager is the chat's page in a third role ("project"). It is declared as a view, stacked
 * with Agent Control in the Java perspective, and showing it opens the chat in the background, as Agent Control does.
 */
@ExtendWith(ChatPlacementSetup.class)
public class ProjectManagerViewTest {

    private static final String VIEW = "org.jawata.eclipse.chat.project";
    private static final String AGENTS = "org.jawata.eclipse.chat.agents";
    private static final String JAVA_PERSPECTIVE = "org.eclipse.jdt.ui.JavaPerspective";

    @AfterEach
    public void hideTheViewsAgain() {
        UiThread.call(() -> {
            IWorkbenchPage page = PlatformUI.getWorkbench().getActiveWorkbenchWindow().getActivePage();
            if (page.findViewReference(VIEW) != null) {
                page.hideView(page.findViewReference(VIEW));
            }
            if (page.findViewReference(ChatView.ID) != null) {
                page.hideView(page.findViewReference(ChatView.ID));
            }
            // jawata-author: the test's after-method ends the core it made: no jawata tool writes a method body
            if (ChatCore.isRunning()) {
                ChatCore.get().shutdown();
            }
            return null;
        });
    }

    @Test
    public void theRegistryHoldsOneProjectManagerViewInTheJawataGroupWithItsRole() {
        List<IConfigurationElement> found = Arrays.stream(Platform.getExtensionRegistry().getConfigurationElementsFor("org.eclipse.ui.views"))
            .filter(element -> VIEW.equals(element.getAttribute("id"))).toList();
        assertEquals(1, found.size(), "exactly one view with the id " + VIEW);
        IConfigurationElement view = found.get(0);
        assertEquals("Jawata Project Manager", view.getAttribute("name"), "the view's name");
        assertEquals("org.jawata.eclipse.views", view.getAttribute("category"), "the view's category");
        assertEquals("org.jawata.eclipse.chat.ChatPanelView:project", view.getAttribute("class"), "the view's class, with the role project");
    }

    @Test
    public void theJavaPerspectiveStacksTheProjectManagerWithAgentControlAndShowsItsShortcut() {
        IConfigurationElement[] extensions = Platform.getExtensionRegistry().getConfigurationElementsFor("org.eclipse.ui.perspectiveExtensions");
        List<IConfigurationElement> javaTargets = Arrays.stream(extensions)
            .filter(element -> "perspectiveExtension".equals(element.getName()) && JAVA_PERSPECTIVE.equals(element.getAttribute("targetID")))
            .toList();
        assertTrue(javaTargets.stream().flatMap(target -> Arrays.stream(target.getChildren("view"))).anyMatch(view -> VIEW.equals(view.getAttribute("id"))
            && "stack".equals(view.getAttribute("relationship")) && AGENTS.equals(view.getAttribute("relative"))),
            "the Java perspective places " + VIEW + " in a stack with " + AGENTS);
        assertTrue(javaTargets.stream().flatMap(target -> Arrays.stream(target.getChildren("viewShortcut")))
            .anyMatch(shortcut -> VIEW.equals(shortcut.getAttribute("id"))), "the Java perspective has a shortcut for " + VIEW);
    }

    @Test
    public void theWorkbenchViewRegistryFindsTheViewUnderItsLabel() {
        assertNotNull(PlatformUI.getWorkbench().getViewRegistry().find(VIEW), "the workbench finds the view " + VIEW);
        assertEquals("Jawata Project Manager", PlatformUI.getWorkbench().getViewRegistry().find(VIEW).getLabel(), "the label the workbench shows");
    }

    @Test
    public void showingTheViewOpensTheChatInTheBackground() throws Exception {
        IWorkbenchPage page = UiThread.call(() -> PlatformUI.getWorkbench().getActiveWorkbenchWindow().getActivePage());
        UiThread.call(() -> {
            try {
                return page.showView(VIEW);
            } catch (Exception failed) {
                throw new AssertionError("the project view cannot be shown: " + failed, failed);
            }
        });
        Await.found("the chat view opened by the project view", () -> Optional.ofNullable(UiThread.call(() -> page.findView(ChatView.ID))));
    }
}
