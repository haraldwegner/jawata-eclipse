package org.jawata.eclipse.tests;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import org.eclipse.core.runtime.jobs.Job;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.FillLayout;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Shell;
import org.jawata.eclipse.chat.ChatHost;
import org.jawata.eclipse.chat.ChatPage;
import org.jawata.eclipse.chat.WorkbenchDialogs;
import org.junit.jupiter.api.Test;

/**
 * When the chat host closes, a progress its page began and did not end must not stay in Eclipse's progress area: the work the person
 * sees is finished with the host. The host is real, with the real workbench dialogs, and each test uses titles no other test uses.
 */
public class ChatHostCloseTest {

    /** A host on a shell of its own, and whether it has been closed yet. */
    private static final class Hosted {
        final ChatHost host;
        final Shell shell;
        final AtomicBoolean closed = new AtomicBoolean();

        Hosted(ChatHost host, Shell shell) {
            this.host = host;
            this.shell = shell;
        }
    }

    private static Hosted hosted() {
        AtomicReference<Hosted> made = new AtomicReference<>();
        Display.getDefault().syncExec(() -> {
            Shell created = new Shell(Display.getDefault(), SWT.SHELL_TRIM);
            created.setLayout(new FillLayout());
            ChatPage shown = new ChatPage(created);
            WorkbenchDialogs dialogs = new WorkbenchDialogs(() -> Display.getDefault().getActiveShell(), status -> { });
            ChatHost serving = new ChatHost(shown, FixedChatSettings.withoutAgent(), line -> { }, Optional::empty, dialogs);
            shown.setHandler(call -> serving.handle(call));
            created.setSize(900, 700);
            created.open();
            made.set(new Hosted(serving, created));
        });
        return made.get();
    }

    private static void onUi(Runnable work) {
        Display.getDefault().syncExec(work);
    }

    private static void close(Hosted hosted) {
        if (hosted.closed.compareAndSet(false, true)) {
            onUi(() -> hosted.host.close());
        }
    }

    private static void dispose(Hosted hosted) {
        onUi(() -> {
            if (!hosted.shell.isDisposed()) {
                hosted.shell.dispose();
            }
        });
    }

    private static String begin(String ticket, String title) {
        return "{\"op\":\"progress\",\"phase\":\"begin\",\"ticket\":\"" + ticket + "\",\"title\":\"" + title + "\"}";
    }

    private static String end(String ticket, String title) {
        return "{\"op\":\"progress\",\"phase\":\"end\",\"ticket\":\"" + ticket + "\",\"title\":\"" + title + "\"}";
    }

    /** The jobs of this title that have not finished. */
    private static boolean liveJobOf(String title) {
        for (Job job : Job.getJobManager().find(null)) {
            if (title.equals(job.getName()) && job.getState() != Job.NONE) {
                return true;
            }
        }
        return false;
    }

    private static Optional<Job> jobOf(String title) {
        for (Job job : Job.getJobManager().find(null)) {
            if (title.equals(job.getName()) && job.getState() != Job.NONE) {
                return Optional.of(job);
            }
        }
        return Optional.empty();
    }

    @Test
    public void aProgressTheHostLeftOpenLeavesNoLiveJobWhenTheHostCloses() throws Exception {
        String title = "25qf progress one";
        Hosted hosted = hosted();
        try {
            onUi(() -> hosted.host.handle(begin("t1", title)));
            Await.found("the progress job of the host", () -> jobOf(title));
            close(hosted);
            assertTrue(Await.until(() -> !liveJobOf(title)), "the progress left open by the host is still in Eclipse's progress area");
        } finally {
            close(hosted);
            dispose(hosted);
        }
    }

    @Test
    public void twoProgressesTheHostLeftOpenLeaveNoLiveJobWhenTheHostCloses() throws Exception {
        String one = "25qf progress two a";
        String two = "25qf progress two b";
        Hosted hosted = hosted();
        try {
            onUi(() -> hosted.host.handle(begin("t1", one)));
            onUi(() -> hosted.host.handle(begin("t2", two)));
            Await.found("the first progress job of the host", () -> jobOf(one));
            Await.found("the second progress job of the host", () -> jobOf(two));
            close(hosted);
            assertTrue(Await.until(() -> !liveJobOf(one)), "the first progress left open by the host is still in Eclipse's progress area");
            assertTrue(Await.until(() -> !liveJobOf(two)), "the second progress left open by the host is still in Eclipse's progress area");
        } finally {
            close(hosted);
            dispose(hosted);
        }
    }

    @Test
    public void aProgressThePageEndedLeavesNoLiveJobAndACloseAfterItIsQuiet() throws Exception {
        String title = "25qf progress three";
        Hosted hosted = hosted();
        try {
            onUi(() -> hosted.host.handle(begin("t3", title)));
            Await.found("the progress job of the page", () -> jobOf(title));
            onUi(() -> hosted.host.handle(end("t3", title)));
            assertTrue(Await.until(() -> !liveJobOf(title)), "a progress the page ended is still in Eclipse's progress area");
            close(hosted);
            assertTrue(!liveJobOf(title), "a close after the end leaves no live job of the progress");
        } finally {
            close(hosted);
            dispose(hosted);
        }
    }
}
