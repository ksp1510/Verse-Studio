package com.versestudio.auth.application;

/** What the client learns about the signed-in owner. */
public record CurrentUser(String id, String email, String displayName) {

    static CurrentUser from(VerseUserPrincipal principal) {
        return new CurrentUser(principal.id(), principal.email(), principal.displayName());
    }
}
