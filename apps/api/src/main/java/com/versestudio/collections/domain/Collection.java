package com.versestudio.collections.domain;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.annotation.Version;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.CompoundIndexes;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * A collection of poems, such as a chapbook or manuscript (TDD §6 collections).
 * Poems are referenced by id, in order, inside sections. A poem appears at most
 * once per collection but may be in many collections. {@code revision} is the
 * optimistic-concurrency token, as for poems.
 */
@Document("collections")
@CompoundIndexes({
    @CompoundIndex(name = "user_updated", def = "{'userId': 1, 'updatedAt': -1}"),
    @CompoundIndex(name = "user_poems", def = "{'userId': 1, 'sections.poemIds': 1}"),
    @CompoundIndex(name = "user_client", def = "{'userId': 1, 'clientId': 1}", unique = true,
            partialFilter = "{'clientId': {'$exists': true}}"),
    @CompoundIndex(name = "user_updated_id", def = "{'userId': 1, 'updatedAt': 1, '_id': 1}")
})
public class Collection {

    /** A titled (or untitled) group of poems in reading order. */
    public record Section(String id, String title, List<String> poemIds) {

        public Section {
            title = title == null ? "" : title.strip();
            poemIds = poemIds == null ? List.of() : List.copyOf(poemIds);
        }
    }

    @Id
    private String id;

    private String userId;

    private String title;

    private String description;

    private List<Section> sections;

    /** An offline client's own id, set at creation (ADR 0004). */
    private String clientId;

    @Version
    private Long revision;

    @CreatedDate
    private Instant createdAt;

    @LastModifiedDate
    private Instant updatedAt;

    protected Collection() {
        // for persistence
    }

    public Collection(String userId, String title, String description, List<Section> sections) {
        this.userId = userId;
        update(title, description, sections);
    }

    public void update(String title, String description, List<Section> sections) {
        this.title = title == null ? "" : title.strip();
        this.description = description == null ? "" : description.strip();
        this.sections = List.copyOf(sections);
    }

    /** Every poem id in reading order. */
    public List<String> poemIds() {
        return getSections().stream().flatMap(section -> section.poemIds().stream()).toList();
    }

    public boolean contains(String poemId) {
        return poemIds().contains(poemId);
    }

    /** Drops poems that no longer exist; true if anything changed. */
    public boolean removePoems(java.util.Set<String> poemIds) {
        List<Section> kept = getSections().stream()
                .map(section -> new Section(section.id(), section.title(),
                        section.poemIds().stream().filter(id -> !poemIds.contains(id)).toList()))
                .toList();
        boolean changed = !Objects.equals(kept, sections);
        sections = kept;
        return changed;
    }

    public String getId() {
        return id;
    }

    public String getClientId() {
        return clientId;
    }

    public Collection withClientId(String clientId) {
        this.clientId = clientId;
        return this;
    }

    public String getUserId() {
        return userId;
    }

    public String getTitle() {
        return title;
    }

    public String getDescription() {
        return description == null ? "" : description;
    }

    public List<Section> getSections() {
        return sections == null ? List.of() : sections;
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
}
