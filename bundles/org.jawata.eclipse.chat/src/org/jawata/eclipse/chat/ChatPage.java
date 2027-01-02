package org.jawata.eclipse.chat;

import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.util.Optional;
import java.util.function.Function;

import org.eclipse.core.runtime.FileLocator;
import org.eclipse.swt.SWT;
import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.browser.BrowserFunction;
import org.eclipse.swt.browser.ProgressAdapter;
import org.eclipse.swt.browser.ProgressEvent;
import org.eclipse.swt.layout.FillLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Display;
import org.osgi.framework.Bundle;
import org.osgi.framework.FrameworkUtil;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * The chat's page inside Eclipse (plan Stage 21): a page ({@code page/index.html}, built by {@code scripts/build-chat-page.sh}) shown
 * in an SWT Browser, and the one bridge between it and Java, two functions and nothing else. The page calls
 * {@code jawataHostCall(text)}, which runs the handler set with {@link #setHandler} on the user interface thread and gives the page its
 * answer at once; Java calls {@link #deliver}, which runs {@code jawataHostDeliver(text)} in the page. Both carry JSON text and this
 * class reads none of it. A composite is the reusable part: a view shows it now, an editor-area page can later.
 */
public final class ChatPage extends Composite {

    private final Browser browser;
    /** The display this page was built on, kept so a message arriving after the page closed is dropped instead of asking a disposed widget for it. */
    private final Display display = Display.getCurrent();
    private volatile Function<String, String> handler = text -> null;
    private volatile boolean loaded;
    /** Messages sent before the page finished loading, which would run against a blank page; touched on the user interface thread only. */
    private final java.util.List<String> pending = new java.util.ArrayList<>();

    /**
     * Shows the page this bundle ships.
     *
     * @param parent where the page is shown
     * @throws IllegalStateException if the bundle holds no page, which means the build skipped {@code scripts/build-chat-page.sh}
     */
    public ChatPage(Composite parent) {
        this(parent, pageUrl());
    }

    /**
     * Shows another page over the same bridge, for a test.
     *
     * @param parent where the page is shown
     * @param url the page's address
     */
    public ChatPage(Composite parent, String url) {
        super(parent, SWT.NONE);
        setLayout(new FillLayout());
        browser = new Browser(this, SWT.NONE);
        new BrowserFunction(browser, "jawataHostCall") {
            @Override
            public Object function(Object[] arguments) {
                return handler.apply(String.valueOf(arguments[0]));
            }
        };
        browser.addProgressListener(new ProgressAdapter() {
            @Override
            public void completed(ProgressEvent event) {
                loaded = true;
                browser.execute("window.dispatchEvent(new Event('jawata-host-ready'));");
                getDisplay().asyncExec(() -> {
                    if (!isDisposed()) {
                        flushPending();
                    }
                });
            }
        });
        NavigationLock.install(browser, url);
        browser.setUrl(url);
    }

    /** Sends what was held back while the page was loading, in the order it was sent. */
    private void flushPending() {
        for (String message : pending) {
            browser.execute("window.jawataHostDeliver(" + quote(message) + ");");
        }
        pending.clear();
    }

    /**
     * Sets who answers the page's calls.
     *
     * @param answer receives one call as JSON text, on the user interface thread, and returns the answer as JSON text, or null for none
     */
    public void setHandler(Function<String, String> answer) {
        this.handler = answer;
    }

    /**
     * Whether the page has finished loading.
     *
     * @return true once the page's load completed
     */
    public boolean isLoaded() {
        return loaded;
    }

    /**
     * Tells the page something. May be called from any thread.
     *
     * @param message one event as JSON text
     */
    public void deliver(String message) {
        if (display == null || display.isDisposed()) {
            return;
        }
        display.asyncExec(() -> {
            if (isDisposed()) {
                return;
            }
            if (loaded) {
                browser.execute("window.jawataHostDeliver(" + quote(message) + ");");
            } else {
                pending.add(message);
            }
        });
    }

    /**
     * Text as a script string literal.
     *
     * @param text any text
     * @return the literal, quotes included
     */
    public static String quote(String text) {
        StringBuilder literal = new StringBuilder(text.length() + 2).append('"');
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            switch (c) {
                case '"' -> literal.append("\\\"");
                case '\\' -> literal.append("\\\\");
                case '\n' -> literal.append("\\n");
                case '\r' -> literal.append("\\r");
                case ' ' -> literal.append("\\u2028");
                case ' ' -> literal.append("\\u2029");
                default -> {
                    if (c < 0x20) {
                        literal.append(String.format("\\u%04x", (int) c));
                    } else {
                        literal.append(c);
                    }
                }
            }
        }
        return literal.append('"').toString();
    }

    /**
     * The view contract number the page this bundle ships was built against.
     *
     * @return the number the build recorded in page/view-contract.json, or empty when the bundle holds no such record
     */
    public static Optional<Integer> builtContract() {
        URL record = FrameworkUtil.getBundle(ChatPage.class).getEntry("page/view-contract.json");
        if (record == null) {
            return Optional.empty();
        }
        try (InputStream in = record.openStream()) {
            JsonNode contract = new ObjectMapper().readTree(in).path("contract");
            return contract.isInt() ? Optional.of(contract.asInt()) : Optional.empty();
        } catch (IOException unreadable) {
            return Optional.empty();
        }
    }

    /**
     * The address of the page in one of its roles, for a view beside the chat.
     *
     * @param role the role the page takes
     * @return the page's address
     */
    static String panelUrl(String role) {
        return pageUrl() + "?role=" + role;
    }

    private static String pageUrl() {
        Bundle bundle = FrameworkUtil.getBundle(ChatPage.class);
        URL folder = bundle.getEntry("page/");
        if (folder == null || bundle.getEntry("page/index.html") == null) {
            throw new IllegalStateException("The chat bundle holds no page/index.html: run scripts/build-chat-page.sh before the build.");
        }
        try {
            // the folder, not index.html alone: copying one file out of a packed bundle leaves chat.js behind
            return new URL(FileLocator.toFileURL(folder), "index.html").toString();
        } catch (IOException unreadable) {
            throw new IllegalStateException("The chat page cannot be read from the bundle: " + unreadable.getMessage(), unreadable);
        }
    }
}
