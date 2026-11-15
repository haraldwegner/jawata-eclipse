package org.jawata.eclipse.screens;

import java.io.IOException;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * What the Seats and Workflow pages of Preferences may ask (Sprint 28k, Amendment 3, Stage 25j). Each holds the three seat settings as the
 * person is changing them: a change is checked by the engine first, kept here only if the engine would take it, and written by the page's
 * Apply; the page's Cancel drops this object and with it every change. The answer to every call is the seats as they would be with what is
 * held, so the screen shows what Apply would store.
 */
public final class SeatsCalls implements Screen {

    /** The engine's door to the seats, as text; the page passes the plug-in's own, a test its stand-in. */
    public interface Door {

        /** The seats with these values, as {@code {seats, errors}} JSON text. */
        String seats(Map<String, String> proposed);

        /** Who hires whom with these values, as {@code {rows, errors, refusals}} JSON text. */
        String workflow(Map<String, String> proposed);

        /** The engine's refusal of these values in words, or empty when it would take them. */
        Optional<String> check(Map<String, String> proposed);

        /** The brains on this machine, as a JSON array. */
        String brains();

        /** A one-word run through a brain, as JSON text. */
        String probe(String brain, String model);
    }

    /** The three keys, by what they hold. */
    public static final String OFF = "jawata.seats.off";
    public static final String BRAINS = "jawata.seats.brains";
    public static final String WORKFLOW = "jawata.seats.workflow";

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Duration READING = Duration.ofSeconds(30);
    /** The brains are asked of about ten programs at once, each allowed twenty seconds. */
    private static final Duration BRAINS_CHECK = Duration.ofSeconds(90);
    /** A test run may take two minutes. */
    private static final Duration PROBE = Duration.ofSeconds(150);

    private final Door door;
    private final boolean workflowPage;
    /** Touched while holding this object's lock. */
    private Map<String, String> held;

    /**
     * @param door         the engine's door
     * @param stored       the three settings as the engine reads them now
     * @param workflowPage true for the Workflow page, which answers the chart; false for the Seats page
     */
    public SeatsCalls(Door door, Map<String, String> stored, boolean workflowPage) {
        this.door = door;
        this.workflowPage = workflowPage;
        this.held = new LinkedHashMap<>(Map.of(OFF, "", BRAINS, "", WORKFLOW, ""));
        this.held.putAll(stored);
    }

    @Override
    public Map<String, ScreenCall> calls() {
        return Map.of("seatsView", new ScreenCall(READING, args -> view()),
            "workflowView", new ScreenCall(READING, args -> view()),
            "seatChange", new ScreenCall(READING, args -> change(args.path("seat").asText(), args.path("change"))),
            "brainsStatus", new ScreenCall(BRAINS_CHECK, args -> tree(door.brains())),
            "brainProbe", new ScreenCall(PROBE, args -> tree(door.probe(args.path("brain").asText(),
                args.path("model").isTextual() && !args.path("model").asText().isBlank() ? args.path("model").asText() : null))));
    }

    /** What Apply writes: the three settings as the person left them. */
    public synchronized Map<String, String> held() {
        return Map.copyOf(held);
    }

    private synchronized JsonNode view() {
        return tree(workflowPage ? door.workflow(held) : door.seats(held));
    }

    /** One change from the page, held only when the engine would take it; a refusal reaches the page in the engine's words. */
    private synchronized JsonNode change(String seat, JsonNode change) {
        if (seat.isBlank()) {
            throw new IllegalArgumentException("A change names no seat.");
        }
        Set<String> off = list(held.get(OFF));
        Map<String, String> brains = entries(held.get(BRAINS));
        Map<String, String> places = entries(held.get(WORKFLOW));
        switch (change.path("setting").asText()) {
            case "enabled" -> {
                if (!change.path("value").isBoolean()) {
                    throw new IllegalArgumentException("A switch is true or false.");
                }
                if (change.path("value").asBoolean()) {
                    off.remove(seat);
                } else {
                    off.add(seat);
                }
            }
            case "brain" -> {
                String brain = change.path("brain").asText();
                if (brain.isBlank()) {
                    throw new IllegalArgumentException("A brain change names no brain.");
                }
                String model = change.path("model").isTextual() ? change.path("model").asText() : "";
                brains.put(seat, model.isBlank() ? brain : brain + "/" + model);
            }
            case "reset" -> {
                off.remove(seat);
                brains.remove(seat);
            }
            case "workflow" -> {
                String parent = change.path("parent").asText();
                String role = change.path("role").asText();
                String escalation = change.path("escalatesTo").isTextual() ? change.path("escalatesTo").asText() : "";
                places.put(seat, parent + "," + role + (escalation.isBlank() ? "" : "," + escalation));
            }
            case "workflowDefault" -> places.remove(seat);
            default -> throw new IllegalArgumentException(change.path("setting").asText() + " is not a change these pages make.");
        }
        Map<String, String> next = new LinkedHashMap<>(held);
        next.put(OFF, String.join(",", off));
        next.put(BRAINS, joined(brains));
        next.put(WORKFLOW, joined(places));
        Optional<String> refused = door.check(next);
        if (refused.isPresent()) {
            throw new IllegalArgumentException(refused.get());
        }
        held = next;
        return view();
    }

    private static Set<String> list(String value) {
        Set<String> names = new LinkedHashSet<>();
        for (String name : value.split(",")) {
            if (!name.isBlank()) {
                names.add(name.strip());
            }
        }
        return names;
    }

    private static Map<String, String> entries(String value) {
        Map<String, String> entries = new LinkedHashMap<>();
        for (String entry : value.split(";")) {
            int equals = entry.indexOf('=');
            if (equals > 0) {
                entries.put(entry.substring(0, equals).strip(), entry.substring(equals + 1).strip());
            }
        }
        return entries;
    }

    private static String joined(Map<String, String> entries) {
        StringBuilder text = new StringBuilder();
        entries.forEach((seat, value) -> text.append(text.length() == 0 ? "" : ";").append(seat).append('=').append(value));
        return text.toString();
    }

    private static JsonNode tree(String text) {
        try {
            return JSON.readTree(text);
        } catch (IOException unreadable) {
            throw new IllegalStateException("The engine's answer could not be read.", unreadable);
        }
    }
}
