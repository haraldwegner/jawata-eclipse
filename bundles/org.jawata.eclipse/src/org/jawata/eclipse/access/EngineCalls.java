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
     * One of the engine's settings as this Eclipse answers it: what the person set in Preferences, else what Eclipse was started with, else the
     * plug-in's default, resolved by the same {@link org.jawata.eclipse.host.EclipseSettings} the engine starts with. It is read now, so a value
     * changed in Preferences since the engine started shows here before the engine uses it.
     *
     * @param key the setting's name, such as {@code jawata.experience.store}
     * @return its value, or empty when nothing sets it
     */
    public static Optional<String> setting(String key) {
        org.eclipse.core.runtime.preferences.IEclipsePreferences defaultNode =
            org.eclipse.core.runtime.preferences.DefaultScope.INSTANCE.getNode(EclipseEngine.PLUGIN_ID);
        java.util.Map<String, String> defaults = new java.util.HashMap<>();
        try {
            for (String name : defaultNode.keys()) {
                defaults.put(name, defaultNode.get(name, null));
            }
        } catch (org.osgi.service.prefs.BackingStoreException unreadable) {
            // the defaults cannot be listed: what the person set and what Eclipse was started with still answer
        }
        return new org.jawata.eclipse.host.EclipseSettings(org.eclipse.core.runtime.preferences.InstanceScope.INSTANCE.getNode(EclipseEngine.PLUGIN_ID),
            org.eclipse.core.runtime.preferences.ConfigurationScope.INSTANCE.getNode(EclipseEngine.PLUGIN_ID), defaults, System::getProperty).get(key);
    }

    private static String text(ToolResponse response) {
        try {
            return JSON.writeValueAsString(response);
        } catch (JsonProcessingException unwritable) {
            return "{\"success\":false,\"error\":{\"code\":\"UNWRITABLE_ANSWER\",\"message\":\"The tool's answer could not be written as JSON.\"}}";
        }
    }
}
