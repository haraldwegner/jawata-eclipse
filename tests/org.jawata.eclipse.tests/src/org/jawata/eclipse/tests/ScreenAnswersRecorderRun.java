package org.jawata.eclipse.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.BiFunction;

import org.jawata.eclipse.screens.MemoryCalls;
import org.jawata.eclipse.screens.ReportingCalls;
import org.jawata.eclipse.screens.ScreenCall;
import org.jawata.eclipse.screens.ScreenCalls;
import org.jawata.eclipse.screens.ScreenFiles;
import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * Records the answers of the Eclipse screens' calls into the answers file the studio's comparison reads. Not named as a suite test: it runs
 * only when named with -Dtest, and it needs a running engine on the port and token it is given.
 */
public class ScreenAnswersRecorderRun {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Path ANSWERS = Paths.get("/tmp/c4-live/eclipse/answers.json");
    private static final String SOURCE = "eclipse";
    private static final String NO_SEAT_DOOR = "no engine inside this Eclipse test runtime";
    private static final String NOT_ANSWERED = "not answered by Eclipse's ScreenCalls";

    /** The 15 engine calls and the 22 manager calls, in the order the answers file lists them. */
    private static final List<String> LIVE_COMPARED = List.of(
            "knowledgeStatus", "experienceVerb", "fieldStatus", "fieldSetSilence", "seatsView", "seatChange", "brainsStatus",
            "brainProbe", "conversationBrains", "conversationModels", "resolutionStatus", "engineVersions", "brainConnect",
            "seatConfigSave", "seatConfigApply",
            "workflowView", "updateSettings", "getDashboard", "addProject", "setProjectWorkspace", "renameWorkspace",
            "setWorkspaceMaxHeap", "setWorkspacePlansFolder", "setWorkspaceDebuggable", "renameProject",
            "discoverWorkspaceProjects", "scanFolderForProjects", "importWorkspaceProjects", "permissionsView", "savePermissions",
            "startRuntime", "getRuntimeStatus", "getServicesInventory", "workspaceReadability", "eclipseWorkspaces",
            "editorUpdatePrompts", "answerEditorUpdate");

    /** The seven seat calls: they need the seat door, which the test bundle cannot reach, so they are written as skipped. */
    private static final List<String> SEAT_CALLS = List.of(
            "seatsView", "seatChange", "brainsStatus", "brainProbe", "conversationBrains", "conversationModels", "workflowView");

    /** The calls the Eclipse screens answer here, with the page that holds each. */
    private static final List<String> SCREEN_CALLS = List.of("knowledgeStatus", "experienceVerb", "fieldStatus", "fieldSetSilence");

    private static final List<String> FIXTURE_FILES = List.of(
            "group1-seat-eclipse-0203021.json", "group1-memory-eclipse-0203021.json", "group2-studio-13a2483.json");

