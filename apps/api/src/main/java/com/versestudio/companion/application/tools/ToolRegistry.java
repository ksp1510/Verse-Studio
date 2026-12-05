package com.versestudio.companion.application.tools;

import com.versestudio.ai.application.AiItem;
import com.versestudio.ai.application.AiTool;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/** The companion's tools, by name (ADR 0005 §5). Runs a model's tool call and reports back. */
@Component
public class ToolRegistry {

    private static final Logger log = LoggerFactory.getLogger(ToolRegistry.class);

    /** A tool call's result, ready for the model and for the record. */
    public record Ran(String label, AiItem.ToolResult result, ToolOutcome outcome) {
    }

    private final Map<String, CompanionTool> tools = new LinkedHashMap<>();
    private final JsonMapper json;

    public ToolRegistry(List<CompanionTool> tools, JsonMapper json) {
        tools.forEach(tool -> this.tools.put(tool.name(), tool));
        this.json = json;
    }

    /** The tools offered to the model for this writer now. */
    public List<AiTool> definitions(String userId) {
        return tools.values().stream().filter(tool -> tool.offered(userId)).map(CompanionTool::definition).toList();
    }

    /** What the conversation's record keeps of a call's arguments. */
    public String recorded(AiItem.ToolCall call) {
        CompanionTool tool = tools.get(call.name());
        return tool == null ? call.arguments() : tool.recorded(call.arguments());
    }

    /** The waiting line for the writer, before running. */
    public String label(AiItem.ToolCall call) {
        CompanionTool tool = tools.get(call.name());
        if (tool == null) {
            return "Looking something up";
        }
        try {
            return tool.label(arguments(call));
        } catch (RuntimeException ex) {
            return "Looking something up";
        }
    }

    /** Never throws for a bad call: the model gets an error result and can try again. */
    public Ran run(ToolContext context, AiItem.ToolCall call) {
        String label = label(call);
        CompanionTool tool = tools.get(call.name());
        if (tool == null || !tool.offered(context.userId())) {
            return error(call, label, "There is no tool called '" + call.name() + "'.");
        }
        try {
            ToolOutcome outcome = tool.run(context, arguments(call));
            return new Ran(label, new AiItem.ToolResult(call.callId(), json.writeValueAsString(outcome.result())),
                    outcome);
        } catch (ToolArguments.Invalid ex) {
            return error(call, label, ex.getMessage());
        } catch (RuntimeException ex) {
            log.error("Tool {} failed", call.name(), ex);
            return error(call, label, "The tool failed. Tell the writer you couldn't look this up just now.");
        }
    }

    private ToolArguments arguments(AiItem.ToolCall call) {
        try {
            String raw = call.arguments() == null || call.arguments().isBlank() ? "{}" : call.arguments();
            return new ToolArguments(json.readTree(raw));
        } catch (JacksonException ex) {
            throw new ToolArguments.Invalid("The arguments must be a JSON object.");
        }
    }

    private Ran error(AiItem.ToolCall call, String label, String message) {
        String output = json.writeValueAsString(Map.of("error", message));
        return new Ran(label, new AiItem.ToolResult(call.callId(), output),
                new ToolOutcome(Map.of("error", message), List.of(), "error: " + message));
    }
}
