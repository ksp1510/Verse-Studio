package com.versestudio.common.api;

import java.time.Instant;

/**
 * Envelope for every JSON response: {@code success, data, error, timestamp} (TDD §12).
 * Exactly one of {@code data} or {@code error} is meaningful.
 */
public record ApiResponse<T>(boolean success, T data, ApiError error, Instant timestamp) {

    public static <T> ApiResponse<T> ok(T data) {
        return new ApiResponse<>(true, data, null, Instant.now());
    }

    public static ApiResponse<Void> failure(ApiError error) {
        return new ApiResponse<>(false, null, error, Instant.now());
    }
}
