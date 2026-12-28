package org.jawata.eclipse.access;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.eclipse.core.runtime.preferences.IEclipsePreferences;
import org.eclipse.core.runtime.preferences.InstanceScope;
import org.jawata.eclipse.host.EclipseEngine;
import org.jawata.eclipse.host.EngineStartup;
import org.jawata.mcp.engine.SeatSettings;
import org.osgi.service.prefs.BackingStoreException;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

/** {@link SeatDoor} over the engine running inside this Eclipse: its seat records, turned into JSON here and nowhere else. */
final class EngineSeatDoor implements SeatDoor {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String TOP = "main";

    private static SeatSettings engine() {
        return EngineStartup.running().flatMap(EclipseEngine::engine).map(engine -> engine.api().seats())
            .orElseThrow(() -> new IllegalStateException("The engine inside Eclipse is not running."));
    }

    @Override
    public Map<String, String> stored(List<String> keys) {
        Map<String, String> values = new LinkedHashMap<>();
        EngineStartup.running().flatMap(EclipseEngine::engine).ifPresent(engine -> keys.forEach(key -> values.put(key, engine.api().settings().get(key).orElse(""))));
        keys.forEach(key -> values.putIfAbsent(key, ""));
        return values;
    }

    @Override
    public void store(Map<String, String> held) {
        IEclipsePreferences preferences = InstanceScope.INSTANCE.getNode(EclipseEngine.PLUGIN_ID);
        held.forEach((key, value) -> {
            if (!KEYS.contains(key)) {
                throw new IllegalArgumentException(key + " is not a seat setting");
            }
            if (value == null || value.isBlank()) {
                preferences.remove(key);
            } else {
                preferences.put(key, value);
            }
        });
        try {
            preferences.flush();
        } catch (BackingStoreException unwritable) {
            throw new IllegalStateException("The seat settings could not be saved: " + unwritable.getMessage(), unwritable);
        }
    }

    @Override
    public String seats(Map<String, String> held) {
        SeatSettings.View view = engine().seats(held);
        ObjectNode answer = JSON.createObjectNode();
        ArrayNode rows = answer.putArray("seats");
        for (SeatSettings.Seat seat : view.seats()) {
            rows.addObject().put("name", seat.name()).put("command", seat.command().orElse(null)).put("purpose", seat.purpose()).put("when", seat.when())
                .put("on", seat.on()).put("brain", seat.brain()).put("model", seat.model().orElse(null)).put("customised", seat.customised())
                .put("acceptsUncontainedWrites", seat.acceptsUncontainedWrites());
        }
        view.errors().forEach(answer.putArray("errors")::add);
        view.refusals().forEach(answer.putArray("refusals")::add);
        return answer.toString();
    }

    @Override
    public String workflow(Map<String, String> held) {
        SeatSettings.View view = engine().seats(held);
        ObjectNode answer = JSON.createObjectNode();
        ArrayNode rows = answer.putArray("rows");
        for (SeatSettings.Seat seat : view.seats()) {
            // a seat with no parent other than main is a helper of the principal, outside the tree; the screen says what starts it
            boolean outside = seat.parent().isEmpty() && !TOP.equals(seat.name());
            rows.addObject().put("name", seat.name()).put("command", seat.command().orElse(null)).put("parent", seat.parent().orElse(null))
                .put("role", seat.role()).put("escalatesTo", seat.escalatesTo().orElse(null)).put("placed", seat.placed())
                .put("helper", outside ? seat.when() : null);
        }
        view.errors().forEach(answer.putArray("errors")::add);
        view.refusals().forEach(answer.putArray("refusals")::add);
        return answer.toString();
    }

    @Override
    public Edit edit(Map<String, String> held, String seat, JsonNode change) {
        SeatSettings.Change asked = SeatChanges.of(change);
        SeatSettings.Edited edited = engine().edit(held, seat, asked);
        return new Edit(edited.values(), edited.refusal());
    }

    @Override
    public String brains() {
        ArrayNode brains = JSON.createArrayNode();
        for (SeatSettings.Brain brain : engine().brains()) {
            // the roster looks on the program path Eclipse itself was started with, and an Eclipse started from the desktop often lacks the
            // user's own program folders, so "not installed" may only mean "not on that path" (architect, C25e); a hire would fail the same way.
            // Eclipse's own words, so this host writes them and the shared screens do not.
            String reason = brain.installed() ? brain.reason().orElse(null)
                : brain.reason().orElse(brain.label() + " was not found.") + " If it is installed, Eclipse was started without its folder on the program path"
                    + " (an Eclipse started from the desktop often lacks ~/.local/bin and nvm's folders): start Eclipse from a terminal, or choose another brain.";
            ObjectNode row = brains.addObject().put("id", brain.id()).put("label", brain.label()).put("installed", brain.installed()).put("login", brain.login())
                .put("reason", reason).put("loginCommand", brain.loginCommand()).put("hirable", brain.hirable())
                .put("takesModel", brain.takesModel()).put("writesHeldByInstruction", brain.writesHeldByInstruction());
            if (brain.models().isPresent()) {
                brain.models().get().forEach(row.putArray("models")::add);
            } else {
                row.putNull("models");
            }
        }
        return brains.toString();
    }

    @Override
    public String brainConnect(String brain) {
        for (SeatSettings.Brain found : engine().brains()) {
            if (found.id().equals(brain)) {
                return JSON.createObjectNode().put("id", found.id()).put("loginCommand", found.loginCommand()).toString();
            }
        }
        throw new IllegalArgumentException("the engine does not know a brain called " + brain);
    }

    @Override
    public String probe(String brain, String model) {
        SeatSettings.Probe probe = engine().probe(brain, model);
        ObjectNode answer = JSON.createObjectNode().put("brain", probe.brain()).put("ok", probe.ok()).put("answer", probe.answer().orElse(null))
            .put("seconds", probe.seconds()).put("error", probe.error().orElse(null)).put("loginCommand", probe.loginCommand());
        if (probe.costUsd().isPresent()) {
            answer.put("costUsd", probe.costUsd().get());
        } else {
            answer.putNull("costUsd");
        }
        probe.modelsUsed().forEach(answer.putArray("modelsUsed")::add);
        return answer.toString();
    }

    @Override
    public String conversationBrains() {
        ArrayNode brains = JSON.createArrayNode();
        for (SeatSettings.ConversationBrain brain : engine().conversationBrains()) {
            brains.addObject().put("id", brain.id()).put("label", brain.label()).put("ready", brain.ready()).put("install", brain.install().orElse(null));
        }
        return brains.toString();
    }

    @Override
    public String conversationModels(String brain) {
        ArrayNode models = JSON.createArrayNode();
        engine().conversationModels(brain).forEach(models::add);
        return models.toString();
    }
}
