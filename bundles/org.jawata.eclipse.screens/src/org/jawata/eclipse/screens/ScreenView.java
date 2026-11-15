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
        ScreenDialogs dialogs = new ScreenDialogs(parent.getShell(), getPartName());
        calls = new ScreenCalls(screenOf(screen, dialogs), message -> host.deliver(message), () -> ScreenTheme.of(host.control()), dialogs);
        host = new ScreensHost(parent, ScreenPages.urlOf(screen), calls);
        Runnable stopWatching = ScreenTheme.watch(host.control().getDisplay(), () -> host.deliver(ScreenTheme.changed(host.control())));
        host.control().addDisposeListener(event -> {
            stopWatching.run();
            calls.close();
        });
    }

    /** What the host answers for the screen of this name; a name it does not know answers nothing, and its page says so. */
    private static Screen screenOf(String name, ScreenDialogs dialogs) {
        return switch (name) {
            case "reporting" -> new ReportingCalls(EngineCalls::call);
            // the engine's own setting name (SettingKeys.EXPERIENCE_STORE), resolved as the engine resolves it in Eclipse
            case "memory" -> new MemoryCalls(EngineCalls::call, () -> EngineCalls.setting("jawata.experience.store").orElse("shared"), dialogs);
            default -> java.util.Map::of;
        };
    }

    /** The view was focused: the screen takes a fresh reading, and the page is told so it asks for it. */
    @Override
    public void setFocus() {
        calls.refresh();
        host.deliver("{\"kind\":\"focused\"}");
        host.control().setFocus();
    }
}
