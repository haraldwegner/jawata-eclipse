package org.jawata.eclipse.tests;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Shell;
import org.jawata.eclipse.access.EngineCalls;
import org.jawata.eclipse.host.EngineStartup;
import org.jawata.eclipse.screens.ScreensHost;
import org.junit.jupiter.api.Test;
import org.osgi.framework.FrameworkUtil;
import org.osgi.framework.namespace.BundleNamespace;
import org.osgi.framework.namespace.PackageNamespace;
import org.osgi.framework.wiring.BundleWiring;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Plan Stage 25f (Amendment 3): a screen reaches the engine as text and as nothing else. The boundary is read from the running framework's
 * wiring rather than from the manifest's text, because the wiring is what a screen can actually load.
 */
public class ScreensBundleTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    private static BundleWiring wiring() {
        return FrameworkUtil.getBundle(ScreensHost.class).adapt(BundleWiring.class);
    }

    private static JsonNode called(String tool, String arguments) throws Exception {
        Await.found("the workbench started the engine", EngineStartup::running);
        return JSON.readTree(EngineCalls.call(tool, arguments));
    }

    @Test
    public void aToolCallReturnsTheToolsAnswerAsText() throws Exception {
        JsonNode answer = called("health_check", "{}");

        assertTrue(answer.path("success").asBoolean(), "health_check answers: " + answer);
        assertFalse(answer.path("data").isMissingNode(), "and carries what it found: " + answer);
    }

    @Test
    public void aToolTheEngineDoesNotHaveIsSaidInTheAnswer() throws Exception {
        JsonNode answer = called("no_such_tool", "{}");

        assertFalse(answer.path("success").asBoolean(), "an unknown tool does not succeed: " + answer);
        assertEquals("UNKNOWN_TOOL", answer.path("error").path("code").asText(), answer.toString());
    }

    @Test
    public void argumentsThatAreNotJsonAreSaidInTheAnswer() throws Exception {
        JsonNode answer = called("health_check", "{not json");

        assertFalse(answer.path("success").asBoolean(), "unreadable arguments do not succeed: " + answer);
        assertEquals("BAD_ARGUMENTS", answer.path("error").path("code").asText(), answer.toString());
    }

    @Test
    public void ofTheEngineSideTheScreensReachOnlyTheTextDoorAndTheChatsWidget() {
        List<String> reached = wiring().getRequiredWires(PackageNamespace.PACKAGE_NAMESPACE).stream()
            .map(wire -> (String) wire.getCapability().getAttributes().get(PackageNamespace.PACKAGE_NAMESPACE))
            .filter(name -> name.startsWith("org.jawata"))
            .sorted()
            .toList();

        assertEquals(List.of("org.jawata.eclipse.access", "org.jawata.eclipse.chat"), reached, "the packages under org.jawata the screens bundle is wired to");
    }

    @Test
    public void theScreensRequireNoJawataBundle() {
        List<String> required = wiring().getRequiredWires(BundleNamespace.BUNDLE_NAMESPACE).stream()
            .map(wire -> wire.getProvider().getSymbolicName())
            .filter(name -> name.startsWith("org.jawata"))
            .toList();

        assertEquals(List.of(), required, "the jawata bundles the screens bundle requires");
    }

    @Test
    public void anAnswerArrivingAfterTheScreenClosedGoesNowhere() {
        ScreensHost host = UiThread.call(() -> {
            Shell shell = new Shell(Display.getDefault());
            ScreensHost shown = new ScreensHost(shell, "about:blank", call -> null);
            shell.dispose();
            return shown;
        });

        assertDoesNotThrow(() -> host.deliver("{}"), "the screen is closed, the answer has nowhere to go");
    }
}
