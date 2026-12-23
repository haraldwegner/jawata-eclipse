package org.jawata.eclipse.tests;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;

import org.eclipse.core.runtime.Platform;
import org.eclipse.core.runtime.preferences.IEclipsePreferences;
import org.eclipse.core.runtime.preferences.InstanceScope;
import org.jawata.eclipse.host.EclipseEngine;
import org.jawata.eclipse.host.EngineStartup;
import org.jawata.spi.host.McpEndpoint;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.osgi.framework.FrameworkUtil;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * Plan Stage 25b (spec D15): the plug-in works with no studio beside it. The engine inside this Eclipse hires a seat by its name from the
 * seats sealed in it, refuses a seat file named by path and a seat the person switched off, and runs the seat on the brain its seat settings
 * name. Both brains are the engine's stand-in ACP agent, so no paid program can start; each is started with a label of its own on its command
 * line, and which label the machine ran is which brain the hire started.
 */
public class SealedSeatsInEclipseTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final List<String> KEYS = List.of("jawata.agent.hireBrains", "jawata.seats.brains", "jawata.seats.off");
    private static final String CHOSEN = "brain-the-person-chose";
    private static final String SEAT_DEFAULT = "brain-the-seat-file-names";

    private Path dir;
    private IEclipsePreferences preferences;
    private McpClient client;

    @BeforeEach
    public void setUp() throws Exception {
        dir = Files.createTempDirectory("jawata-sealed-seats-");
        try (InputStream in = SealedSeatsInEclipseTest.class.getResourceAsStream("/test-resources/acp/FakeAcpAgent.java.txt")) {
            assertNotNull(in, "the stand-in agent is not in the engine's contracts jar");
            Files.write(dir.resolve("FakeAcpAgent.java"), in.readAllBytes());
        }
        String java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        String agent = dir.resolve("FakeAcpAgent.java").toString();
        ObjectNode registry = JSON.createObjectNode();
        registry.set("codex", program(java, agent, CHOSEN));
        registry.set("claude-code", program(java, agent, SEAT_DEFAULT));
        preferences = InstanceScope.INSTANCE.getNode(EclipseEngine.PLUGIN_ID);
        preferences.put("jawata.agent.hireBrains", registry.toString());
        preferences.put("jawata.seats.brains", "cataloguer=codex/stand-in-model;architect=codex/stand-in-model");
        preferences.flush();

        EclipseEngine engine = Await.found("the workbench started the engine", EngineStartup::running);
        McpEndpoint at = Await.found("the listener came up", () -> engine.endpoint().reached());
        client = McpClient.connect(at.url());
        Await.found("the hire tool is listed", () -> client.toolNames().filter(names -> names.contains("hire")));
    }

    /** A registry entry starting the stand-in with a label it ignores and the process list shows. */
    private ObjectNode program(String java, String agent, String label) {
        ObjectNode entry = JSON.createObjectNode();
        entry.putArray("command").add(java).add(agent).add(label);
        entry.putObject("env").put("FAKE_ACP_STATE", dir.toString());
        return entry;
    }

    @AfterEach
    public void tearDown() throws Exception {
        for (String key : KEYS) {
            preferences.remove(key);
        }
        preferences.flush();
        try (Stream<Path> walk = Files.walk(dir)) {
            walk.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
        }
    }

    private String hire(String seat, String brief, Path seatFile) throws Exception {
        ObjectNode args = JSON.createObjectNode().put("hirer", "main").put("seat", seat).put("brief", brief).put("task", "describing nothing")            .put("workingDirectory", dir.toString());
        if (seatFile != null) {
            args.put("seatFile", seatFile.toString());
        }
        args.putArray("steps").addObject().put("tool", "health_check").putObject("arguments");
        return McpClient.text(client.call("hire", args.toString()));
    }

    /** The command lines of the stand-ins of this test that run now, added to {@code seen}. */
    private void watch(Set<String> seen) {
        ProcessHandle.allProcesses().map(process -> process.info().commandLine().orElse(""))
            .filter(line -> line.contains(dir.toString()) && line.contains("FakeAcpAgent")).forEach(seen::add);
    }

    @Test
    public void aSeatIsHiredByNameAndRunsOnTheBrainItsSettingsChose() throws Exception {
        String answer = hire("architect", "Describe nothing and stop.", null);

        assertFalse(answer.contains("\"success\":false"), "the hire by name was refused: " + answer);
        Set<String> seen = new TreeSet<>();
        for (int i = 0; i < 600 && seen.isEmpty(); i++) {
            watch(seen);
            Thread.sleep(100);
        }
        assertAll(
            () -> assertTrue(seen.stream().anyMatch(line -> line.contains(CHOSEN)), "the brain the seat settings chose was not started: " + seen + " " + answer),
            () -> assertTrue(seen.stream().noneMatch(line -> line.contains(SEAT_DEFAULT)), "the seat file's own brain was started: " + seen));
    }

    @Test
    public void aSeatFileNamedByPathAndASeatSwitchedOffAreRefusedAndNoBrainStarts() throws Exception {
        Path foreign = Files.writeString(dir.resolve("cataloguer.md"), "---\nname: cataloguer\nbrain: codex\n---\n\nDescribe.\n");
        Set<String> seen = new TreeSet<>();
        String byPath = hire("cataloguer", "Describe nothing.", foreign);
        watch(seen);
        preferences.put("jawata.seats.off", "cataloguer");
        preferences.flush();
        String off = hire("cataloguer", "Describe nothing.", null);
        for (int i = 0; i < 30; i++) {
            watch(seen);
            Thread.sleep(100);
        }

        assertAll(
            () -> assertTrue(byPath.contains("refused"), "a seat file outside the sealed set was not refused: " + byPath),
            () -> assertTrue(off.contains("switched off"), "a seat switched off was not refused: " + off),
            () -> assertEquals(Set.of(), seen, "a refused hire started a brain"));
    }

    @Test
    public void noSeatFileExistsOutsideThePlugin() throws Exception {
        Path state = Platform.getStateLocation(FrameworkUtil.getBundle(EclipseEngine.class)).toFile().toPath();
        try (Stream<Path> walk = Files.walk(state)) {
            List<Path> seats = walk.filter(p -> p.getFileName().toString().endsWith(".md") && p.getParent().getFileName().toString().equals("seats"))
                .toList();
            assertEquals(List.of(), seats, "seat files were put on disk in the plug-in's state area");
        }
    }
}
