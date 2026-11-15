package org.jawata.eclipse.screens;

import java.util.Map;
import java.util.Optional;

import org.eclipse.core.runtime.IConfigurationElement;
import org.eclipse.core.runtime.IExecutableExtension;
import org.eclipse.jface.preference.PreferencePage;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.ui.IWorkbench;
import org.eclipse.ui.IWorkbenchPreferencePage;
import org.jawata.eclipse.access.SeatDoor;

/**
 * A page of Preferences showing one of jawata's web screens (Sprint 28k, Amendment 3, Stage 25j): Seats or Workflow, named after the class in
 * plugin.xml ({@code class="org.jawata.eclipse.screens.ScreenPreferencePage:seats"}). A change is held by the page until Apply or OK, which
 * write the workspace's Eclipse preferences and no file; Cancel takes every held change back. Each page says when a change takes hold.
 */
public final class ScreenPreferencePage extends PreferencePage implements IWorkbenchPreferencePage, IExecutableExtension {

    /** The width the Workflow chart needs, measured on the studio's view: its boxes and the Helpers beside main. */
    static final int WORKFLOW_WIDTH = 791;

    private String screen = "";
    private SeatsCalls seats;
    private ScreenCalls calls;
    private ScreensHost host;

    @Override
    public void setInitializationData(IConfigurationElement config, String propertyName, Object data) {
        screen = data instanceof String name ? name : "";
    }

    @Override
    public void init(IWorkbench workbench) {
        noDefaultButton();
        setDescription(switch (screen) {
            case "seats" -> "A seat is a narrow role an agent takes. Changes take effect when you press Apply, from the next hire.";
            case "workflow" -> "Who hires whom. A seat sits under the seat that hires it, and only that seat can hire it. "
                + "Changes take effect when you press Apply, from the next connection.";
            default -> "";
        });
    }

    @Override
    protected Control createContents(Composite parent) {
        seats = new SeatsCalls(new SeatsCalls.Door() {
            @Override
            public String seats(Map<String, String> proposed) {
                return SeatDoor.seats(proposed);
            }

            @Override
            public String workflow(Map<String, String> proposed) {
                return SeatDoor.workflow(proposed);
            }

            @Override
            public Optional<String> check(Map<String, String> proposed) {
                return SeatDoor.check(proposed);
            }

            @Override
            public String brains() {
                return SeatDoor.brains();
            }

            @Override
            public String probe(String brain, String model) {
                return SeatDoor.probe(brain, model);
            }
        }, SeatDoor.stored(), "workflow".equals(screen));
        calls = new ScreenCalls(seats, message -> host.deliver(message), () -> ScreenTheme.of(host.control()));
        host = new ScreensHost(parent, ScreenPages.urlOf(screen), calls);
        Runnable stopWatching = ScreenTheme.watch(host.control().getDisplay(), () -> host.deliver(ScreenTheme.changed(host.control())));
        host.control().addDisposeListener(event -> {
            stopWatching.run();
            calls.close();
        });
        return host.control();
    }

    /** The Workflow chart asks for its width, so all of it can be reached, shown or by scrolling sideways. */
    @Override
    protected Point doComputeSize() {
        return "workflow".equals(screen) ? new Point(WORKFLOW_WIDTH, 480) : new Point(640, 480);
    }

    /**
     * Shown: the Workflow page widens the dialog until the chart fits, because Preferences opens at its own width and does not grow for the
     * page it opens on, which left the chart in a scroller the person saw only part of (measured at C25c: 542 of 791 shown).
     */
    @Override
    public void setVisible(boolean visible) {
        super.setVisible(visible);
        Control page = getControl();
        if (visible && "workflow".equals(screen) && page != null && !page.isDisposed()) {
            int missing = WORKFLOW_WIDTH - page.getSize().x;
            if (missing > 0) {
                Point size = getShell().getSize();
                getShell().setSize(size.x + missing, size.y);
                getShell().layout(true, true);
            }
        }
    }

    /**
     * OK and Apply: what the page held becomes the workspace's preferences, which the engine reads at the next hire. Each page writes only its
     * own settings, because OK applies every open page: the Seats page writes on and off and the brains, the Workflow page the workflow.
     */
    @Override
    public boolean performOk() {
        if (seats != null) {
            Map<String, String> held = seats.held();
            SeatDoor.store("workflow".equals(screen) ? Map.of(SeatsCalls.WORKFLOW, held.get(SeatsCalls.WORKFLOW))
                : Map.of(SeatsCalls.OFF, held.get(SeatsCalls.OFF), SeatsCalls.BRAINS, held.get(SeatsCalls.BRAINS)));
        }
        return true;
    }
}
