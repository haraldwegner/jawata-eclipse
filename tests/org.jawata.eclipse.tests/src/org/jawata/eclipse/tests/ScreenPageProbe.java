package org.jawata.eclipse.tests;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Optional;

import org.eclipse.swt.SWT;
import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Event;

/**
 * Reaching one of jawata's web screens from a test, as the person sees it (Sprint 28k, Amendment 3, Stage 25j): the page in a window by the
 * screen's name, a script run in it, its text, and a native button of the window pressed by its label. Every call is on the interface thread.
 */
final class ScreenPageProbe {

    private ScreenPageProbe() {
    }

    /** The browser of the screen with this name inside {@code root}, when it is there. */
    static Optional<Browser> page(Composite root, String screen) {
        return UiThread.call(() -> {
            Deque<Control> toVisit = new ArrayDeque<>();
            toVisit.add(root);
            while (!toVisit.isEmpty()) {
                Control control = toVisit.pop();
                if (control instanceof Browser found && !found.isDisposed() && found.getUrl().endsWith("#" + screen)) {
                    return Optional.of(found);
                }
                if (control instanceof Composite composite) {
                    toVisit.addAll(List.of(composite.getChildren()));
                }
            }
            return Optional.empty();
        });
    }

    /** Runs a script in the page and gives what it returned, as text. */
    static String script(Browser browser, String body) {
        return UiThread.call(() -> String.valueOf(browser.evaluate(body)));
    }

    /** The page's text. */
    static String text(Browser browser) {
        return script(browser, "return document.body ? document.body.textContent : ''");
    }

    /** Presses the native button with this label inside {@code root}, as a click would; false when there is none. */
    static boolean press(Composite root, String label) {
        return UiThread.call(() -> {
            Deque<Control> toVisit = new ArrayDeque<>();
            toVisit.add(root);
            while (!toVisit.isEmpty()) {
                Control control = toVisit.pop();
                if (control instanceof Button button && label.equals(button.getText().replace("&", "")) && button.isEnabled()) {
                    button.notifyListeners(SWT.Selection, new Event());
                    return true;
                }
                if (control instanceof Composite composite) {
                    toVisit.addAll(List.of(composite.getChildren()));
                }
            }
            return false;
        });
    }
}
