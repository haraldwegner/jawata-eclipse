package org.jawata.eclipse.screens;

import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.NullNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;

/**
 * What the Memory screen may ask (Sprint 28k, Amendment 3, Stage 25h): the store's figures, the store actions this host allows, and the two
 * file dialogs. The page names an action and its arguments; each action builds the engine's call from the arguments it takes and no others,
 * so a page cannot pass the engine a confirmation the person never gave, and exports and imports only a file the person chose in this host's
 * dialog. Wipe, Clean up, putting a version back and retiring a rule ask the person first, in Eclipse's own dialog, before their deadline starts.
 */
public final class MemoryCalls implements Screen {

    private static final ObjectMapper JSON = new ObjectMapper();
    /** A reading, or a change of one row. */
    static final Duration READING = Duration.ofSeconds(30);
    /** An action that reads or rewrites the whole store: loading every memory file, a copy, an export, a wipe. */
    static final Duration WHOLE_STORE = Duration.ofMinutes(10);
    /** A file dialog waits for the person, who may take their time. */
    static final Duration PERSON = Duration.ofHours(1);

    /** The studio's questions, word for word, except that inside Eclipse there is one store and nothing is selected. */
    static final String CLEAN_UP_QUESTION = "clean up runs three steps on this store:\n"
        + "• prune — drop rejected/superseded entries older than 30 days\n"
        + "• dedup + merge — duplicate groups merged (best survives, rest superseded)\n"
        + "• compact — reclaim file space\n\nContinue?";
    static final String WIPE_QUESTION = "wipe removes EVERY entry from this store. Continue?";

    /** One store action: how long it may take, what the person is asked first, and what it does, each given the page's arguments. */
    private record Verb(Function<JsonNode, Duration> deadline, Function<JsonNode, Optional<String>> question, UnaryOperator<JsonNode> run) {
    }

    private final BiFunction<String, String, String> engine;
    private final Supplier<String> mode;
    private final ScreenFiles files;
    /** The paths the person chose in this host's dialogs: the only ones an export writes to or an import reads. */
    private final Set<String> chosen = ConcurrentHashMap.newKeySet();
    private final Map<String, Verb> verbs;

    /**
     * @param engine runs one tool, given and answering JSON text
     * @param mode   the store setting as this Eclipse has it: shared, workspace, memory, or the path of a folder
     * @param files  opens the file dialogs
     */
    public MemoryCalls(BiFunction<String, String, String> engine, Supplier<String> mode, ScreenFiles files) {
        this.engine = engine;
        this.mode = mode;
        this.files = files;
        this.verbs = Map.ofEntries(
            Map.entry("load", plain(WHOLE_STORE, args -> experience(kind("load")))),
            Map.entry("backup", plain(WHOLE_STORE, args -> experience(kind("backup")))),
            Map.entry("export", plain(WHOLE_STORE, args -> experience(kind("export").put("path", chosenPath(args))))),
            Map.entry("import", plain(WHOLE_STORE, args -> experience(kind("import").put("path", chosenPath(args))))),
            Map.entry("restore", new Verb(args -> named(args) ? WHOLE_STORE : READING, MemoryCalls::restoreQuestion, this::restore)),
            Map.entry("list", plain(READING, args -> experience(listArguments(args)))),
            Map.entry("promote", plain(READING, args -> experience(kind("promote").put("id", text(args, "id"))))),
            Map.entry("promote_rule", plain(READING, args -> experience(ruleArguments(args)))),
            Map.entry("retire_rule", new Verb(args -> READING, MemoryCalls::retireQuestion, args -> experience(kind("retire_rule").put("id", text(args, "id"))))),
            Map.entry("wipe", new Verb(args -> WHOLE_STORE, args -> Optional.of(WIPE_QUESTION), args -> experience(kind("wipe")))),
            Map.entry("cleanUp", new Verb(args -> WHOLE_STORE, args -> Optional.of(CLEAN_UP_QUESTION), this::cleanUp)));
    }

    @Override
    public Map<String, ScreenCall> calls() {
        return Map.of(
            "knowledgeStatus", new ScreenCall(READING, args -> status()),
            "experienceVerb", new ScreenCall(args -> verbOf(args).deadline().apply(args.path("args")),
                args -> verbOf(args).question().apply(args.path("args")), args -> verbOf(args).run().apply(args.path("args"))),
            "openDialog", new ScreenCall(PERSON, args -> remembered(files.open(title(args), extensions(args)))),
            "saveDialog", new ScreenCall(PERSON, args -> remembered(files.save(title(args), args.path("options").path("name").asText("export.json"), extensions(args)))));
    }

