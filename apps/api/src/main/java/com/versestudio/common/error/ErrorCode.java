package com.versestudio.common.error;

import org.springframework.http.HttpStatus;

/** Stable error codes shared with clients. Add new codes; never repurpose existing ones. */
public enum ErrorCode {
    VALIDATION_FAILED(HttpStatus.BAD_REQUEST),
    MALFORMED_REQUEST(HttpStatus.BAD_REQUEST),
    INVALID_IMPORT_FILE(HttpStatus.BAD_REQUEST),
    UNAUTHENTICATED(HttpStatus.UNAUTHORIZED),
    INVALID_CREDENTIALS(HttpStatus.UNAUTHORIZED),
    FORBIDDEN(HttpStatus.FORBIDDEN),
    AI_DISABLED(HttpStatus.FORBIDDEN),
    CSRF_INVALID(HttpStatus.FORBIDDEN),
    NOT_FOUND(HttpStatus.NOT_FOUND),
    METHOD_NOT_ALLOWED(HttpStatus.METHOD_NOT_ALLOWED),
    REVISION_CONFLICT(HttpStatus.CONFLICT),
    MEMORY_LIMIT_REACHED(HttpStatus.CONFLICT),
    PROPOSAL_CLOSED(HttpStatus.CONFLICT),
    POST_CLOSED(HttpStatus.CONFLICT),
    SYNC_RESET(HttpStatus.GONE),
    PAYLOAD_TOO_LARGE(HttpStatus.CONTENT_TOO_LARGE),
    UNSUPPORTED_MEDIA_TYPE(HttpStatus.UNSUPPORTED_MEDIA_TYPE),
    TOO_MANY_ATTEMPTS(HttpStatus.TOO_MANY_REQUESTS),
    AI_BUDGET_REACHED(HttpStatus.TOO_MANY_REQUESTS),
    /** The image provider refused this server's key: billing is off (free tier) or the key is wrong. */
    AI_IMAGES_REFUSED(HttpStatus.SERVICE_UNAVAILABLE),
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR),
    AI_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE);

    private final HttpStatus status;

    ErrorCode(HttpStatus status) {
        this.status = status;
    }

    public HttpStatus status() {
        return status;
    }
}
