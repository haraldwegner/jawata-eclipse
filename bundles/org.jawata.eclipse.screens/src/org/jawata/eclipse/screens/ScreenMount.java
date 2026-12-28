package org.jawata.eclipse.screens;

import java.time.Duration;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Predicate;

import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.jawata.eclipse.access.EngineCalls;

/**
 * One of jawata's web screens put on a composite (Sprint 28k, Amendment 3): the calls it may make, the page that shows it, the theme it is
 * told about and the clean-up when it closes. A view and a preference page differ only in what the screen answers and what they do with it.
 */
final class ScreenMount {

    /** What each screen a view shows answers, by name; a screen of the Preferences dialog is built by its page, which holds its changes. */
    private static final Map<String, Function<ScreenDialogs, Screen>> VIEWS = Map.of(
        "reporting", dialogs -> new ReportingCalls(EngineCalls::call, Duration.ofSeconds(30), workspaceName()),
        "memory", dialogs -> new MemoryCalls(EngineCalls::call, () -> EngineCalls.storeSetting().orElse("shared"), dialogs));

    private final ScreenCalls calls;
    private ScreensHost host;

    /**
     * The workspace's name as the resolution status shows it: the last segment of the workspace's location, or the plain name when there is
     * no location.
     *
     * @return the name, never empty
     */
    static String workspaceName() {
        var location = org.eclipse.core.runtime.Platform.getInstanceLocation();
        if (location == null || location.getURL() == null) {
            return "Eclipse workspace";
        }
        String path = location.getURL().getPath().replaceAll("/+$", "");
        String name = path.substring(path.lastIndexOf('/') + 1);
        return name.isEmpty() ? "Eclipse workspace" : name;
    }

    private ScreenMount(Composite parent, String screen, Screen answers, Predicate<String> ask) {
        calls = new ScreenCalls(answers, message -> host.deliver(message), () -> ScreenTheme.of(host.control()), ask);
        host = new ScreensHost(parent, ScreenPages.urlOf(screen), calls);
        Runnable stopWatching = ScreenTheme.watch(host.control(), () -> host.deliver(ScreenTheme.changed(host.control())));
        host.control().addDisposeListener(event -> {
            stopWatching.run();
            calls.close();
        });
    }

    /**
     * Shows a screen on this composite.
     *
     * @param parent  where it goes
     * @param screen  its name, which names its page
     * @param answers what it may ask, and the answers
     * @param ask     the person's yes or no to a question an answer asks first
     * @return the mounted screen
     */
    static ScreenMount mount(Composite parent, String screen, Screen answers, Predicate<String> ask) {
        return new ScreenMount(parent, screen, answers, ask);
    }

    /**
     * What a view shows for the screen of this name; a name no view shows answers nothing, and its page says so.
     *
     * @param name    the screen's name
     * @param dialogs the view's questions to the person
     * @return what the screen answers
     */
    static Screen forView(String name, ScreenDialogs dialogs) {
        Function<ScreenDialogs, Screen> made = VIEWS.get(name);
        return made == null ? Map::of : made.apply(dialogs);
    }

    /** The page's control. */
    Control control() {
        return host.control();
    }

    /** The screen was focused: it takes a fresh reading, and the page is told so it asks for it. */
    void focused() {
        calls.refresh();
        host.deliver("{\"kind\":\"focused\"}");
        host.control().setFocus();
    }
}
