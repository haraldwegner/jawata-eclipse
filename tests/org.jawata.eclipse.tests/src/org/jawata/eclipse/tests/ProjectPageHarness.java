package org.jawata.eclipse.tests;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

import org.eclipse.core.runtime.preferences.ConfigurationScope;
import org.eclipse.core.runtime.preferences.IEclipsePreferences;
import org.eclipse.core.runtime.preferences.InstanceScope;
import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Display;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.PlatformUI;
import org.jawata.eclipse.chat.ChatCore;
import org.jawata.eclipse.chat.ChatView;
import org.jawata.eclipse.chat.PreferencesChatSettings;
import org.jawata.eclipse.host.EclipseEngine;
import org.jawata.eclipse.host.EngineStartup;
import org.jawata.eclipse.host.PlansFolderSetting;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Drives the Jawata Project Manager page in a real Eclipse window against jawata's own agent. Opening it saves the chat's agent setting
 * and the stored plans folder, clears the agent setting so the chat starts the engine's own agent, stores the given folder as the plans
 * folder, restarts the engine so it reads that folder, shows the project view, and finds the page's Browser by its url. Closing it puts
 * every setting back, ends the chat core, restarts the engine again and deletes the plans folder it was given.
 */
final class ProjectPageHarness implements AutoCloseable {

    static final String PROJECT_VIEW = "org.jawata.eclipse.chat.project";
    private static final ObjectMapper JSON = new ObjectMapper();

    private final Path plans;
    private final IEclipsePreferences engineInstance = InstanceScope.INSTANCE.getNode(EclipseEngine.PLUGIN_ID);
    private final IEclipsePreferences engineConfiguration = ConfigurationScope.INSTANCE.getNode(EclipseEngine.PLUGIN_ID);
    private final IEclipsePreferences chatSettings = InstanceScope.INSTANCE.getNode(PreferencesChatSettings.NODE);
    private String agentBefore;
    private String plansInstanceBefore;
    private String plansConfigurationBefore;
    private String plansAnswer = "not asked";

    private ProjectPageHarness(Path plans) {
        this.plans = plans;
    }

    /** Opens the project page over the given plans folder, with jawata's own agent in the chat. */
    static ProjectPageHarness open(Path plansFolder) throws Exception {
        ProjectPageHarness harness = new ProjectPageHarness(plansFolder);
        try {
            harness.start();
            return harness;
        } catch (Exception | Error failed) {
            harness.close();
            throw failed;
        }
    }

    private void start() throws Exception {
        agentBefore = chatSettings.get(PreferencesChatSettings.AGENT, null);
        plansInstanceBefore = engineInstance.get(PlansFolderSetting.KEY, null);
        plansConfigurationBefore = engineConfiguration.get(PlansFolderSetting.KEY, null);
        chatSettings.remove(PreferencesChatSettings.AGENT);
        UiThread.call(() -> {
            if (ChatCore.isRunning()) {
                ChatCore.get().shutdown();
            }
            return null;
        });
        // the plans folder is stored as the Eclipse setting does it, so the engine reads it at its next start
        PlansFolderSetting setting = new PlansFolderSetting(engineInstance, engineConfiguration);
        setting.choose(plans.toString());
        restartEngine();
        // the core is made and connected BEFORE the project view is shown: a panel's first request is dropped while the core's page has
        // not started (ChatCore.panelAsked), and the page asks for its snapshot only once
        UiThread.call(() -> {
            ChatCore.get().host().command("connectAgent", Map.<String, String>of());
            return null;
        });
        Await.found("the chat core's page to be connected to the agent",
            () -> Optional.ofNullable("true".equals(coreEvaluate("return String(!!window.jawataChatPage && window.jawataChatPage.chat.sessions.isConnected());")) ? Boolean.TRUE : null));
        // the engine keeps one project record for the whole process, made when the first engine of it started, so a restart does not read the
        // stored folder again: the stored folder is handed to the record as the page's own command does
        plansAnswer = askEngineForPlansFolder(setting.current().orElse(""));
        UiThread.call(() -> {
            try {
                IWorkbenchPage page = PlatformUI.getWorkbench().getActiveWorkbenchWindow().getActivePage();
                page.showView(PROJECT_VIEW);
                return null;
            } catch (Exception failed) {
                throw new AssertionError("the project view cannot be shown: " + failed, failed);
            }
        });
        Await.found("the project page's browser", () -> Optional.ofNullable(UiThread.call(() -> findBrowser(Display.getDefault().getShells()))));
    }

