package org.jawata.eclipse.preferences;

import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.jawata.mcp.engine.SettingKey;

/**
 * The words a person reads for each engine setting on jawata's preference pages (Sprint 28k, Amendment 3, Stage 25k; ux report section 5): the
 * label is in words and the dotted key goes in the mouseover. A setting the engine gains without words here is shown by its key, and a test
 * says so, so a new setting cannot slip onto the page unnamed.
 */
public final class SettingWords {

    private static final Map<String, String> WORDS = Map.ofEntries(
        Map.entry("jawata.rules.limit", "Most rules in one seat's brief"),
        Map.entry("jawata.experience.allowSchemaUpgrade", "Allow upgrading the shared store's format"),
        Map.entry("jawata.experience.shared.dir", "Folder of the shared knowledge store"),
        Map.entry("jawata.data.home", "Data folder"),
        Map.entry("jawata.timeout.seconds", "Seconds a health check waits for the workspace"),
        Map.entry("jawata.absolute.paths", "Absolute paths in health check answers"),
        Map.entry("jawata.runtime.dir", "Folder for heap dumps and recordings"),
        Map.entry("jawata.coverage.dir", "Folder for coverage evidence"),
        Map.entry("jawata.memory.maxDepth", "Deepest level the memory crawl follows"),
        Map.entry("jawata.memory.maxFiles", "Most files one memory crawl reads"),
        Map.entry("jawata.memory.maxBytes", "Most bytes one memory crawl reads"),
        Map.entry("jawata.corpus.max.incremental", "Changed entries before a full refresh"),
        Map.entry("jawata.embed.disabled", "Search by keywords only, with no embedding model"),
        Map.entry("jawata.memory.roots", "Folders to load memory from"),
        Map.entry("jawata.experience.store", "Store"),
        Map.entry("jawata.backups.depth", "Backup copies"),
        Map.entry("jawata.backups.scheduled.depth", "Daily backup copies"),
        Map.entry("jawata.stories.dir", "Story export folder"),
        Map.entry("jawata.transcript.enabled", "Keep the discussion so it can be recalled"));

    /** The settings that are on or off, shown as a checkbox. */
    private static final Set<String> SWITCHES = Set.of("jawata.experience.allowSchemaUpgrade", "jawata.absolute.paths", "jawata.embed.disabled",
        "jawata.transcript.enabled");

    private SettingWords() {
    }

    /**
     * The label of a setting in words.
     *
     * @param key the setting
     * @return its words, or empty when none are written for it
     */
    public static Optional<String> wordsFor(SettingKey key) {
        return Optional.ofNullable(WORDS.get(key.name()));
    }

    /**
     * Whether a setting is on or off, so the page shows it as a checkbox.
     *
     * @param key the setting
     * @return true for an on-or-off setting
     */
    public static boolean isSwitch(SettingKey key) {
        return SWITCHES.contains(key.name());
    }
}