    /** Records every answerable call and writes the answers file; the file must hold one entry per live-compared name. */
    @Test
    public void recordsTheAnswersOfTheEclipseScreens() throws Exception {
        String port = requireEnv("JAWATA_C4_PORT");
        String token = requireEnv("JAWATA_C4_TOKEN");
        Path fixtures = Paths.get(requireEnv("JAWATA_C4_FIXTURES"));

        HttpClient http = HttpClient.newHttpClient();
        BiFunction<String, String, String> engine = (tool, arguments) -> callEngine(http, port, token, tool, arguments);
        ScreenFiles noFiles = new ScreenFiles() {
            @Override
            public Optional<String> open(String title, List<String> extensions) {
                return Optional.empty();
            }

            @Override
            public Optional<String> save(String title, String name, List<String> extensions) {
                return Optional.empty();
            }
        };

        BlockingQueue<JsonNode> delivered = new LinkedBlockingQueue<>();
        ScreenCalls reportingPage = new ScreenCalls(new ReportingCalls(engine), text -> delivered.add(parse(text)), () -> "{}");
        ScreenCalls memoryPage = new ScreenCalls(new MemoryCalls(engine, () -> "Single", noFiles), text -> delivered.add(parse(text)),
                () -> "{}");
        Map<String, ScreenCall> reportingNames = new ReportingCalls(engine).calls();

        ObjectNode answers = JSON.createObjectNode();
        for (String name : LIVE_COMPARED) {
            ObjectNode entry = JSON.createObjectNode().put("source", SOURCE);
            if (SCREEN_CALLS.contains(name)) {
                ScreenCalls page = reportingNames.containsKey(name) ? reportingPage : memoryPage;
                ObjectNode call = JSON.createObjectNode().put("call", name).put("ticket", name);
                call.set("args", inputsOf(fixtures, name));
                page.apply(call.toString());
                JsonNode message = awaitTicket(delivered, name);
                if (message.path("ok").asBoolean()) {
                    entry.put("ok", true).set("answer", message.path("value"));
                } else {
                    entry.put("ok", false).put("error", message.path("error").asText());
                }
            } else if (SEAT_CALLS.contains(name)) {
                entry.put("ok", false).put("skipped", NO_SEAT_DOOR);
            } else {
                entry.put("ok", false).put("skipped", NOT_ANSWERED);
            }
            answers.set(name, entry);
        }
        reportingPage.close();
        memoryPage.close();

        Files.createDirectories(ANSWERS.getParent());
        Files.writeString(ANSWERS, JSON.writerWithDefaultPrettyPrinter().writeValueAsString(answers), StandardCharsets.UTF_8);
        assertTrue(Files.exists(ANSWERS), "answers.json was not written: " + ANSWERS);
        for (String name : LIVE_COMPARED) {
            assertTrue(answers.has(name), "no entry for " + name);
        }
        assertEquals(LIVE_COMPARED.size(), answers.size(), "one entry per live-compared name");
    }

    private static JsonNode awaitTicket(BlockingQueue<JsonNode> delivered, String ticket) throws InterruptedException {
        long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(120);
        while (System.nanoTime() < until) {
            JsonNode message = delivered.poll(1, TimeUnit.SECONDS);
            if (message != null && ticket.equals(message.path("ticket").asText())) {
                return message;
            }
        }
        return JSON.createObjectNode().put("ok", false).put("error", "no answer for " + ticket + " within 120 seconds");
    }

    /** The recorded inputs of one call from the fixture files, or an empty object when no file records it. */
    private static JsonNode inputsOf(Path fixtures, String name) throws IOException {
        for (String file : FIXTURE_FILES) {
            Path path = fixtures.resolve(file);
            if (!Files.exists(path)) {
                continue;
            }
            JsonNode inputs = parse(Files.readString(path, StandardCharsets.UTF_8)).path("calls").path(name).path("inputs");
            if (!inputs.isMissingNode() && !inputs.isNull()) {
                return inputs;
            }
        }
        return JSON.createObjectNode();
    }

    /** One tool call over HTTP to the shared engine; the answer is the JSON text inside the JSON result. */
    private static String callEngine(HttpClient http, String port, String token, String tool, String arguments) {
        try {
            ObjectNode params = JSON.createObjectNode().put("name", tool);
            params.set("arguments", parse(arguments));
            ObjectNode body = JSON.createObjectNode().put("jsonrpc", "2.0").put("id", 1).put("method", "tools/call");
            body.set("params", params);
            HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/mcp"))
                    .header("Authorization", "Bearer " + token)
                    .header("Mcp-Session-Id", "c4-eclipse")
                    .header("Content-Type", "application/json")
                    .timeout(Duration.ofSeconds(110))
                    .POST(HttpRequest.BodyPublishers.ofString(body.toString(), StandardCharsets.UTF_8))
                    .build();
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            JsonNode content = parse(response.body()).path("result").path("content");
            if (!content.isArray() || content.isEmpty()) {
                throw new IllegalStateException("the engine answered no content for " + tool + ": " + response.body());
            }
            return content.get(0).path("text").asText();
        } catch (IOException | InterruptedException failed) {
            throw new IllegalStateException("the engine did not answer " + tool + ": " + failed.getMessage(), failed);
        }
    }

    private static JsonNode parse(String text) {
        try {
            return JSON.readTree(text == null || text.isBlank() ? "{}" : text);
        } catch (IOException unreadable) {
            throw new IllegalStateException("not JSON: " + unreadable.getMessage(), unreadable);
        }
    }

    private static String requireEnv(String name) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("environment variable " + name + " is not set");
        }
        return value;
    }
}