    /** What the engine answered to the command that hands it the stored plans folder. */
    String plansFolderAnswer() {
        return plansAnswer;
    }

    /** Sends the engine's use_plans_folder command over the chat's own connection, as the page does, and gives the engine's answer. */
    private String askEngineForPlansFolder(String folder) throws InterruptedException {
        coreEvaluate("window.__plansAnswer = 'pending'; window.jawataChatPage.chat.sessions.request('_jawata/project/command', {name: 'use_plans_folder', arguments: {path: "
            + quote(folder) + "}}).then(function (r) { window.__plansAnswer = JSON.stringify(r); }, function (e) { window.__plansAnswer = 'ERR ' + (e && e.message ? e.message : JSON.stringify(e)); }); return true;");
        return Await.found("the engine's answer to use_plans_folder", () -> {
            String answer = coreEvaluate("return String(window.__plansAnswer);");
            return "pending".equals(answer) ? Optional.empty() : Optional.of(answer);
        });
    }

    /** Runs a script in the core's own page (the hidden chat page) and gives what it answers as text. */
    private static String coreEvaluate(String script) {
        return UiThread.call(() -> {
            try {
                java.lang.reflect.Field field = org.jawata.eclipse.chat.ChatPage.class.getDeclaredField("browser");
                field.setAccessible(true);
                Browser core = (Browser) field.get(ChatCore.get().page());
                return String.valueOf(core.evaluate(script));
            } catch (ReflectiveOperationException failed) {
                throw new AssertionError("the core's page cannot be read: " + failed, failed);
            }
        });
    }

    /** Ends the engine, starts it again, and waits until its listener is up, so it reads the folder stored now. */
    private static void restartEngine() throws Exception {
        EclipseEngine engine = Await.found("the running engine", EngineStartup::running);
        engine.close();
        engine.start();
        Await.found("the engine's listener", () -> EngineStartup.running().flatMap(running -> running.endpoint().reached()));
    }

