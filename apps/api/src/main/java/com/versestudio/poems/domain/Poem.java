package com.versestudio.poems.domain;

import java.time.Instant;
import java.util.List;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.annotation.Version;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.CompoundIndexes;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * A poem (TDD §6 poems). {@code revision} is the optimistic-concurrency token
 * clients send back as {@code expectedRevision}; every save increments it.
 * A trashed poem has {@code deletedAt} set and is read-only until restored.
 * {@code writtenAt} is when the poem was written: its creation time, or the
 * original date of an imported poem. {@code importSource}/{@code importId}
 * identify where an imported poem came from, so re-imports skip it.
 * {@code clientId} is the id an offline client gave the poem before the server saw it (ADR 0004).
 */
@Document("poems")
@CompoundIndexes({
    @CompoundIndex(name = "user_trash_updated", def = "{'userId': 1, 'deletedAt': 1, 'updatedAt': -1}"),
    @CompoundIndex(name = "user_trash_written", def = "{'userId': 1, 'deletedAt': 1, 'writtenAt': -1}"),
    @CompoundIndex(name = "user_tags", def = "{'userId': 1, 'tags': 1}"),
    @CompoundIndex(name = "user_import", def = "{'userId': 1, 'importSource': 1, 'importId': 1}", unique = true,
            partialFilter = "{'importId': {'$exists': true}}"),
    @CompoundIndex(name = "user_client", def = "{'userId': 1, 'clientId': 1}", unique = true,
            partialFilter = "{'clientId': {'$exists': true}}"),
    @CompoundIndex(name = "user_updated_id", def = "{'userId': 1, 'updatedAt': 1, '_id': 1}")
})
public class Poem {

    @Id
    private String id;

    private String userId;

    private String title;

    private String body;

    private String language;

    private PoemStatus status;

    /** Null for pieces saved before kinds existed: a poem. */
    private PoemKind kind;

    private List<String> tags;

    private int wordCount;

    private int lineCount;

    @Version
    private Long revision;

    @CreatedDate
    private Instant createdAt;

    @LastModifiedDate
    private Instant updatedAt;

    private Instant deletedAt;

    private Instant writtenAt;

    private String importSource;

    private String importId;

    private String clientId;

    /** Kept away from the companion: never searched, read or sent to the AI provider (ADR 0005 §7). */
    private boolean aiExcluded;

    protected Poem() {
        // for persistence
    }

    public Poem(String userId, PoemContent content, Instant writtenAt) {
        this.userId = userId;
        this.writtenAt = writtenAt;
        apply(content);
    }

    public static Poem imported(String userId, PoemContent content, Instant writtenAt,
                                String importSource, String importId) {
        Poem poem = new Poem(userId, content, writtenAt);
        poem.importSource = importSource;
        poem.importId = importId;
        return poem;
    }

    public void apply(PoemContent content) {
        this.title = content.title();
        this.body = content.body();
        this.language = content.language();
        this.status = content.status();
        this.tags = content.tags();
        if (content.aiExcluded() != null) {
            this.aiExcluded = content.aiExcluded();
        }
        if (content.kind() != null) {
            this.kind = content.kind();
        }
        measure();
    }

    /** Replaces only the text, e.g. when restoring a saved version. */
    public void replaceText(String title, String body) {
        this.title = title;
        this.body = body;
        measure();
    }

    public boolean hasSameText(String otherTitle, String otherBody) {
        return title.equals(otherTitle) && body.equals(otherBody);
    }

    public boolean isEmpty() {
        return title.isEmpty() && body.isBlank();
    }

    public void moveToTrash(Instant now) {
        this.deletedAt = now;
    }

    public void restoreFromTrash() {
        this.deletedAt = null;
    }

    public boolean isTrashed() {
        return deletedAt != null;
    }

    private void measure() {
        this.wordCount = PoemText.wordCount(body);
        this.lineCount = PoemText.lineCount(body);
    }

    public String getId() {
        return id;
    }

    public String getUserId() {
        return userId;
    }

    public String getTitle() {
        return title;
    }

    public String getBody() {
        return body;
    }

    public String getLanguage() {
        return language;
    }

    public PoemStatus getStatus() {
        return status;
    }

    public PoemKind getKind() {
        return PoemKind.orPoem(kind);
    }

    public List<String> getTags() {
        return tags == null ? List.of() : tags;
    }

    public int getWordCount() {
        return wordCount;
    }

    public int getLineCount() {
        return lineCount;
    }

    public long getRevision() {
        return revision == null ? 0 : revision;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public Instant getDeletedAt() {
        return deletedAt;
    }

    public Instant getWrittenAt() {
        return writtenAt != null ? writtenAt : createdAt;
    }

    public String getImportSource() {
        return importSource;
    }

    public String getImportId() {
        return importId;
    }

    public boolean isAiExcluded() {
        return aiExcluded;
    }

    public String getClientId() {
        return clientId;
    }

    /** Set once, at creation, from an offline client. */
    public Poem withClientId(String clientId) {
        this.clientId = clientId;
        return this;
    }
}
