package org.jawata.eclipse.screens;

import org.eclipse.core.runtime.IConfigurationElement;
import org.eclipse.core.runtime.IExecutableExtension;
import org.eclipse.jface.preference.PreferencePage;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Shell;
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

    private final SeatDoor door = SeatDoor.ofTheEngine();
    private String screen = "";
    private SeatsCalls seats;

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
        seats = new SeatsCalls(door, "workflow".equals(screen));
        // a page of the dialog asks the person nothing of its own: Apply and Cancel are its questions
        return ScreenMount.mount(parent, screen, seats, question -> false).control();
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
            int missing = WORKFLOW_WIDTH - visibleWidth(page);
            if (missing > 0) {
                Point size = getShell().getSize();
                getShell().setSize(size.x + missing, size.y);
                getShell().layout(true, true);
            }
        }
    }

    /**
     * How much of a control's width the person sees: the narrowest client area between it and its window, since a scroller around it may be
     * narrower than the control itself.
     *
     * @param control the control
     * @return the width shown
     */
    static int visibleWidth(Control control) {
        int shown = control.getSize().x;
        for (Composite above = control.getParent(); above != null; above = above instanceof Shell ? null : above.getParent()) {
            shown = Math.min(shown, above.getClientArea().width);
        }
        return shown;
    }

    /**
     * OK and Apply: what the page held becomes the workspace's preferences, which the engine reads at the next hire. Each page holds and writes
     * only its own settings, because OK applies every open page: the Seats page the switches and the brains, the Workflow page the workflow.
     */
    @Override
    public boolean performOk() {
        if (seats != null) {
            door.store(seats.held());
        }
        return true;
    }
}
