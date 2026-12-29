package org.jawata.eclipse.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Supplier;

import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.RGB;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.IViewPart;
import org.eclipse.ui.PlatformUI;
import org.jawata.eclipse.screens.EngineLight;
import org.jawata.eclipse.screens.EngineStatusItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;

/**
 * Sprint 28k D24 (3): the jawata status-bar item. The plain tests here read the decision of EngineLight on rows as ResolutionRows answers them;
 * the workbench tests of the item follow in this class.
 */
public class EngineStatusItemTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    /** The row of a running engine whose one project resolves. */
    private static final String RESOLVING = "{\"workspace\":\"w\",\"reachable\":true,\"healthy\":true,\"warning\":null,"
        + "\"projects\":[{\"projectKey\":\"app\",\"projectPath\":\"/a\",\"unresolved\":0,\"healthy\":true,\"problem\":null,\"remedy\":null}]}";

    /** The row of a running engine with two projects whose dependencies do not resolve. */
    private static final String TWO_UNRESOLVED = "{\"workspace\":\"w\",\"reachable\":true,\"healthy\":false,\"warning\":null,"
        + "\"projects\":[{\"projectKey\":\"app\",\"projectPath\":\"/a\",\"unresolved\":1,\"healthy\":false,\"problem\":\"x\",\"remedy\":\"y\"},"
        + "{\"projectKey\":\"lib\",\"projectPath\":\"/l\",\"unresolved\":2,\"healthy\":false,\"problem\":\"x\",\"remedy\":\"y\"}]}";

    /** The row of an engine that is down. */
    private static final String STOPPED = "{\"workspace\":\"w\",\"reachable\":false,\"healthy\":false,\"warning\":\"engine not running\",\"projects\":[]}";

    /** The row of a project that is not healthy although no dependency is unresolved. */
    private static final String NOT_HEALTHY = "{\"workspace\":\"w\",\"reachable\":true,\"healthy\":false,\"warning\":null,"
        + "\"projects\":[{\"projectKey\":\"app\",\"projectPath\":\"/a\",\"unresolved\":0,\"healthy\":false,\"problem\":\"x\",\"remedy\":\"y\"}]}";

    private static EngineLight light(String row) throws Exception {
        return EngineLight.from((ArrayNode) JSON.readTree("[" + row + "]"));
    }

    /** (a): a running engine whose projects all resolve is green, with no count and the plain text. */
    @Test
    public void aRunningEngineWhoseProjectsResolveIsGreen() throws Exception {
        EngineLight green = light(RESOLVING);

        assertEquals(EngineLight.State.GREEN, green.state());
        assertEquals(0, green.count());
        assertEquals("jawata", green.text());
        assertEquals("jawata: the engine runs and every project's dependencies resolve", green.tooltip());
    }

    /** (b): two projects with unresolved dependencies are amber, count 2, both named in the tooltip. */
    @Test
    public void twoUnresolvedProjectsAreAmberWithTheCountAndBothNames() throws Exception {
        EngineLight amber = light(TWO_UNRESOLVED);

        assertEquals(EngineLight.State.AMBER, amber.state());
        assertEquals(2, amber.count());
        assertEquals(List.of("app", "lib"), amber.projects());
        assertEquals("jawata 2", amber.text());
        assertEquals("jawata: dependencies do not resolve in app, lib", amber.tooltip());
    }

    /** (c): an engine that is down is grey, with the words engine not running as text and as tooltip. */
    @Test
    public void theEngineNotRunningIsGrey() throws Exception {
        EngineLight grey = light(STOPPED);

        assertEquals(EngineLight.State.GREY, grey.state());
        assertEquals("jawata: engine not running", grey.text());
        assertEquals("jawata: engine not running", grey.tooltip());
    }

    /** (d): a project that is not healthy, though no dependency is unresolved, still counts as not resolving. */
    @Test
    public void aProjectNotHealthyWithNoUnresolvedDependencyCountsAsNotResolving() throws Exception {
        EngineLight amber = light(NOT_HEALTHY);

        assertEquals(EngineLight.State.AMBER, amber.state());
        assertEquals(1, amber.count());
    }

    /** The health the engine answers for a workspace whose one project resolves. */
    private static final String HEALTH_RESOLVING = "{\"success\":true,\"data\":{\"workspace\":{\"healthy\":true,\"warning\":null,\"projects\":"
        + "[{\"projectKey\":\"app\",\"projectPath\":\"/a\",\"unresolvedDependencyCount\":0,\"healthy\":true,\"problem\":null,\"remedy\":null}]}}}";

    /** The health the engine answers for a workspace with two projects whose dependencies do not resolve. */
    private static final String HEALTH_TWO_UNRESOLVED = "{\"success\":true,\"data\":{\"workspace\":{\"healthy\":false,\"warning\":null,"
        + "\"projects\":[{\"projectKey\":\"app\",\"projectPath\":\"/a\",\"unresolvedDependencyCount\":1,\"healthy\":false,\"problem\":\"x\",\"remedy\":\"y\"},"
        + "{\"projectKey\":\"lib\",\"projectPath\":\"/l\",\"unresolvedDependencyCount\":2,\"healthy\":false,\"problem\":\"x\",\"remedy\":\"y\"}]}}}";

    /** The answer of an engine that is down. */
    private static final String HEALTH_STOPPED = "{\"success\":false,\"error\":{\"code\":\"ENGINE_NOT_RUNNING\",\"message\":\"The engine is not running.\"}}";

    private static final String REPORTING_VIEW = "org.jawata.eclipse.screens.reporting";

    /** Builds the item's label over a fake engine that answers the given health, on a new shell of the workbench display. */
    private static Label createItem(String health) {
        BiFunction<String, String, String> engine = (tool, args) -> health;
        return ui(() -> (Label) new EngineStatusItem(engine, "w").create(new Shell(PlatformUI.getWorkbench().getDisplay())));
    }

    /**
     * Answers the label's real foreground colour on the display's thread, after the display has
     * processed its pending events, so that the CSS theme engine has had its turn to restyle the label.
     */
    private static RGB foregroundAfterEvents(Label item) {
        return ui(() -> {
            Display display = item.getDisplay();
            for (int round = 0; round < 5; round++) {
                while (display.readAndDispatch()) {
                    // process pending events
                }
            }
            return item.getForeground().getRGB();
        });
    }

    /** Runs the work on the display's own thread and answers what it returns. */
    @SuppressWarnings("unchecked")
    private static <T> T ui(Supplier<T> work) {
        Display display = PlatformUI.getWorkbench().getDisplay();
        Object[] answer = new Object[1];
        display.syncExec(() -> answer[0] = work.get());
        return (T) answer[0];
    }

    /** (e): over a fake engine whose projects resolve, the label reads jawata, the state is GREEN and the colour the GREEN one. */
    @Test
    public void theItemIsGreenWhenTheProjectsResolve() {
        Label item = createItem(HEALTH_RESOLVING);

        assertEquals("jawata", ui(item::getText));
        assertEquals("GREEN", ui(() -> item.getData("jawata.engineState")));
        assertEquals(new RGB(46, 160, 67), foregroundAfterEvents(item));
    }

    /** (f): with two unresolved projects the label reads jawata 2, the state is AMBER and the colour the AMBER one. */
    @Test
    public void theItemIsAmberWithTheCountWhenProjectsDoNotResolve() {
        Label item = createItem(HEALTH_TWO_UNRESOLVED);

        assertEquals("jawata 2", ui(item::getText));
        assertEquals("AMBER", ui(() -> item.getData("jawata.engineState")));
        assertEquals(new RGB(224, 138, 0), foregroundAfterEvents(item));
    }

    /** (g): over a stopped engine the label reads jawata: engine not running, the state is GREY and the colour the GREY one. */
    @Test
    public void theItemIsGreyWhenTheEngineIsStopped() {
        Label item = createItem(HEALTH_STOPPED);

        assertEquals("jawata: engine not running", ui(item::getText));
        assertEquals("GREY", ui(() -> item.getData("jawata.engineState")));
        assertEquals(new RGB(128, 128, 128), foregroundAfterEvents(item));
    }

    /** (h): the mouseover of the amber item names both projects that do not resolve. */
    @Test
    public void theMouseoverOfTheAmberItemNamesBothProjects() {
        Label item = createItem(HEALTH_TWO_UNRESOLVED);

        assertEquals("jawata: dependencies do not resolve in app, lib", ui(item::getToolTipText));
    }

    /** (i): a click on the item opens the Reporting view in the active page. */
    @Test
    public void aClickOpensTheReportingView() {
        Label item = createItem(HEALTH_TWO_UNRESOLVED);

        ui(() -> {
            Event click = new Event();
            click.type = SWT.MouseUp;
            click.button = 1;
            item.notifyListeners(SWT.MouseUp, click);
            return null;
        });
        IViewPart view = ui(() -> PlatformUI.getWorkbench().getActiveWorkbenchWindow().getActivePage().findView(REPORTING_VIEW));

        assertNotNull(view, "the Reporting view is open in the active page");
    }

    /** Closes the Reporting view if a test left it open, so that no later class of this test JVM finds it in the window. */
    @AfterEach
    public void closeTheReportingView() {
        ui(() -> {
            if (PlatformUI.getWorkbench().getActiveWorkbenchWindow() != null) {
                var page = PlatformUI.getWorkbench().getActiveWorkbenchWindow().getActivePage();
                IViewPart view = page == null ? null : page.findView(REPORTING_VIEW);
                if (view != null) {
                    page.hideView(view);
                }
            }
            return null;
        });
    }
}
