package org.jawata.eclipse.screens;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URL;
import java.nio.file.Path;

import org.eclipse.core.runtime.FileLocator;
import org.eclipse.core.runtime.Platform;
import org.osgi.framework.Bundle;

/** Where a screen's web page lies inside this bundle (Sprint 28k, Amendment 3): one built page, with the screen named after the # mark. */
final class ScreenPages {

    private static final String BUNDLE = "org.jawata.eclipse.screens";
    private static final String PAGE = "page/index.html";

    private ScreenPages() {
    }

    /**
     * The address of one screen.
     *
     * @param screen the screen's name, as the page knows it
     * @return a file address the browser widget can open
     */
    static String urlOf(String screen) {
        Bundle bundle = Platform.getBundle(BUNDLE);
        URL folder = bundle == null ? null : bundle.getEntry("page/");
        if (folder == null || bundle.getEntry(PAGE) == null) {
            throw new IllegalStateException(BUNDLE + " carries no " + PAGE + ": scripts/build-screens-page.sh was not run");
        }
        try {
            // the folder, not index.html alone: copying one file out of a packed bundle leaves screens.js behind
            return Path.of(FileLocator.toFileURL(folder).getPath()).resolve("index.html").toUri() + "#" + screen;
        } catch (IOException unreadable) {
            throw new UncheckedIOException(unreadable);
        }
    }
}
