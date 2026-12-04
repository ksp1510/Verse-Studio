package com.versestudio.auth.application;

import com.versestudio.common.error.DomainException;
import com.versestudio.common.error.ErrorCode;

/** Deliberately the same message whether the email or the password was wrong. */
public class InvalidCredentialsException extends DomainException {

    public InvalidCredentialsException() {
        super(ErrorCode.INVALID_CREDENTIALS, "Email or password is incorrect.");
    }
}
