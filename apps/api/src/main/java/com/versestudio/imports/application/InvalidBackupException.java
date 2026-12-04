package com.versestudio.imports.application;

import com.versestudio.common.error.DomainException;
import com.versestudio.common.error.ErrorCode;

/** The uploaded file isn't a readable backup. The message tells the writer what to export instead. */
public class InvalidBackupException extends DomainException {

    public InvalidBackupException(String message) {
        super(ErrorCode.INVALID_IMPORT_FILE, message);
    }
}
