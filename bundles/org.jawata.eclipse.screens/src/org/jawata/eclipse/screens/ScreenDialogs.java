package org.jawata.eclipse.screens;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;
import java.util.function.Supplier;

import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.FileDialog;
import org.eclipse.swt.widgets.Shell;

/**
 * The person's side of a screen's calls, in Eclipse's own dialogs (Sprint 28k, Amendment 3): a question answered yes or no, and the two file
 * dialogs. Each is called from the worker that answers the call and shown on the interface thread, which the page's call has already let go.
 * A window that has closed answers no and chooses no file.
 */
final class ScreenDialogs implements Predicate<String>, MemoryCalls.Files {

    private final Shell shell;
    private final String title;

    /**
     * @param shell the window the dialogs belong to
     * @param title the title of a question, the name of the view that asks it
     */
    ScreenDialogs(Shell shell, String title) {
        this.shell = shell;
        this.title = title;
    }

    @Override
    public boolean test(String question) {
        return shown(() -> MessageDialog.openConfirm(shell, title, question), false);
    }

    @Override
    public Optional<String> open(String dialogTitle, List<String> extensions) {
        return shown(() -> Optional.ofNullable(dialog(SWT.OPEN, dialogTitle, extensions).open()), Optional.empty());
    }

    @Override
    public Optional<String> save(String dialogTitle, String name, List<String> extensions) {
        return shown(() -> {
            FileDialog dialog = dialog(SWT.SAVE, dialogTitle, extensions);
            dialog.setFileName(name);
            dialog.setOverwrite(true);
            return Optional.ofNullable(dialog.open());
        }, Optional.empty());
    }

    private FileDialog dialog(int style, String dialogTitle, List<String> extensions) {
        FileDialog dialog = new FileDialog(shell, style);
        dialog.setText(dialogTitle);
        if (!extensions.isEmpty()) {
            dialog.setFilterExtensions(extensions.stream().map(extension -> "*." + extension).toArray(String[]::new));
        }
        return dialog;
    }

    private <T> T shown(Supplier<T> dialog, T closed) {
        if (shell.isDisposed()) {
            return closed;
        }
        AtomicReference<T> answer = new AtomicReference<>(closed);
        shell.getDisplay().syncExec(() -> {
            if (!shell.isDisposed()) {
                answer.set(dialog.get());
            }
        });
        return answer.get();
    }
}
