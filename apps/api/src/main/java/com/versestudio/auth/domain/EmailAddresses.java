package com.versestudio.auth.domain;

import java.util.Locale;

public final class EmailAddresses {

    private EmailAddresses() {
    }

    /** Canonical form used for storage and lookup. */
    public static String normalize(String email) {
        return email == null ? null : email.trim().toLowerCase(Locale.ROOT);
    }
}
