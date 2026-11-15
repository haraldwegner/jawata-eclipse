package org.jawata.eclipse.screens;

import org.eclipse.core.runtime.IConfigurationElement;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.ui.part.ViewPart;

/**
 * A view showing one web screen of jawata (Sprint 28k, Amendment 3). The screen's name comes from the view's declaration, after the class
 * name: {@code class="org.jawata.eclipse.screens.ScreenView:reporting"}, and what it answers from {@link ScreenMount#forView}, so a new screen
 * is one line in plugin.xml and one in that registry, and no new class.
 */
public final class ScreenView extends ViewPart {

    private String screen;
    private ScreenMount mounted;

    @Override
    public void setInitializationData(IConfigurationElement config, String propertyName, Object data) {
        super.setInitializationData(config, propertyName, data);
        screen = (String) data;
    }

    @Override
    public void createPartControl(Composite parent) {
        ScreenDialogs dialogs = new ScreenDialogs(parent.getShell(), getPartName());
        mounted = ScreenMount.mount(parent, screen, ScreenMount.forView(screen, dialogs), dialogs);
    }

    /** The view was focused: the screen takes a fresh reading, and the page is told so it asks for it. */
    @Override
    public void setFocus() {
        mounted.focused();
    }
}
