package org.jawata.eclipse.tests;

import org.jawata.eclipse.chat.ChatCore;
import org.junit.jupiter.api.extension.AfterAllCallback;
import org.junit.jupiter.api.extension.ExtensionContext;

/**
 * Sprint 28k, Stage 25q, slice c: a test class that starts the workbench's chat core ends it when the class is done, so that the
 * next class finds the static slot empty and starts its own core. Without it a core left running by one class leaves the next
 * class's test host without an agent to hear (ChatCoreLifetimeTest, ChatCommandsTest).
 */
public class ChatCoreEnded implements AfterAllCallback {

    @Override
    public void afterAll(ExtensionContext context) {
        UiThread.call(() -> {
            if (ChatCore.isRunning()) {
                ChatCore.get().shutdown();
            }
            return null;
        });
    }
}