    private static Browser findBrowser(Control[] controls) {
        for (Control control : controls) {
            Browser found = findBrowser(control);
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    private static Browser findBrowser(Control control) {
        if (control instanceof Browser browser && browser.getUrl().contains("role=project")) {
            return browser;
        }
        if (control instanceof Composite composite) {
            return findBrowser(composite.getChildren());
        }
        return null;
    }

    private Browser browser() {
        Browser found = findBrowser(Display.getDefault().getShells());
        if (found == null) {
            throw new AssertionError("the project page's browser is not on screen");
        }
        return found;
    }

    /** Runs an expression on the page and gives what it answers; the expression is written as it would follow {@code return}. */
    Object evaluate(String expression) {
        return UiThread.call(() -> browser().evaluate("return " + expression + ";"));
    }

    /** Runs a script on the page that answers JSON text, and reads that answer. */
    JsonNode evaluateJson(String expression) {
        Object answer = evaluate(expression);
        try {
            return JSON.readTree(String.valueOf(answer));
        } catch (IOException failed) {
            throw new AssertionError("the page answered no JSON for " + expression + ": " + answer, failed);
        }
    }

    /** The text of the first element that matches the selector, or the empty text when nothing matches. */
    String text(String selector) {
        Object answer = evaluate("(document.querySelector(" + quote(selector) + ") || {textContent: ''}).textContent.trim()");
        return String.valueOf(answer);
    }

    /** The number of elements that match the selector. */
    int count(String selector) {
        Object answer = evaluate("document.querySelectorAll(" + quote(selector) + ").length");
        return ((Number) answer).intValue();
    }

    /** Clicks the first element that matches the selector; fails when none does. */
    void click(String selector) {
        evaluate("(function () { const e = document.querySelector(" + quote(selector) + "); if (!e) { throw new Error("
            + quote("no element " + selector) + "); } e.click(); return true; })()");
    }

    /** The names of the sprints the page lists as found, in the order it shows them. */
    List<String> foundSprintNames() {
        JsonNode names = evaluateJson("JSON.stringify([...document.querySelectorAll('[data-role=found-sprint]')]"
            + ".map(function (f) { const first = f.querySelector('span'); return first ? first.textContent.trim() : ''; }))");
        List<String> found = new ArrayList<>();
        names.forEach(name -> found.add(name.asText()));
        return found;
    }

    /** Opens the menu of the found sprint of that name, then clicks the button of that role in it (the menu draws only when open). */
    void clickInFoundSprint(String name, String buttonRole) throws InterruptedException {
        evaluate("(function () { const f = [...document.querySelectorAll('[data-role=found-sprint]')].find(function (e) {"
            + " const first = e.querySelector('span'); return first && first.textContent.trim() === " + quote(name) + "; });"
            + " if (!f) { throw new Error(" + quote("no found sprint " + name) + "); }"
            + " f.querySelector(\"[data-role=found-more]\").click(); return true; })()");
        awaitElement("[data-role=found-sprint] [data-role=" + buttonRole + "]");
        evaluate("(function () { const f = [...document.querySelectorAll('[data-role=found-sprint]')].find(function (e) {"
            + " const first = e.querySelector('span'); return first && first.textContent.trim() === " + quote(name) + "; });"
            + " f.querySelector(" + quote("[data-role=" + buttonRole + "]") + ").click(); return true; })()");
    }

    /** Waits up to sixty seconds until the selector matches at least one element. */
    void awaitElement(String selector) throws InterruptedException {
        Await.found("the page to show " + selector, () -> count(selector) > 0 ? Optional.of(Boolean.TRUE) : Optional.empty());
    }

    private static String quote(String text) {
        try {
            return JSON.writeValueAsString(text);
        } catch (IOException failed) {
            throw new IllegalStateException(failed);
        }
    }

    @Override
    public void close() throws Exception {
        try {
            UiThread.call(() -> {
                IWorkbenchPage page = PlatformUI.getWorkbench().getActiveWorkbenchWindow().getActivePage();
                if (page.findViewReference(PROJECT_VIEW) != null) {
                    page.hideView(page.findViewReference(PROJECT_VIEW));
                }
                if (page.findViewReference(ChatView.ID) != null) {
                    page.hideView(page.findViewReference(ChatView.ID));
                }
                if (ChatCore.isRunning()) {
                    ChatCore.get().shutdown();
                }
                return null;
            });
        } finally {
            if (agentBefore != null) {
                chatSettings.put(PreferencesChatSettings.AGENT, agentBefore);
            } else {
                chatSettings.remove(PreferencesChatSettings.AGENT);
            }
            restoreKey(engineInstance, plansInstanceBefore);
            restoreKey(engineConfiguration, plansConfigurationBefore);
            engineInstance.flush();
            engineConfiguration.flush();
            restartEngine();
            deleteFolder(plans);
        }
    }

    private static void restoreKey(IEclipsePreferences node, String before) {
        if (before != null) {
            node.put(PlansFolderSetting.KEY, before);
        } else {
            node.remove(PlansFolderSetting.KEY);
        }
    }

    private static void deleteFolder(Path folder) throws IOException {
        if (!Files.exists(folder)) {
            return;
        }
        try (Stream<Path> walk = Files.walk(folder)) {
            for (Path entry : walk.sorted(Comparator.reverseOrder()).toList()) {
                Files.delete(entry);
            }
        }
    }

    /** A plans folder under the system temporary folder, for one test; the harness deletes it when it closes. */
    static final class PlansFixture {

        private PlansFixture() {
        }

        /** Creates a plans folder whose project record lists two found sprints, 29a and 29b, in the record's own file. */
        static Path create() throws IOException {
            Path root = Files.createTempDirectory(Path.of(System.getProperty("java.io.tmpdir")), "jawata-project-page-");
            Files.writeString(root.resolve("project-control.json"),
                "{\"format\":2,\"sprints\":["
                    + "{\"name\":\"29a\",\"standing\":\"FOUND\",\"documentSteps\":{},\"phases\":[],\"stages\":[]},"
                    + "{\"name\":\"29b\",\"standing\":\"FOUND\",\"documentSteps\":{},\"phases\":[],\"stages\":[]}]}\n");
            return root;
        }
    }
}
