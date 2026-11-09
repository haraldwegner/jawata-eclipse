package org.jawata.eclipse.tests;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;

import org.eclipse.swt.widgets.Composite;
import org.eclipse.ui.part.ViewPart;
import org.jawata.eclipse.chat.ChatPage;

/** A real view holding the stub web page (plan Stage 25c, M0). */
public class StubScreenView extends ViewPart {

    static final String ID = "org.jawata.eclipse.tests.stubScreenView";
    static final AtomicReference<ChatPage> SHOWN = new AtomicReference<>();
    static final List<String> CALLS = new CopyOnWriteArrayList<>();

    @Override
    public void createPartControl(Composite parent) {
        ChatPage page = new ChatPage(parent, StubScreen.url());
        page.setHandler(call -> {
            CALLS.add(call);
            return null;
        });
        SHOWN.set(page);
    }

    @Override
    public void setFocus() {
        ChatPage page = SHOWN.get();
        if (page != null && !page.isDisposed()) {
            page.setFocus();
        }
    }
}
