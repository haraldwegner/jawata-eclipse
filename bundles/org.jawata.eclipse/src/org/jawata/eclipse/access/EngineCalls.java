package org.jawata.eclipse.access;

import java.util.Optional;

import org.jawata.eclipse.host.EclipseEngine;
import org.jawata.eclipse.host.EngineStartup;
import org.jawata.mcp.engine.ToolCalls;
import org.jawata.mcp.engine.ToolNotFoundException;
import org.jawata.mcp.models.CallerIdentity;
import org.jawata.mcp.models.ToolResponse;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * The engine's tools as plain text (Sprint 28k, Amendment 3, Stage 25f; contract §2.1): JSON in, JSON out, so that a bundle of screens calls a
 * tool without naming one engine type. Each call passes the same gates as any other, and is recorded as a person's screen rather than an agent.
 */
public final class EngineCalls {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final CallerIdentity SCREEN = new CallerIdentity("eclipse-screen", CallerIdentity.Origin.EDITOR);

    private EngineCalls() {
    }

    /**
     * Runs one tool of the engine inside this Eclipse.
     *
     * @param tool          the tool's published name
     * @param argumentsJson its arguments as JSON text
     * @return the tool's answer as JSON text; when there is no engine, or the arguments or tool are wrong, an answer saying which
     */
    public static String call(String tool, String argumentsJson) {
        Optional<ToolCalls> tools = EngineStartup.running().flatMap(EclipseEngine::engine).map(engine -> engine.api().tools());
        if (tools.isEmpty()) {
            return text(ToolResponse.error("ENGINE_NOT_RUNNING", "The engine inside Eclipse is not running.", "It starts with the workbench; look in the Error Log if it has not."));
        }
        try {
            return text(tools.get().callTool(tool, JSON.readTree(argumentsJson), SCREEN));
        } catch (ToolNotFoundException unknown) {
            return text(ToolResponse.error("UNKNOWN_TOOL", "The engine has no tool named " + tool + ".", null));
        } catch (JsonProcessingException unreadable) {
            return text(ToolResponse.error("BAD_ARGUMENTS", "The arguments are not JSON: " + unreadable.getOriginalMessage(), null));
        }
    }

    /**
     * Which knowledge store the engine's setting names: shared, workspace, memory or a folder, read from the settings of the engine
     * running in this Eclipse. The settings answer as Preferences say now, so after the store is changed there and before Eclipse is
     * restarted this names the store the engine will open, not the one it has open.
     *
     * @return the setting, or empty when no engine runs or nothing sets it
     */
    public static Optional<String> storeSetting() {
        return EngineStartup.running().flatMap(EclipseEngine::engine)
            .flatMap(engine -> engine.host().settings().get(org.jawata.mcp.engine.SettingKeys.EXPERIENCE_STORE.name()));
    }

    private static String text(ToolResponse response) {
        try {
            return JSON.writeValueAsString(response);
        } catch (JsonProcessingException unwritable) {
            return "{\"success\":false,\"error\":{\"code\":\"UNWRITABLE_ANSWER\",\"message\":\"The tool's answer could not be written as JSON.\"}}";
        }
    }
}
