package org.jawata.eclipse.screens;

import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Supplier;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.NullNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;

/**
 * What the Memory screen may ask (Sprint 28k, Amendment 3, Stage 25h): the store's figures, the store actions this host allows, and the two
 * file dialogs. The page names an action and its arguments; the host builds the engine's call from the arguments that action takes and no
 * others, so a page cannot pass the engine a confirmation the person never gave. Wipe, Clean up, putting a version back and retiring a rule ask
 * the person first, in Eclipse's own dialog, before their deadline starts.
 */
public final class MemoryCalls implements Screen {

    private static final ObjectMapper JSON = new ObjectMapper();
    /** A reading, or a change of one row. */
    static final Duration READING = Duration.ofSeconds(30);
    /** An action that reads or rewrites the whole store: loading every memory file, a copy, an export, a wipe. */
    static final Duration WHOLE_STORE = Duration.ofMinutes(10);
    /** A file dialog waits for the person, who may take their time. */
    static final Duration PERSON = Duration.ofHours(1);

    /** The words of the questions, as the studio asks them, less what is not true inside Eclipse. */
    static final String CLEAN_UP_QUESTION = "Clean up runs three steps on this store:\n"
        + "• prune — drop rejected/superseded entries older than 30 days\n"
        + "• dedup + merge — duplicate groups merged (best survives, rest superseded)\n"
        + "• compact — reclaim file space\n\nContinue?";
    static final String WIPE_QUESTION = "Wipe removes EVERY entry from this store. Continue?";

    /**
     * Opens a file dialog for the person.
     */
    public interface Files {
        /**
         * @param title      the dialog's title
         * @param extensions the file name extensions offered, without the dot
         * @return the file the person chose, or empty when they cancelled
         */
        Optional<String> open(String title, List<String> extensions);

        /**
         * @param title      the dialog's title
         * @param name       the file name the dialog suggests
         * @param extensions the file name extensions offered, without the dot
         * @return where the person chose to write, or empty when they cancelled
         */
        Optional<String> save(String title, String name, List<String> extensions);
    }

    /** One store action: how long it may take, what the person is asked first, and the engine's arguments built from the page's. */
    private record Verb(Duration deadline, Function<JsonNode, Optional<String>> question, Function<JsonNode, ObjectNode> engineArguments) {

        static Verb plain(Duration deadline, Function<JsonNode, ObjectNode> engineArguments) {
            return new Verb(deadline, args -> Optional.empty(), engineArguments);
        }
    }

    private final BiFunction<String, String, String> engine;
    private final Supplier<String> mode;
    private final Files files;
    private final Map<String, Verb> verbs = Map.ofEntries(
        Map.entry("load", Verb.plain(WHOLE_STORE, args -> kind("load"))),
        Map.entry("backup", Verb.plain(WHOLE_STORE, args -> kind("backup"))),
        Map.entry("export", Verb.plain(WHOLE_STORE, args -> kind("export").put("path", text(args, "path")))),
        Map.entry("import", Verb.plain(WHOLE_STORE, args -> kind("import").put("path", text(args, "path")))),
        Map.entry("restore", new Verb(WHOLE_STORE, MemoryCalls::restoreQuestion, MemoryCalls::restoreArguments)),
        Map.entry("list", Verb.plain(READING, MemoryCalls::listArguments)),
        Map.entry("promote", Verb.plain(READING, args -> kind("promote").put("id", text(args, "id")))),
        Map.entry("promote_rule", Verb.plain(READING, MemoryCalls::ruleArguments)),
        Map.entry("retire_rule", new Verb(READING, MemoryCalls::retireQuestion, args -> kind("retire_rule").put("id", text(args, "id")))),
        Map.entry("wipe", new Verb(WHOLE_STORE, args -> Optional.of(WIPE_QUESTION), args -> kind("wipe"))),
        Map.entry("cleanUp", new Verb(WHOLE_STORE, args -> Optional.of(CLEAN_UP_QUESTION), args -> kind("cleanUp"))));

    /**
     * @param engine runs one tool, given and answering JSON text
     * @param mode   the store setting as this Eclipse has it: shared, workspace, memory, or the path of a folder
     * @param files  opens the file dialogs
     */
    public MemoryCalls(BiFunction<String, String, String> engine, Supplier<String> mode, Files files) {
        this.engine = engine;
        this.mode = mode;
        this.files = files;
    }

    @Override
    public Map<String, ScreenCall> calls() {
        return Map.of(
            "knowledgeStatus", new ScreenCall(READING, args -> status()),
            "experienceVerb", new ScreenCall(args -> verbOf(args).deadline(), args -> verbOf(args).question().apply(args.path("args")), this::run),
            "openDialog", new ScreenCall(PERSON, args -> chosen(files.open(title(args), extensions(args)))),
            "saveDialog", new ScreenCall(PERSON, args -> chosen(files.save(title(args), args.path("options").path("name").asText("export.json"), extensions(args)))));
    }

    private JsonNode status() {
        ObjectNode status = JSON.createObjectNode().put("mode", mode.get());
        status.set("stats", data(engine.apply("experience", kind("stats").toString())));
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

    private JsonNode run(JsonNode args) {
        String name = args.path("verb").asText();
        if ("cleanUp".equals(name)) {
            ObjectNode steps = JSON.createObjectNode();
            steps.set("prune", data(engine.apply("experience", kind("prune").put("days", 30).toString())));
            steps.set("dedup", data(engine.apply("experience", kind("dedup").put("confirm", true).toString())));
            steps.set("compact", data(engine.apply("experience", kind("compact").toString())));
            return steps;
        }
        return data(engine.apply("experience", verbOf(args).engineArguments().apply(args.path("args")).toString()));
    }

    private static Optional<String> restoreQuestion(JsonNode args) {
        String name = args.path("name").asText("");
        if (name.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of("Restore “" + name + "”?\n\nEvery entry in this store is replaced by the ones that version holds — anything written since it "
            + "was taken is gone from the store.\n\nA copy of the CURRENT state is taken first, so this is itself undoable.");
    }

    /** Asked with no name the engine lists the versions; with one it puts that one back, and only this host says the person confirmed. */
    private static ObjectNode restoreArguments(JsonNode args) {
        String name = args.path("name").asText("");
        return name.isEmpty() ? kind("restore") : kind("restore").put("name", name).put("confirm", true);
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
        rule.putArray("ids").addAll(args.path("ids").isArray() ? (com.fasterxml.jackson.databind.node.ArrayNode) args.path("ids") : JSON.createArrayNode());
        return rule;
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
        List<String> names = new java.util.ArrayList<>();
        args.path("options").path("extensions").forEach(name -> names.add(name.asText()));
        return List.copyOf(names);
    }

    private static JsonNode chosen(Optional<String> file) {
        return file.<JsonNode>map(TextNode::new).orElse(NullNode.getInstance());
    }

    /** The data of an engine answer, or the engine's own words as the failure the page shows. */
    private static JsonNode data(String answer) {
        JsonNode response;
        try {
            response = JSON.readTree(answer);
        } catch (IOException unreadable) {
            throw new IllegalStateException("The engine's answer could not be read.", unreadable);
        }
        if (!response.path("success").asBoolean()) {
            throw new IllegalStateException(response.path("error").path("message").asText("The engine did not answer."));
        }
        return response.path("data");
    }
}