    private static Verb plain(Duration deadline, UnaryOperator<JsonNode> run) {
        return new Verb(args -> deadline, args -> Optional.empty(), run);
    }

    private JsonNode status() {
        ObjectNode status = JSON.createObjectNode().put("mode", mode.get());
        status.set("stats", experience(kind("stats")));
        return status;
    }

    private Verb verbOf(JsonNode args) {
        String name = args.path("verb").asText();
        Verb verb = verbs.get(name);
        if (verb == null) {
            throw new IllegalArgumentException(name + " is not a store action this page may ask for.");
        }
        return verb;
    }

    /** The host's one-question hygiene pass: the three steps the studio runs, each answer kept under its name. */
    private JsonNode cleanUp(JsonNode args) {
        ObjectNode steps = JSON.createObjectNode();
        steps.set("prune", experience(kind("prune").put("days", 30)));
        steps.set("dedup", experience(kind("dedup").put("confirm", true)));
        steps.set("compact", experience(kind("compact")));
        return steps;
    }

    /** Asked with no name the engine lists the versions; with one it puts that one back, and only this host says the person confirmed. */
    private JsonNode restore(JsonNode args) {
        return experience(named(args) ? kind("restore").put("name", args.path("name").asText()).put("confirm", true) : kind("restore"));
    }

    private static boolean named(JsonNode args) {
        return !args.path("name").asText("").isEmpty();
    }

    private static Optional<String> restoreQuestion(JsonNode args) {
        if (!named(args)) {
            return Optional.empty();
        }
        return Optional.of("Restore “" + args.path("name").asText() + "”?\n\nEvery entry in this store is replaced by the ones that version holds — "
            + "anything written since it was taken is gone from the store.\n\nA copy of the CURRENT state is taken first, so this is itself undoable.");
    }

    private static Optional<String> retireQuestion(JsonNode args) {
        return Optional.of("Retire this rule?\n\n" + args.path("summary").asText("") + "\n\nIt stops being offered as guidance from now on. It is NOT "
            + "deleted and NOT marked wrong — it stays readable, with the date it stopped applying.\n\nContinue?");
    }

    private static ObjectNode listArguments(JsonNode args) {
        ObjectNode list = kind("list").put("limit", Math.min(200, Math.max(1, args.path("limit").asInt(200))));
        if (args.path("type").isTextual()) {
            list.put("type", args.path("type").asText());
        }
        return list;
    }

    private static ObjectNode ruleArguments(JsonNode args) {
        ObjectNode rule = kind("promote_rule").put("summary", text(args, "summary"));
        ArrayNode ids = rule.putArray("ids");
        args.path("ids").forEach(id -> ids.add(id.asText()));
        return rule;
    }

    /** A path for an export or an import, which must be one the person chose in this host's dialog. */
    private String chosenPath(JsonNode args) {
        String path = text(args, "path");
        if (!chosen.contains(path)) {
            throw new IllegalArgumentException("Only a file chosen in this Eclipse's file dialog can be exported to or imported.");
        }
        return path;
    }

    private JsonNode remembered(Optional<String> file) {
        file.ifPresent(chosen::add);
        return file.<JsonNode>map(TextNode::new).orElse(NullNode.getInstance());
    }

    private static ObjectNode kind(String kind) {
        return JSON.createObjectNode().put("kind", kind);
    }

    private static String text(JsonNode args, String field) {
        JsonNode value = args.path(field);
        if (!value.isTextual() || value.asText().isBlank()) {
            throw new IllegalArgumentException("This action needs " + field + ".");
        }
        return value.asText();
    }

    private static String title(JsonNode args) {
        return args.path("options").path("title").asText("jawata");
    }

    private static List<String> extensions(JsonNode args) {
        List<String> names = new ArrayList<>();
        args.path("options").path("extensions").forEach(name -> names.add(name.asText()));
        return List.copyOf(names);
    }

    /** The data of the engine's experience tool's answer, or the engine's own words as the failure the page shows. */
    private JsonNode experience(ObjectNode arguments) {
        JsonNode response;
        try {
            response = JSON.readTree(engine.apply("experience", arguments.toString()));
        } catch (IOException unreadable) {
            throw new IllegalStateException("The engine's answer could not be read.", unreadable);
        }
        if (!response.path("success").asBoolean()) {
            throw new IllegalStateException(response.path("error").path("message").asText("The engine did not answer."));
        }
        return response.path("data");
    }
}
