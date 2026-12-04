package com.versestudio.common.api;

import java.util.List;

/**
 * Machine-readable error. {@code code} is stable and safe to branch on in clients;
 * {@code message} is for people. {@code requestId} matches the X-Request-Id header and the logs.
 */
public record ApiError(String code, String message, List<FieldViolation> details, String requestId) {

    public ApiError {
        details = details == null ? List.of() : List.copyOf(details);
    }
}
