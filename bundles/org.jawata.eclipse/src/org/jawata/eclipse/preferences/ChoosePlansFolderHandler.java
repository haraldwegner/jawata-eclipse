package org.jawata.eclipse.preferences;

import java.util.Optional;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.commands.ExecutionException;
import org.eclipse.core.runtime.preferences.ConfigurationScope;
import org.eclipse.core.runtime.preferences.IEclipsePreferences;
import org.eclipse.core.runtime.preferences.InstanceScope;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.swt.widgets.DirectoryDialog;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.IWorkbenchWindow;
import org.eclipse.ui.handlers.HandlerUtil;
import org.jawata.eclipse.host.EclipseEngine;
import org.jawata.eclipse.host.PlansFolderSetting;

/**
 * Choose plans folder (Sprint 28k, Stage 25o): the command that stores the plans folder of this workspace through
 * {@link PlansFolderSetting}. It takes effect when Eclipse is restarted.
 */
public final class ChoosePlansFolderHandler extends AbstractHandler {

    /** The id plugin.xml gives the command. */
    public static final String COMMAND_ID = "org.jawata.eclipse.choosePlansFolder";

    /** The optional parameter that names the folder, so a script or a test need not use the folder dialog. */
    public static final String FOLDER_PARAMETER = COMMAND_ID + ".folder";

    private static final String TITLE = "Choose plans folder";

    /** The three dialogs the dialog branch shows, so the branch can be tested without a display. */
    public interface Dialogs {

        /** @return the folder the person picked, or empty when the dialog was cancelled */
        Optional<String> pick(String title, Optional<String> startAt);

        /**
         * Shows the refusal text under the title; called when the picked folder is refused.
         *
         * @param title the dialog title
         * @param text the refusal text shown to the person
         */
        void showError(String title, String text);

        /**
         * Shows the confirmation text under the title; called after the picked folder is stored.
         *
         * @param title the dialog title
         * @param text the confirmation text shown to the person
         */
        void showInformation(String title, String text);
    }

    /**
     * The dialog branch of {@link #execute}: picks a folder, stores it and shows the outcome.
     *
     * @return null
     */
    public Object chooseWith(PlansFolderSetting setting, Dialogs dialogs) {
        Optional<String> picked = dialogs.pick(TITLE, setting.current());
        if (!picked.isPresent()) {
            return null;
        }
        Optional<String> refusal = setting.choose(picked.get());
        if (refusal.isPresent()) {
            dialogs.showError(TITLE, refusal.get());
            return null;
        }
        dialogs.showInformation(TITLE, PlansFolderSetting.confirmation(setting.current().orElse(picked.get())));
        return null;
    }

    /** The {@link Dialogs} of the workbench: a directory dialog and message boxes over the given shell. */
    private static final class ShellDialogs implements Dialogs {

        private final Shell shell;

        ShellDialogs(Shell shell) {
            this.shell = shell;
        }

        @Override
        public Optional<String> pick(String title, Optional<String> startAt) {
            DirectoryDialog chooser = new DirectoryDialog(shell);
            chooser.setText(title);
            startAt.ifPresent(chooser::setFilterPath);
            return Optional.ofNullable(chooser.open());
        }

        @Override
        public void showError(String title, String text) {
            MessageDialog.openError(shell, title, text);
        }

        @Override
        public void showInformation(String title, String text) {
            MessageDialog.openInformation(shell, title, text);
        }
    }

    @Override
    public Object execute(ExecutionEvent event) throws ExecutionException {
        IEclipsePreferences instance = InstanceScope.INSTANCE.getNode(EclipseEngine.PLUGIN_ID);
        IEclipsePreferences configuration = ConfigurationScope.INSTANCE.getNode(EclipseEngine.PLUGIN_ID);
        PlansFolderSetting setting = new PlansFolderSetting(instance, configuration);
        String named = event.getParameter(FOLDER_PARAMETER);
        if (named != null) {
            Optional<String> refusal = setting.choose(named);
            if (refusal.isPresent()) {
                throw new ExecutionException(refusal.get());
            }
            return PlansFolderSetting.confirmation(setting.current().orElse(named));
        }
        IWorkbenchWindow window = HandlerUtil.getActiveWorkbenchWindowChecked(event);
        return chooseWith(setting, new ShellDialogs(window.getShell()));
    }
}
