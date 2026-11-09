package org.jawata.eclipse.screens;

import org.eclipse.core.runtime.IConfigurationElement;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.ui.part.ViewPart;

/**
 * A view showing one web screen of jawata (Sprint 28k, Amendment 3). The screen's name comes from the view's declaration, after the class
 * name: {@code class="org.jawata.eclipse.screens.ScreenView:reporting"}, so a new screen is one line in plugin.xml and no new class.
 */
public final class ScreenView extends ViewPart {

    private String screen;
    private ScreensHost host;

    @Override
    public void setInitializationData(IConfigurationElement config, String propertyName, Object data) {
        super.setInitializationData(config, propertyName, data);
        screen = (String) data;
    }

    @Override
    public void createPartControl(Composite parent) {
        host = new ScreensHost(parent, ScreenPages.urlOf(screen), call -> null);
    }

    @Override
    public void setFocus() {
        host.control().setFocus();
    }
}
