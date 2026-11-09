package org.jawata.eclipse.screens;

import org.eclipse.core.runtime.IConfigurationElement;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.ui.part.ViewPart;
import org.jawata.eclipse.access.EngineCalls;

/**
 * A view showing one web screen of jawata (Sprint 28k, Amendment 3). The screen's name comes from the view's declaration, after the class
 * name: {@code class="org.jawata.eclipse.screens.ScreenView:reporting"}, so a new screen is one line in plugin.xml and no new class.
 */
public final class ScreenView extends ViewPart {

    private String screen;
    private ScreensHost host;
    private ScreenCalls calls;

    @Override
    public void setInitializationData(IConfigurationElement config, String propertyName, Object data) {
        super.setInitializationData(config, propertyName, data);
        screen = (String) data;
    }

    @Override
    public void createPartControl(Composite parent) {
        calls = new ScreenCalls(EngineCalls::call, message -> host.deliver(message), () -> ScreenTheme.of(host.control()));
        host = new ScreensHost(parent, ScreenPages.urlOf(screen), calls);
        Runnable stopWatching = ScreenTheme.watch(host.control().getDisplay(), () -> host.deliver(ScreenTheme.changed(host.control())));
        host.control().addDisposeListener(event -> {
            stopWatching.run();
            calls.close();
        });
    }

    @Override
    public void setFocus() {
        calls.refresh();
        host.control().setFocus();
    }
}
