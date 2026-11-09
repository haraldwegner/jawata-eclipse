package org.jawata.eclipse.tests;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;

import org.eclipse.core.runtime.FileLocator;
import org.eclipse.swt.browser.Browser;
import org.jawata.eclipse.chat.ChatPage;
import org.osgi.framework.FrameworkUtil;

/** The stub web page of plan Stage 25c (M0): one input field and a place for what Java delivers. */
final class StubScreen {

    private StubScreen() {
    }

    /** The address of the stub page this bundle ships. */
    static String url() {
        try {
            return Path.of(FileLocator.toFileURL(FrameworkUtil.getBundle(StubScreen.class).getEntry("resources/screen-stub/index.html")).getPath())
                .toUri().toString();
        } catch (IOException unreadable) {
            throw new UncheckedIOException(unreadable);
        }
    }

    /** The browser widget inside a page. */
    static Browser browserOf(ChatPage page) {
        return (Browser) page.getChildren()[0];
    }
}
