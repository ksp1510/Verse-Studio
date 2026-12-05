package com.versestudio.companion.application.tools;

import com.versestudio.ai.application.AiTool;

/**
 * A read-only tool the companion can call (ADR 0005 §5). Each one validates its own
 * arguments, works only on the writer's own items, and leaves out poems kept away
 * from the companion (it reads through the query services, which do that).
 */
public interface CompanionTool {

    AiTool definition();

    default String name() {
        return definition().name();
    }

    /** What the writer sees while it runs, e.g. "Searching your poems for “rain”". */
    String label(ToolArguments args);

    /** @throws ToolArguments.Invalid when the arguments don't make sense; the model is told and can retry */
    ToolOutcome run(String userId, ToolArguments args);

    /** For tools that need the conversation; most only need whose library it is. */
    default ToolOutcome run(ToolContext context, ToolArguments args) {
        return run(context.userId(), args);
    }

    /** Whether the model is offered this tool for this writer now (e.g. only while memory is on). */
    default boolean offered(String userId) {
        return true;
    }

    /**
     * The arguments as kept in the conversation's record. Most tools keep them as sent
     * (search words, ids); a tool whose arguments hold the writer's words keeps less.
     */
    default String recorded(String arguments) {
        return arguments;
    }
}
