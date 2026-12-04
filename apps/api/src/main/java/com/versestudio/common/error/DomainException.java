package com.versestudio.common.error;

/**
 * Base for expected, client-visible failures. Its message is returned to the client,
 * so it must never contain poem text, secrets or internal details.
 */
public class DomainException extends RuntimeException {

    private final ErrorCode code;

    public DomainException(ErrorCode code, String message) {
        super(message);
        this.code = code;
    }

    public ErrorCode code() {
        return code;
    }
}
