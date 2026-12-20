package com.versestudio.poems.api;

import com.versestudio.poems.domain.Poem;
import com.versestudio.poems.domain.PoemContent;
import com.versestudio.poems.domain.PoemKind;
import com.versestudio.poems.domain.PoemStatus;
import com.versestudio.poems.domain.PoemText;
import com.versestudio.poems.domain.PoemVersion;
import com.versestudio.poems.domain.VersionKind;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;

/** Request and response bodies for /api/v1/poems. */
public final class PoemDtos {

    static final int MAX_TITLE = 200;
    static final int MAX_BODY = 100_000;
    static final int MAX_TAGS = 20;
    static final int MAX_TAG = 40;
    /** A BCP 47 language tag such as en, gu, hi or en-IN. */
    /** An offline client's own id for a new item: a UUID (ADR 0004). */
    public static final String CLIENT_ID = "^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$";

    static final String LANGUAGE = "^[a-z]{2,3}(-[A-Za-z0-9]{2,8})*$";

    private PoemDtos() {
    }

    /** Title and body may be omitted to start an empty poem. */
    public record CreatePoemRequest(
            @Size(max = MAX_TITLE) String title,
            @Size(max = MAX_BODY) String body,
            @Pattern(regexp = LANGUAGE, message = "must be a language code such as en, gu or hi") String language,
            PoemStatus status,
            @Size(max = MAX_TAGS) List<@NotBlank @Size(max = MAX_TAG) String> tags,
            @Pattern(regexp = CLIENT_ID, message = "must be a UUID") String clientId,
            Instant writtenAt,
            Boolean aiExcluded,
            PoemKind kind) {

        public PoemContent toContent() {
            return new PoemContent(title, body, language, status, tags, aiExcluded, kind);
        }
    }

    /** A full replacement of the editable fields, based on {@code expectedRevision}. */
    public record UpdatePoemRequest(
            @NotNull @Size(max = MAX_TITLE) String title,
            @NotNull @Size(max = MAX_BODY) String body,
            @Pattern(regexp = LANGUAGE, message = "must be a language code such as en, gu or hi") String language,
            @NotNull PoemStatus status,
            @NotNull @Size(max = MAX_TAGS) List<@NotBlank @Size(max = MAX_TAG) String> tags,
            @NotNull @PositiveOrZero Long expectedRevision,
            Boolean aiExcluded,
            PoemKind kind) {

        /** {@code aiExcluded} or {@code kind} omitted (older clients): left as it is. */
        public PoemContent toContent() {
            return new PoemContent(title, body, language, status, tags, aiExcluded, kind);
        }
    }

    public record SaveVersionRequest(@Size(max = 80) String label) {
    }

    public record RestoreVersionRequest(@NotNull @PositiveOrZero Long expectedRevision) {
    }

    public record PoemResponse(
            String id,
            String title,
            String body,
            String language,
            PoemStatus status,
            List<String> tags,
            int wordCount,
            int lineCount,
            long revision,
            Instant createdAt,
            Instant updatedAt,
            Instant deletedAt,
            Instant writtenAt,
            String clientId,
            boolean aiExcluded,
            PoemKind kind) {

        public static PoemResponse from(Poem poem) {
            return new PoemResponse(poem.getId(), poem.getTitle(), poem.getBody(), poem.getLanguage(),
                    poem.getStatus(), poem.getTags(), poem.getWordCount(), poem.getLineCount(),
                    poem.getRevision(), poem.getCreatedAt(), poem.getUpdatedAt(), poem.getDeletedAt(),
                    poem.getWrittenAt(), poem.getClientId(), poem.isAiExcluded(), poem.getKind());
        }
    }

    /** A library row: the opening lines instead of the full body. */
    public record PoemSummary(
            String id,
            String title,
            String excerpt,
            String language,
            PoemStatus status,
            List<String> tags,
            int wordCount,
            int lineCount,
            long revision,
            Instant createdAt,
            Instant updatedAt,
            Instant deletedAt,
            Instant writtenAt,
            boolean aiExcluded,
            PoemKind kind) {

        public static PoemSummary from(Poem poem) {
            return new PoemSummary(poem.getId(), poem.getTitle(), PoemText.excerpt(poem.getBody()),
                    poem.getLanguage(), poem.getStatus(), poem.getTags(), poem.getWordCount(),
                    poem.getLineCount(), poem.getRevision(), poem.getCreatedAt(), poem.getUpdatedAt(),
                    poem.getDeletedAt(), poem.getWrittenAt(), poem.isAiExcluded(), poem.getKind());
        }
    }

    public record VersionSummary(
            String id,
            long revision,
            VersionKind kind,
            String label,
            String title,
            String excerpt,
            int wordCount,
            Instant createdAt) {

        public static VersionSummary from(PoemVersion version) {
            return new VersionSummary(version.id(), version.revision(), version.kind(), version.label(),
                    version.title(), PoemText.excerpt(version.body()), PoemText.wordCount(version.body()),
                    version.createdAt());
        }
    }

    public record VersionResponse(
            String id,
            String poemId,
            long revision,
            VersionKind kind,
            String label,
            String title,
            String body,
            Instant createdAt) {

        public static VersionResponse from(PoemVersion version) {
            return new VersionResponse(version.id(), version.poemId(), version.revision(), version.kind(),
                    version.label(), version.title(), version.body(), version.createdAt());
        }
    }
}
