package com.versestudio.auth.application;

import com.versestudio.common.error.DomainException;
import com.versestudio.common.error.ErrorCode;
import java.time.Duration;

public class TooManyLoginAttemptsException extends DomainException {

    private final Duration retryAfter;

    public TooManyLoginAttemptsException(Duration retryAfter) {
        super(ErrorCode.TOO_MANY_ATTEMPTS, "Too many failed sign-in attempts. Try again later.");
        this.retryAfter = retryAfter;
    }

    public Duration retryAfter() {
        return retryAfter;
    }
}
