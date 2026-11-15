package org.jawata.eclipse.screens;

import java.util.Map;

/**
 * What the host answers for one of jawata's screens (Sprint 28k, Amendment 3): the calls its page may make, by the name the page uses. A call
 * not named here never reaches the engine.
 */
public interface Screen {

    /**
     * The calls this screen's page may make.
     *
     * @return each call by the name the page sends
     */
    Map<String, ScreenCall> calls();

    /** The view was focused: a screen that keeps a reading takes a fresh one next time it is asked. */
    default void focused() {
    }
}
