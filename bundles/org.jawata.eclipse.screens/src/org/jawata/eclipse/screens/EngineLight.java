package org.jawata.eclipse.screens;

import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;

/**
 * The decision of the jawata status-bar item (Sprint 28k D24 (2)) on the rows ResolutionRows answers. It has no SWT and no workbench, so a
 * plain test reads it.
 */
public final class EngineLight {

    /**
     * The three states of the item: GREEN when the engine runs and every project's dependencies resolve, AMBER when the engine runs and some
     * project does not resolve, GREY when the engine is not running.
     */
    public enum State { GREEN, AMBER, GREY }

    private final State state;
    private final List<String> names;

    private EngineLight(State state, List<String> names) {
        this.state = state;
        this.names = names;
    }

    /**
     * Decides the state from the rows ResolutionRows answers: the first row is the workspace's; it is GREY when the engine is not reachable,
     * AMBER when some project has an unresolved dependency or is not healthy, GREEN otherwise.
     *
     * @param rows the rows, one per workspace
     * @return the decision
     */
    public static EngineLight from(ArrayNode rows) {
        JsonNode row = rows.get(0);
        if (row == null || !row.path("reachable").asBoolean(false)) {
            return new EngineLight(State.GREY, List.of());
        }
        List<String> notResolving = new ArrayList<>();
        for (JsonNode project : row.path("projects")) {
            if (project.path("unresolved").asInt(0) != 0 || !project.path("healthy").asBoolean(false)) {
                notResolving.add(project.path("projectKey").asText());
            }
        }
        return new EngineLight(notResolving.isEmpty() ? State.GREEN : State.AMBER, List.copyOf(notResolving));
    }

    /**
     * The state of the item.
     *
     * @return GREEN, AMBER or GREY
     */
    public State state() {
        return state;
    }

    /**
     * The number of projects that do not resolve.
     *
     * @return the count; zero for GREEN and GREY
     */
    public int count() {
        return names.size();
    }

    /**
     * The names of the projects that do not resolve.
     *
     * @return the project keys, in the order the engine gave them
     */
    public List<String> projects() {
        return names;
    }

    /**
     * The text of the item's label.
     *
     * @return {@code jawata} for GREEN, {@code jawata <count>} for AMBER, {@code jawata: engine not running} for GREY
     */
    public String text() {
        switch (state) {
            case GREEN:
                return "jawata";
            case AMBER:
                return "jawata " + count();
            default:
                return "jawata: engine not running";
        }
    }

    /**
     * The mouseover text of the item.
     *
     * @return the sentence for the state, naming the projects that do not resolve for AMBER
     */
    public String tooltip() {
        switch (state) {
            case GREEN:
                return "jawata: the engine runs and every project's dependencies resolve";
            case AMBER:
                return "jawata: dependencies do not resolve in " + String.join(", ", names);
            default:
                return "jawata: engine not running";
        }
    }
}
