package org.jawata.eclipse.screens;

import java.util.function.BiFunction;

import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.Status;
import org.eclipse.core.runtime.jobs.Job;
import org.eclipse.swt.SWT;
import org.eclipse.swt.events.MouseAdapter;
import org.eclipse.swt.events.MouseEvent;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.RGB;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Label;
import org.eclipse.ui.PartInitException;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.menus.WorkbenchWindowControlContribution;
import org.jawata.eclipse.access.EngineCalls;

/**
 * The jawata item in the status bar (Sprint 28k D24 (3)): a label whose colour and text show the engine's state, with its mouseover naming the
 * projects that do not resolve; a click opens the Reporting view. One background job reads the engine every thirty seconds and updates the label
 * in the display thread; the job is cancelled with the label.
 */
public final class EngineStatusItem extends WorkbenchWindowControlContribution {

    /** The widget data key under which the label carries the state's name, GREEN, AMBER or GREY. */
    public static final String STATE_KEY = "jawata.engineState";

    /** The widget data key under which the label carries the colour it was given, as an RGB value. */
    public static final String COLOUR_KEY = "jawata.engineColour";

    private static final String REPORTING_VIEW = "org.jawata.eclipse.screens.reporting";
    private static final long INTERVAL_MILLIS = 30_000L;

    private final BiFunction<String, String, String> engine;
    private final String workspace;
    private Label label;
    private Color colour;
    private Job job;

    /** The item the workbench builds: it reads the engine through EngineCalls in this workspace. */
    public EngineStatusItem() {
        this(EngineCalls::call, ScreenMount.workspaceName());
    }

    /**
     * The item over a given engine function, for a test.
     *
     * @param engine    runs one tool, given and answering JSON text
     * @param workspace the name the workspace row shows
     */
    public EngineStatusItem(BiFunction<String, String, String> engine, String workspace) {
        this.engine = engine;
        this.workspace = workspace;
    }

    /**
     * Builds the item's label in the given parent, shows the state read now and starts the job that reads it again every thirty seconds.
     *
     * @param parent the status bar
     * @return the label
     */
    public Control create(Composite parent) {
        label = new Label(parent, SWT.CENTER);
        label.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseUp(MouseEvent click) {
                openReporting();
            }
        });
        label.addDisposeListener(event -> dispose());
        EngineLight now = read();
        if (now != null) {
            show(now);
        }
        job = new Job("jawata engine status") {
            @Override
            protected IStatus run(IProgressMonitor monitor) {
                EngineLight reading = read();
                Label shown = label;
                if (reading != null && shown != null && !shown.isDisposed()) {
                    shown.getDisplay().asyncExec(() -> {
                        if (!shown.isDisposed()) {
                            show(reading);
                        }
                    });
                }
                schedule(INTERVAL_MILLIS);
                return Status.OK_STATUS;
            }
        };
        job.setSystem(true);
        job.schedule(INTERVAL_MILLIS);
        return label;
    }

    @Override
    protected Control createControl(Composite parent) {
        return create(parent);
    }

    /** Reads the rows of the engine; null when the engine's answer cannot be read, so the label keeps what it showed. */
    private EngineLight read() {
        try {
            return EngineLight.from(ResolutionRows.read(engine, workspace));
        } catch (IllegalStateException unreadable) {
            return null;
        }
    }

    /** Shows the state in the label: its text, its mouseover, its state name in the widget data and its colour. */
    private void show(EngineLight state) {
        label.setText(state.text());
        label.setToolTipText(state.tooltip());
        label.setData(STATE_KEY, state.state().name());
        if (colour != null) {
            colour.dispose();
        }
        RGB rgb = rgbOf(state.state());
        label.setData(COLOUR_KEY, rgb);
        colour = new Color(label.getDisplay(), rgb);
        label.setData("org.eclipse.e4.ui.css.disabled", Boolean.TRUE);
        label.setForeground(colour);
    }

    private static RGB rgbOf(EngineLight.State state) {
        switch (state) {
            case GREEN:
                return new RGB(46, 160, 67);
            case AMBER:
                return new RGB(224, 138, 0);
            default:
                return new RGB(128, 128, 128);
        }
    }

    /** Opens the Reporting view in the active page of the active window. */
    private static void openReporting() {
        try {
            PlatformUI.getWorkbench().getActiveWorkbenchWindow().getActivePage().showView(REPORTING_VIEW);
        } catch (PartInitException failed) {
            throw new IllegalStateException(failed);
        }
    }

    /** Cancels the job and releases the colour when the item goes. */
    @Override
    public void dispose() {
        super.dispose();
        if (job != null) {
            job.cancel();
        }
        if (colour != null && !colour.isDisposed()) {
            colour.dispose();
        }
    }
}
