package org.jawata.eclipse.access;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.jawata.mcp.engine.SettingKeys;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * The engine's door to the seats as plain text (Sprint 28k, Amendment 3, Stage 25j; contract §2.1): the Seats and Workflow pages of Preferences
 * hold a change until Apply and ask here what the seats would be with it, so the screens bundle names no engine type. The engine's records
 * are turned into JSON once, by {@link #ofTheEngine()}'s implementation, and no page parses anything but that. The settings' format is the
 * engine's alone: a page hands its change over as the screen sent it and keeps what comes back. Only {@link #store} writes, and it writes the
 * workspace's Eclipse preferences, never a file.
 */
public interface SeatDoor {

    /** The seats switched off. */
    String OFF = SettingKeys.SEATS_OFF.name();
    /** The brain each seat runs on. */
    String BRAINS = SettingKeys.SEATS_BRAINS.name();
    /** Where each seat sits in the workflow. */
    String WORKFLOW = SettingKeys.SEATS_WORKFLOW.name();
    /** The three seat settings, in the order Apply writes them. */
    List<String> KEYS = List.of(OFF, BRAINS, WORKFLOW);

    /**
     * One change made: the three settings with it, and the engine's refusal of them if it would refuse.
     *
     * @param values  the three settings by key
     * @param refusal the engine's words when it would refuse; the values are then not to be held
     */
    record Edit(Map<String, String> values, Optional<String> refusal) {

        /** The values are copied, so an answer is not changed by whoever built it. */
        public Edit {
            values = Map.copyOf(values);
        }
    }

    /**
     * The door of the engine running inside this Eclipse.
     *
     * @return the door
     */
    static SeatDoor ofTheEngine() {
        return new EngineSeatDoor();
    }

    /**
     * These seat settings as the engine reads them now: what a page starts holding.
     *
     * @param keys the settings wanted, among {@link #KEYS}
     * @return each key's value, empty text where none is set
     */
    Map<String, String> stored(List<String> keys);

    /**
     * Writes the values a page held into the workspace's preferences, which the engine reads at the next hire; an empty value removes the key.
     *
     * @param held the values by key; a key not among {@link #KEYS} is refused
     */
    void store(Map<String, String> held);

    /**
     * The seats as they would be with these values: for each its name, command, purpose, when it is used, on or off, brain and model, whether
     * the person changed it, and whether its file accepts a brain whose writes only an instruction holds.
     *
     * @param held the settings a page holds by key; a key left out is the stored value
     * @return {@code {seats:[...], errors:[...], refusals:[...]}} as JSON text
     */
    String seats(Map<String, String> held);

    /**
     * Who hires whom with these values: for each seat its place, whether the person moved it, and for a helper outside the tree when it starts.
     *
     * @param held the settings a page holds by key; a key left out is the stored value
     * @return {@code {rows:[...], errors:[...], refusals:[...]}} as JSON text
     */
    String workflow(Map<String, String> held);

    /**
     * Makes one change the page sent and asks the engine whether it would take the result.
     *
     * @param held   the settings the page holds by key; a key left out is the stored value
     * @param seat   the seat changed
     * @param change the change as the screen sent it: {@code {setting: enabled|brain|reset|workflow|workflowDefault, ...}}
     * @return the three settings with the change, and the engine's refusal if any
     * @throws IllegalArgumentException for a change these pages do not make, refused before the engine is asked
     */
    Edit edit(Map<String, String> held, String seat, JsonNode change);

    /**
     * Every agent program a seat could be given, asked of the programs on this machine now.
     *
     * @return the brains as a JSON array
     */
    String brains();

    /**
     * One brain of the engine's list, found by its id; it starts no program.
     *
     * @param brain the brain's id
     * @return {@code {id, loginCommand}} as JSON text
     * @throws IllegalArgumentException when no brain of the engine's list has that id
     */
    String brainConnect(String brain);

    /**
     * A one-word run through a brain; it costs a real run on the person's account and can take two minutes.
     *
     * @param brain the brain's name
     * @param model the model, or null for its own default
     * @return what the run showed, as JSON text
     */
    String probe(String brain, String model);

    /**
     * The brains the chat could run on (Stage 25m): those the brain registry names, ready, then those whose adapter is not on this machine,
     * each with the command that installs it. Starts no program.
     *
     * @return {@code [{id, label, ready, install}]} as JSON text; {@code install} is null for a ready brain
     */
    String conversationBrains();

    /**
     * The models a conversation brain's own session offers. The first ask opens a session of its adapter, which can take a minute; the
     * engine keeps the answer, so later asks start nothing.
     *
     * @param brain the brain's name, one the registry names
     * @return the models' names as a JSON array, empty when the brain offers no choice
     */
    String conversationModels(String brain);
}
