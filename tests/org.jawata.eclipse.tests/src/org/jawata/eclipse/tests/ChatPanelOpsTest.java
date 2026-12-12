package org.jawata.eclipse.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.function.BooleanSupplier;

import org.eclipse.core.runtime.preferences.ConfigurationScope;
import org.eclipse.core.runtime.preferences.IEclipsePreferences;
import org.eclipse.core.runtime.preferences.InstanceScope;
import org.eclipse.ui.IEditorReference;
import org.eclipse.ui.IURIEditorInput;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.IWorkbenchWindow;
import org.eclipse.ui.PartInitException;
import org.eclipse.ui.PlatformUI;
import org.jawata.eclipse.chat.ChatPanelView;
import org.jawata.eclipse.host.EclipseEngine;
import org.jawata.eclipse.host.PlansFolderSetting;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * The two operations the Project Manager view sends to its chat bridge, choosePlansFolder and openPath, driven through
 * ChatPanelView#handle as the page drives them (Sprint 28k, Stage 25p). The agents role must run neither.
 */
public class ChatPanelOpsTest {

    private static final String KEY = PlansFolderSetting.KEY;
    private static final ObjectMapper JSON = new ObjectMapper();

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
        closeEditors();
    }

    private void forget() throws Exception {
        instance.remove(KEY);
        configuration.remove(KEY);
        instance.flush();
        configuration.flush();
    }

    private static ChatPanelView viewFor(String role) {
        ChatPanelView view = new ChatPanelView();
        view.setInitializationData(null, null, role);
        return view;
    }

    private static ChatPanelView viewFor(String role, RecordingDialogs dialogs) {
        ChatPanelView view = new ChatPanelView(dialogs);
        view.setInitializationData(null, null, role);
        return view;
    }

    private static String op(String name) throws Exception {
        return JSON.createObjectNode().put("op", name).toString();
    }

    private static String op(String name, String key, String value) throws Exception {
        return JSON.createObjectNode().put("op", name).put(key, value).toString();
    }

    /** Calls the private handle(String) on the UI thread, as the page's bridge does. */
    private static Object handle(ChatPanelView view, String call) {
        return UiThread.call(() -> {
            try {
                Method handle = ChatPanelView.class.getDeclaredMethod("handle", String.class);
                handle.setAccessible(true);
                return handle.invoke(view, call);
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
        });
    }

    /** Lets the UI thread run what was posted before this call: two passes, so work posted by work is also run. */
    private static void barrier() {
        UiThread.call(() -> null);
        UiThread.call(() -> null);
    }

    /** Waits, in 100 ms steps and at most 10 s, until the condition holds; the caller asserts afterwards. */
    private static void settle(BooleanSupplier done) throws InterruptedException {
        for (int step = 0; step < 100; step++) {
            barrier();
            if (done.getAsBoolean()) {
                return;
            }
            Thread.sleep(100);
        }
    }

    private static int editorsOn(Path file) {
        Path wanted = file.toAbsolutePath().normalize();
        return (Integer) UiThread.call(() -> {
            IWorkbenchWindow window = PlatformUI.getWorkbench().getActiveWorkbenchWindow();
            if (window == null || window.getActivePage() == null) {
                return 0;
            }
            int count = 0;
            for (IEditorReference reference : window.getActivePage().getEditorReferences()) {
                try {
                    if (reference.getEditorInput() instanceof IURIEditorInput uri
                            && "file".equals(uri.getURI().getScheme())
                            && wanted.equals(Path.of(uri.getURI()))) {
                        count++;
                    }
                } catch (PartInitException unreadable) {
                    // an editor whose input cannot be read is not the file
                }
            }
            return count;
        });
    }

    private static int editorsOpen() {
        return (Integer) UiThread.call(() -> {
            IWorkbenchWindow window = PlatformUI.getWorkbench().getActiveWorkbenchWindow();
            if (window == null || window.getActivePage() == null) {
                return 0;
            }
            return window.getActivePage().getEditorReferences().length;
        });
    }

    private static void closeEditors() {
        UiThread.call(() -> {
            IWorkbenchWindow window = PlatformUI.getWorkbench().getActiveWorkbenchWindow();
            if (window != null) {
                IWorkbenchPage page = window.getActivePage();
                if (page != null) {
                    page.closeAllEditors(false);
                }
            }
            return null;
        });
    }

    @Test
    void projectStoresTheFolderOfChoosePlansFolderInTheInstanceNode() throws Exception {
        Path folder = Files.createDirectories(tmp.resolve("plans"));
        String stored = folder.toAbsolutePath().normalize().toString();
        ChatPanelView view = viewFor("project");
        assertNull(handle(view, op("choosePlansFolder", "folder", folder.toString())));
        settle(() -> stored.equals(instance.get(KEY, null)));
        assertEquals(stored, instance.get(KEY, null));
        assertNull(configuration.get(KEY, null));
    }

    // The tests that assert absence (agents ..., unknownOp ..., projectOpensNothing...) already pass before the operations exist; planted break X1 (role check removed) is what shows the two agents tests can fail.
    @Test
    void agentsStoresNothingForChoosePlansFolder() throws Exception {
        Path folder = Files.createDirectories(tmp.resolve("plans"));
        ChatPanelView view = viewFor("agents");
        assertNull(handle(view, op("choosePlansFolder", "folder", folder.toString())));
        barrier();
        assertNull(instance.get(KEY, null));
        assertNull(configuration.get(KEY, null));
    }

    @Test
    void unknownOpAnswersNullAndStoresNothingForProject() throws Exception {
        ChatPanelView view = viewFor("project");
        assertNull(handle(view, op("nothing")));
        barrier();
        assertNull(instance.get(KEY, null));
        assertNull(configuration.get(KEY, null));
    }

    @Test
    void unknownOpAnswersNullAndStoresNothingForAgents() throws Exception {
        ChatPanelView view = viewFor("agents");
        assertNull(handle(view, op("nothing")));
        barrier();
        assertNull(instance.get(KEY, null));
        assertNull(configuration.get(KEY, null));
    }

    @Test
    void projectOpensAnExistingFileInAnEditor() throws Exception {
        Path file = Files.writeString(tmp.resolve("note.txt"), "text");
        ChatPanelView view = viewFor("project");
        assertNull(handle(view, op("openPath", "path", file.toAbsolutePath().toString())));
        settle(() -> editorsOn(file) > 0);
        assertEquals(1, editorsOn(file));
    }

    @Test
    void agentsOpensNoEditorForAnExistingFile() throws Exception {
        Path file = Files.writeString(tmp.resolve("note.txt"), "text");
        ChatPanelView view = viewFor("agents");
        assertNull(handle(view, op("openPath", "path", file.toAbsolutePath().toString())));
        barrier();
        assertEquals(0, editorsOn(file));
    }

    @Test
    void projectOpensNothingForAMissingPathOrAFolder() throws Exception {
        Path missing = tmp.resolve("missing.txt");
        Path folder = Files.createDirectories(tmp.resolve("folder"));
        ChatPanelView view = viewFor("project");
        int before = editorsOpen();
        assertNull(handle(view, op("openPath", "path", missing.toAbsolutePath().toString())));
        assertNull(handle(view, op("openPath", "path", folder.toAbsolutePath().toString())));
        barrier();
        assertEquals(before, editorsOpen());
    }

    @Test
    void projectChoosesAFileAndAnswersItsPath() throws Exception {
        RecordingDialogs dialogs = new RecordingDialogs();
        dialogs.chooseAnswer = Optional.of("/tmp/audit.md");
        ChatPanelView view = viewFor("project", dialogs);
        String answer = (String) handle(view, op("chooseFile", "title", "Add audit from file"));
        assertEquals("/tmp/audit.md", JSON.readTree(answer).path("path").asText());
        assertEquals(List.of("chooseFile: Add audit from file"), dialogs.asked);
    }

    @Test
    void projectAnsweredCancelAnswersNullAndIsAskedOnce() throws Exception {
        RecordingDialogs dialogs = new RecordingDialogs();
        dialogs.chooseAnswer = Optional.empty();
        ChatPanelView view = viewFor("project", dialogs);
        assertNull(handle(view, op("chooseFile", "title", "Add audit from file")));
        assertEquals(List.of("chooseFile: Add audit from file"), dialogs.asked);
    }

    @Test
    void agentsAsksNoFileEvenWhenAPathWouldBeChosen() throws Exception {
        RecordingDialogs dialogs = new RecordingDialogs();
        dialogs.chooseAnswer = Optional.of("/tmp/audit.md");
        ChatPanelView view = viewFor("agents", dialogs);
        assertNull(handle(view, op("chooseFile", "title", "Add audit from file")));
        assertEquals(List.of(), dialogs.asked);
    }

    @Test
    void projectWithoutATitleAsksNothing() throws Exception {
        RecordingDialogs dialogs = new RecordingDialogs();
        dialogs.chooseAnswer = Optional.of("/tmp/audit.md");
        ChatPanelView view = viewFor("project", dialogs);
        assertNull(handle(view, op("chooseFile")));
        assertEquals(List.of(), dialogs.asked);
    }
}
