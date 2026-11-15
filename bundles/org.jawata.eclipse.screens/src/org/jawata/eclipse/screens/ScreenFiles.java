package org.jawata.eclipse.screens;

import java.util.List;
import java.util.Optional;

/**
 * The file dialogs a screen's page may ask for (Sprint 28k, Amendment 3): the person chooses a file to read or a place to write, and the page
 * learns only the path the person chose.
 */
public interface ScreenFiles {

    /**
     * @param title      the dialog's title
     * @param extensions the file name extensions offered, without the dot
     * @return the file the person chose, or empty when they cancelled
     */
    Optional<String> open(String title, List<String> extensions);

    /**
     * @param title      the dialog's title
     * @param name       the file name the dialog suggests
     * @param extensions the file name extensions offered, without the dot
     * @return where the person chose to write, or empty when they cancelled
     */
    Optional<String> save(String title, String name, List<String> extensions);
}
