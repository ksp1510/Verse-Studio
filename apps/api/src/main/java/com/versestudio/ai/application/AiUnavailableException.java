package com.versestudio.ai.application;

import com.versestudio.common.error.DomainException;
import com.versestudio.common.error.ErrorCode;

/** The provider failed, timed out or refused. The writer's work is never affected. */
public class AiUnavailableException extends DomainException {

    public AiUnavailableException(String detail, Throwable cause) {
        super(ErrorCode.AI_UNAVAILABLE, "The companion couldn't answer just now. Your work is safe; try again in a moment.");
        initCause(cause);
        this.detail = detail;
    }

    private final String detail;

    /** For logs only: what went wrong, without any poem text. */
    public String detail() {
        return detail;
    }
}
