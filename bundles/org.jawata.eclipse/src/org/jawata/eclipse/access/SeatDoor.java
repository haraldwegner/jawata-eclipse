package org.jawata.eclipse.access;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import org.eclipse.core.runtime.preferences.IEclipsePreferences;
import org.eclipse.core.runtime.preferences.InstanceScope;
import org.jawata.eclipse.host.EclipseEngine;
import org.jawata.eclipse.host.EngineStartup;
import org.jawata.mcp.engine.SeatSettings;
import org.jawata.mcp.engine.SettingKeys;
import org.osgi.service.prefs.BackingStoreException;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * The engine's door to the seats as plain text (Sprint 28k, Amendment 3, Stage 25j; contract §2.1): the Seats and Workflow pages of Preferences
 * hold a change until Apply and ask here what the seats would be with it, so the screens bundle names no engine type. The records are turned
 * into JSON here, once, and no page parses anything but that. Only Apply writes, and it writes the workspace's Eclipse preferences, never a file.
 */
public final class SeatDoor {

    /** The three seat settings, in the order Apply writes them. */
    public static final List<String> KEYS = List.of(SettingKeys.SEATS_OFF.name(), SettingKeys.SEATS_BRAINS.name(), SettingKeys.SEATS_WORKFLOW.name());

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String TOP = "main";

    private SeatDoor() {
    }

    private static SeatSettings door() {
        return EngineStartup.running().flatMap(EclipseEngine::engine).map(engine -> engine.api().seats())
            .orElseThrow(() -> new IllegalStateException("The engine inside Eclipse is not running."));
    }

    /**
     * The three seat settings as the engine reads them now: what a page starts holding.
     *
     * @return each key's value, empty text where none is set
     */
    public static Map<String, String> stored() {
        Map<String, String> values = new LinkedHashMap<>();
        EngineStartup.running().flatMap(EclipseEngine::engine).ifPresent(engine -> KEYS.forEach(key -> values.put(key, engine.api().settings().get(key).orElse(""))));
        KEYS.forEach(key -> values.putIfAbsent(key, ""));
        return values;
    }

    /**
     * Writes the values a page held into the workspace's preferences, which the engine reads at the next hire; an empty value removes the key.
     *
     * @param held the values by key; a key not among {@link #KEYS} is refused
     */
    public static void store(Map<String, String> held) {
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

    /**
     * Whether the engine would take these values, and its reason when it would not.
     *
     * @param proposed the three settings by key
     * @return the engine's refusal in words, or empty when the values can be stored
     */
    public static Optional<String> check(Map<String, String> proposed) {
        return door().check(proposed);
    }

    /**
     * The seats as they would be with these values: for each its name, command, purpose, when it is used, on or off, brain and model, and
     * whether the person changed it, which is what Reset takes back.
     *
     * @param proposed the three settings by key
     * @return {@code {seats:[...], errors:[...]}} as JSON text
     */
    public static String seats(Map<String, String> proposed) {
        SeatSettings.View view = door().seats(proposed);
        Set<String> changed = named(proposed.get(SettingKeys.SEATS_OFF.name()), ",");
        changed.addAll(named(proposed.get(SettingKeys.SEATS_BRAINS.name()), ";"));
        ObjectNode answer = JSON.createObjectNode();
        ArrayNode rows = answer.putArray("seats");
        for (SeatSettings.Seat seat : view.seats()) {
            rows.addObject().put("name", seat.name()).put("command", seat.command().orElse(null)).put("purpose", seat.purpose()).put("when", seat.when())
                .put("on", seat.on()).put("brain", seat.brain()).put("model", seat.model().orElse(null)).put("customised", changed.contains(seat.name()));
        }
        view.errors().forEach(answer.putArray("errors")::add);
        return answer.toString();
    }

    /**
     * Who hires whom with these values: for each seat its place, whether the person moved it, and for a seat outside the tree what starts it.
     *
     * @param proposed the three settings by key
     * @return {@code {rows:[...], errors:[...], refusals:[]}} as JSON text; the engine's refusals of a tree are among its errors
     */
    public static String workflow(Map<String, String> proposed) {
        SeatSettings.View view = door().seats(proposed);
        Set<String> placed = named(proposed.get(SettingKeys.SEATS_WORKFLOW.name()), ";");
        ObjectNode answer = JSON.createObjectNode();
        ArrayNode rows = answer.putArray("rows");
        for (SeatSettings.Seat seat : view.seats()) {
            boolean outside = seat.parent().isEmpty() && !TOP.equals(seat.name());
            rows.addObject().put("name", seat.name()).put("command", seat.command().orElse(null)).put("parent", seat.parent().orElse(null))
                .put("role", seat.role()).put("escalatesTo", seat.escalatesTo().orElse(null)).put("placed", placed.contains(seat.name()))
                .put("helper", outside ? (seat.when().isBlank() ? "Not hired: it starts on its own." : seat.when()) : null);
        }
        view.errors().forEach(answer.putArray("errors")::add);
        answer.putArray("refusals");
        return answer.toString();
    }

    /**
     * Every agent program a seat could be given, asked of the programs on this machine now.
     *
     * @return the brains as a JSON array
     */
    public static String brains() {
        ArrayNode brains = JSON.createArrayNode();
        for (SeatSettings.Brain brain : door().brains()) {
            // the roster looks on the program path Eclipse itself was started with, and an Eclipse started from the desktop often lacks ~/.local/bin
            // and nvm's folders, so "not installed" may only mean "not on that path" (architect, C25e); a hire would fail the same way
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

    /**
     * A one-word run through a brain; it costs a real run on the person's account and can take two minutes.
     *
     * @param brain the brain's name
     * @param model the model, or null for its own default
     * @return what the run showed, as JSON text
     */
    public static String probe(String brain, String model) {
        SeatSettings.Probe probe = door().probe(brain, model);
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

    /** The seats a setting's value names: the part before each {@code =}, or each entry of a list. */
    private static Set<String> named(String value, String separator) {
        if (value == null || value.isBlank()) {
            return new LinkedHashSet<>();
        }
        return Arrays.stream(value.split(separator)).map(entry -> entry.contains("=") ? entry.substring(0, entry.indexOf('=')) : entry).map(String::strip)
            .filter(name -> !name.isEmpty()).collect(Collectors.toCollection(LinkedHashSet::new));
    }
}
