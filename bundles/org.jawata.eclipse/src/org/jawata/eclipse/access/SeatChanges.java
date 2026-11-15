package org.jawata.eclipse.access;

import org.jawata.mcp.engine.SeatSettings;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * The change a Seats or Workflow page sends, as the engine's own {@link SeatSettings.Change} (Sprint 28k, Amendment 3, Stage 25j). This is the
 * one place the page's words for a change are read; a change the pages do not make is refused here, before the engine is asked.
 */
public final class SeatChanges {

    private SeatChanges() {
    }

    /**
     * The engine's change for what the page sent.
     *
     * @param change {@code {setting: "enabled", value: true|false}}, {@code {setting: "brain", brain, model}}, {@code {setting: "reset"}},
     *               {@code {setting: "workflow", parent, role, escalatesTo}} or {@code {setting: "workflowDefault"}}
     * @return the change
     * @throws IllegalArgumentException for anything else, in words the page shows
     */
    public static SeatSettings.Change of(JsonNode change) {
        String setting = change == null ? "" : change.path("setting").asText();
        return switch (setting) {
            case "enabled" -> {
                if (!change.path("value").isBoolean()) {
                    throw new IllegalArgumentException("A switch is true or false.");
                }
                yield SeatSettings.Change.switched(change.path("value").asBoolean());
            }
            case "brain" -> SeatSettings.Change.brain(change.path("brain").asText(), text(change, "model"));
            case "reset" -> SeatSettings.Change.reset();
            case "workflow" -> SeatSettings.Change.place(change.path("parent").asText(), change.path("role").asText(), text(change, "escalatesTo"));
            case "workflowDefault" -> SeatSettings.Change.defaultPlace();
            default -> throw new IllegalArgumentException((setting.isEmpty() ? "A change with no setting" : setting) + " is not a change these pages make.");
        };
    }

    private static String text(JsonNode change, String field) {
        JsonNode value = change.path(field);
        return value.isTextual() && !value.asText().isBlank() ? value.asText() : null;
    }
}
