package com.versestudio.auth.application;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * First-run owner account, from VERSE_OWNER_EMAIL / VERSE_OWNER_PASSWORD.
 * Only used while the users collection is empty.
 */
@ConfigurationProperties("verse.owner")
public record OwnerProperties(String email, String password, @DefaultValue("Writer") String displayName) {

    @Override
    public String toString() {
        return "OwnerProperties[email=" + email + ", password=***]";
    }
}
