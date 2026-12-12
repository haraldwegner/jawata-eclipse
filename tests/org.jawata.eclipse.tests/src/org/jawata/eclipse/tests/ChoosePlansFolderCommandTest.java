package org.jawata.eclipse.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import org.eclipse.core.commands.Command;
import org.eclipse.core.commands.ExecutionException;
import org.eclipse.core.commands.IParameter;
import org.eclipse.core.commands.ParameterizedCommand;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IConfigurationElement;
import org.eclipse.core.runtime.Platform;
import org.eclipse.core.runtime.preferences.ConfigurationScope;
import org.eclipse.core.runtime.preferences.IEclipsePreferences;
import org.eclipse.core.runtime.preferences.InstanceScope;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.commands.ICommandService;
import org.eclipse.ui.handlers.IHandlerService;
import org.jawata.eclipse.host.EclipseEngine;
import org.jawata.eclipse.host.PlansFolderSetting;
import org.jawata.eclipse.preferences.ChoosePlansFolderHandler;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The Choose plans folder command, run as the person runs it, with its folder given by parameter (Sprint 28k, Stage 25o). */
public class ChoosePlansFolderCommandTest {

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

    private static Command command() {
        try {
            return PlatformUI.getWorkbench().getService(ICommandService.class).getCommand(ChoosePlansFolderHandler.COMMAND_ID);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /** Runs the command with its folder parameter on the UI thread; a refusal reaches the test as the handler's ExecutionException. */
    private static Object run(String path) {
        return UiThread.call(() -> {
            try {
                IHandlerService handlers = PlatformUI.getWorkbench().getService(IHandlerService.class);
                return handlers.executeCommand(ParameterizedCommand.generateCommand(command(),
                    Map.of(ChoosePlansFolderHandler.FOLDER_PARAMETER, path)), null);
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
    }

    @Test
    void theCommandIsNamedAndDeclaresOneOptionalFolderParameter() throws Exception {
        Command command = command();
        assertTrue(command.isDefined());
        assertEquals("Choose plans folder…", command.getName());
        IParameter[] parameters = command.getParameters();
        assertEquals(1, parameters.length);
        assertEquals(ChoosePlansFolderHandler.FOLDER_PARAMETER, parameters[0].getId());
        assertTrue(parameters[0].isOptional());
    }

    @Test
    void oneHandlerElementBindsTheCommandToTheHandlerClass() throws CoreException {
        long matching = 0;
        IConfigurationElement bound = null;
        for (IConfigurationElement element : Platform.getExtensionRegistry().getConfigurationElementsFor("org.eclipse.ui.handlers")) {
            if (ChoosePlansFolderHandler.COMMAND_ID.equals(element.getAttribute("commandId"))) {
                matching++;
                bound = element;
            }
        }
        assertEquals(1, matching, "exactly one handler element is bound to the command");
        assertEquals("org.jawata.eclipse.preferences.ChoosePlansFolderHandler", bound.getAttribute("class"));
        assertInstanceOf(ChoosePlansFolderHandler.class, bound.createExecutableExtension("class"));
    }

    @Test
    void aFolderGivenByParameterIsStoredInTheWorkspaceNodeAndItsConfirmationIsReturned() throws Exception {
        Path folder = Files.createDirectories(tmp.resolve("plans"));
        String stored = folder.toAbsolutePath().normalize().toString();
        Object result = run(folder.toString());
        assertEquals(stored, instance.get(KEY, null));
        assertNull(configuration.get(KEY, null));
        assertEquals(PlansFolderSetting.confirmation(stored), result);
    }

    @Test
    void aFolderThatDoesNotExistIsRefusedWithAOneLineReasonAndStoresNothing() throws Exception {
        String missing = tmp.resolve("missing").toString();
        IllegalStateException wrapped = assertThrows(IllegalStateException.class, () -> run(missing));
        ExecutionException refusal = assertInstanceOf(ExecutionException.class, wrapped.getCause());
        String message = refusal.getMessage();
        assertTrue(message != null && message.contains("does not exist"), "the reason names the missing folder: " + message);
        assertFalse(message.contains("\n"));
        assertNull(instance.get(KEY, null));
        assertNull(configuration.get(KEY, null));
    }
}
