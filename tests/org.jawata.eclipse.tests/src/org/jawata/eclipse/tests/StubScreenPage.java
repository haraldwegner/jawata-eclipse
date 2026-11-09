package org.jawata.eclipse.tests;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;

import org.eclipse.jface.preference.PreferencePage;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.ui.IWorkbench;
import org.eclipse.ui.IWorkbenchPreferencePage;
import org.jawata.eclipse.chat.ChatPage;

/** A real preference page holding the stub web page (plan Stage 25c, M0). */
public class StubScreenPage extends PreferencePage implements IWorkbenchPreferencePage {

    static final String ID = "org.jawata.eclipse.tests.stubScreenPage";
    static final AtomicReference<ChatPage> SHOWN = new AtomicReference<>();
    static final List<String> CALLS = new CopyOnWriteArrayList<>();
    /** The width the page asks the dialog for; 0 asks for nothing in particular. */
    static volatile int wantedWidth;

    @Override
    public void init(IWorkbench workbench) {
        // nothing to read
    }

    @Override
    protected Control createContents(Composite parent) {
        ChatPage page = new ChatPage(parent, StubScreen.url());
        page.setHandler(call -> {
            CALLS.add(call);
            return null;
        });
        SHOWN.set(page);
        return page;
    }

    @Override
    protected Point doComputeSize() {
        return wantedWidth > 0 ? new Point(wantedWidth, 400) : super.doComputeSize();
    }
}
