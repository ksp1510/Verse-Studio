package com.versestudio.literary.application;

import com.versestudio.common.error.DomainException;
import com.versestudio.common.error.ErrorCode;
import com.versestudio.memory.application.CompanionAccess;
import com.versestudio.poems.domain.PoemKind;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import org.springframework.stereotype.Component;

/** Shared checks for the literary features: the writer's companion must be on (PRD LIT-10). */
@Component
public class LiteraryAccess {

    private final CompanionAccess companion;

    public LiteraryAccess(CompanionAccess companion) {
        this.companion = companion;
    }

    public void checkEnabled(String userId) {
        if (!companion.allows(userId)) {
            throw new DomainException(ErrorCode.AI_DISABLED,
                    "The companion is switched off. Turn it on in Settings → Preferences.");
        }
    }

    /**
     * What an analysis was made from: the title and text, and the kind when it isn't a poem
     * (a different kind is read by different rules). A poem's hash is the same as before kinds existed.
     */
    public static String hash(PoemKind kind, String title, String body) {
        String text = hash(title, body);
        return PoemKind.orPoem(kind) == PoemKind.POEM ? text : hash(kind.name(), text);
    }

    /** SHA-256 of a poem's title and text. */
    public static String hash(String title, String body) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            digest.update((title == null ? "" : title).getBytes(StandardCharsets.UTF_8));
            digest.update((byte) 0);
            return HexFormat.of().formatHex(digest.digest((body == null ? "" : body).getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }
}
