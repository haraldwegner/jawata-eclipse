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
        Shell shell = window.getShell();
        DirectoryDialog chooser = new DirectoryDialog(shell);
        chooser.setText(TITLE);
        setting.current().ifPresent(chooser::setFilterPath);
        String picked = chooser.open();
        if (picked == null) {
            return null;
        }
        Optional<String> refusal = setting.choose(picked);
        if (refusal.isPresent()) {
            MessageDialog.openError(shell, TITLE, refusal.get());
            return null;
        }
        MessageDialog.openInformation(shell, TITLE, PlansFolderSetting.confirmation(setting.current().orElse(picked)));
        return null;
    }
}
