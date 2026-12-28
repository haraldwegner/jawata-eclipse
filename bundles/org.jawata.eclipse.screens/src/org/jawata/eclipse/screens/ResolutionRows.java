package org.jawata.eclipse.screens;

import java.io.IOException;
import java.util.function.BiFunction;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * The rows the Reporting page's resolution status shows: the one engine's workspace and its projects' dependency state, read from the
 * engine's health check. A stopped engine is one row saying so, and a running engine with no workspace is one healthy row with no projects.
 */
public final class ResolutionRows {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String NOT_RUNNING = "ENGINE_NOT_RUNNING";

    private ResolutionRows() {
    }

    /**
     * Asks the engine for its health and answers the rows of the workspace: one row, with its projects' unresolved dependency counts.
     *
     * @param engine    runs one tool, given and answering JSON text
     * @param workspace the name the row shows for the workspace
     * @return a list of exactly one row: workspace, reachable, healthy, warning and projects
     * @throws IllegalStateException if the engine answers an error other than that it is not running
     */
    public static ArrayNode read(BiFunction<String, String, String> engine, String workspace) {
        JsonNode response = tree(engine.apply("health_check", "{}"));
        ArrayNode rows = JSON.createArrayNode();
        if (!response.path("success").asBoolean()) {
            if (NOT_RUNNING.equals(response.path("error").path("code").asText())) {
                rows.add(row(workspace, false, false, "engine not running", JSON.createArrayNode()));
                return rows;
            }
            throw new IllegalStateException(response.path("error").path("message").asText("The engine did not answer."));
        }
        JsonNode checked = response.path("data").path("workspace");
        ArrayNode projects = JSON.createArrayNode();
        for (JsonNode project : checked.path("projects")) {
            projects.add(project(project));
        }
        rows.add(row(workspace, true, checked.path("healthy").asBoolean(true), text(checked.path("warning")), projects));
        return rows;
    }

    /** One workspace row of the list. */
    private static ObjectNode row(String workspace, boolean reachable, boolean healthy, String warning, ArrayNode projects) {
        return JSON.createObjectNode().put("workspace", workspace).put("reachable", reachable).put("healthy", healthy)
            .put("warning", warning).set("projects", projects);
    }

    /** One project of a workspace row: the engine's project health, with its unresolved dependency count. */
    private static ObjectNode project(JsonNode project) {
        return JSON.createObjectNode().put("projectKey", text(project.path("projectKey"))).put("projectPath", text(project.path("projectPath")))
            .put("unresolved", project.path("unresolvedDependencyCount").asInt(0)).put("healthy", project.path("healthy").asBoolean(true))
            .put("problem", text(project.path("problem"))).put("remedy", text(project.path("remedy")));
    }

    /** The text of a field the engine may leave out or set to null. */
    private static String text(JsonNode field) {
        return field.isMissingNode() || field.isNull() ? null : field.asText();
    }

    private static JsonNode tree(String text) {
        try {
            return JSON.readTree(text);
        } catch (IOException unreadable) {
            throw new IllegalStateException("The engine's answer could not be read.", unreadable);
        }
    }
}
