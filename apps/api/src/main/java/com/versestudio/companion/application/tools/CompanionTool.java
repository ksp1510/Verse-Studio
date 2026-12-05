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
}
