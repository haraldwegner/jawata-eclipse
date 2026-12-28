package org.jawata.eclipse.screens;

import java.io.IOException;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.jawata.eclipse.access.SeatDoor;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * What the Seats and Workflow pages of Preferences may ask (Sprint 28k, Amendment 3, Stage 25j). Each holds the seat settings its page writes
 * as the person changes them: the Seats page the switches and the brains, the Workflow page the workflow. A change goes to the engine's door,
 * which makes it and judges the result; it is kept here only if the engine would take it, and written by the page's Apply. The page's Cancel
 * drops this object and with it every change. The answer to every call is the seats as they would be with what is held.
 */
public final class SeatsCalls implements Screen {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Duration READING = Duration.ofSeconds(30);
    /** The brains are asked of about ten programs at once, each allowed twenty seconds. */
    private static final Duration BRAINS_CHECK = Duration.ofSeconds(90);
    /** A test run may take two minutes. */
    private static final Duration PROBE = Duration.ofSeconds(150);
    /** The first ask for a brain's models opens one session of its adapter, which the engine allows a minute. */
    private static final Duration MODELS = Duration.ofSeconds(90);

    private final SeatDoor door;
    private final boolean workflowPage;
    private final List<String> own;
    /** Touched while holding this object's lock. */
    private Map<String, String> held;

    /**
     * @param door         the engine's door
     * @param workflowPage true for the Workflow page, which holds the workflow and answers the chart; false for the Seats page, which holds
     *                     the switches and the brains
     */
    public SeatsCalls(SeatDoor door, boolean workflowPage) {
        this.door = door;
        this.workflowPage = workflowPage;
        this.own = workflowPage ? List.of(SeatDoor.WORKFLOW) : List.of(SeatDoor.OFF, SeatDoor.BRAINS);
        this.held = new LinkedHashMap<>(door.stored(own));
    }

    @Override
    public Map<String, ScreenCall> calls() {
        return Map.of("seatsView", new ScreenCall(READING, args -> view()),
            "workflowView", new ScreenCall(READING, args -> view()),
            "seatChange", new ScreenCall(READING, args -> change(args.path("seat").asText(), args.path("change"))),
            "brainsStatus", new ScreenCall(BRAINS_CHECK, args -> tree(door.brains())),
            "brainProbe", new ScreenCall(PROBE, args -> tree(door.probe(args.path("brain").asText(),
                args.path("model").isTextual() && !args.path("model").asText().isBlank() ? args.path("model").asText() : null))),
            "conversationBrains", new ScreenCall(READING, args -> tree(door.conversationBrains())),
            "conversationModels", new ScreenCall(MODELS, args -> tree(door.conversationModels(args.path("brain").asText()))),
            "brainConnect", new ScreenCall(READING, args -> tree(door.brainConnect(args.path("brain").asText()))),
            "seatConfigSave", new ScreenCall(READING, args -> refuseSavedConfigurations()),
            "seatConfigApply", new ScreenCall(READING, args -> refuseSavedConfigurations()));
    }

    /** Eclipse keeps no saved seat configurations: its Seats page writes the seats to the workspace's Preferences when the person presses Apply. */
    private static JsonNode refuseSavedConfigurations() {
        throw new IllegalArgumentException("Eclipse keeps no saved seat configurations: the Seats page writes the seats to this workspace's "
            + "Preferences when you press Apply.");
    }

    /** What Apply writes: this page's own settings as the person left them. */
    public synchronized Map<String, String> held() {
        return Map.copyOf(held);
    }

    private synchronized JsonNode view() {
        return tree(workflowPage ? door.workflow(held) : door.seats(held));
    }

    /** One change from the page, held only when the engine would take it; a refusal reaches the page in the engine's words. */
    private synchronized JsonNode change(String seat, JsonNode change) {
        SeatDoor.Edit edited = door.edit(held, seat, change);
        if (edited.refusal().isPresent()) {
            throw new IllegalArgumentException(edited.refusal().get());
        }
        Map<String, String> next = new LinkedHashMap<>();
        own.forEach(key -> next.put(key, edited.values().getOrDefault(key, "")));
        held = next;
        return view();
    }

    private static JsonNode tree(String text) {
        try {
            return JSON.readTree(text);
        } catch (IOException unreadable) {
            throw new IllegalStateException("The engine's answer could not be read.", unreadable);
        }
    }
}
