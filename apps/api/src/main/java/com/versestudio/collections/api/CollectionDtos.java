package com.versestudio.collections.api;

import com.versestudio.collections.application.CollectionService.Loaded;
import com.versestudio.collections.application.ManuscriptExporter;
import com.versestudio.collections.domain.Collection;
import com.versestudio.collections.domain.Collection.Section;
import com.versestudio.poems.api.PoemDtos.PoemSummary;
import jakarta.validation.Valid;
import com.versestudio.poems.api.PoemDtos;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.Objects;

public final class CollectionDtos {

    private CollectionDtos() {
    }

    public record CreateCollectionRequest(
            @NotNull @Size(max = 200) String title,
            @Size(max = 2_000) String description,
            @Pattern(regexp = PoemDtos.CLIENT_ID, message = "must be a UUID") String clientId) {
    }

    public record SectionRequest(
            @Size(max = 64) String id,
            @Size(max = 200) String title,
            @NotNull @Size(max = 2_000) List<@NotNull @Size(min = 1, max = 64) String> poemIds) {

        Section toSection() {
            return new Section(id, title, poemIds);
        }
    }

    public record UpdateCollectionRequest(
            @NotNull @Size(max = 200) String title,
            @Size(max = 2_000) String description,
            @NotNull @Size(max = 200) List<@NotNull @Valid SectionRequest> sections,
            @NotNull @PositiveOrZero Long expectedRevision) {

        List<Section> toSections() {
            return sections.stream().map(SectionRequest::toSection).toList();
        }
    }

    /** {@code poems} holds the section's poems in order, including trashed ones (deletedAt set). */
    public record SectionResponse(String id, String title, List<PoemSummary> poems) {
    }

    public record CollectionResponse(
            String id,
            String title,
            String description,
            List<SectionResponse> sections,
            int poemCount,
            long revision,
            Instant createdAt,
            Instant updatedAt,
            String clientId) {

        public static CollectionResponse from(Loaded loaded) {
            Collection collection = loaded.collection();
            List<SectionResponse> sections = collection.getSections().stream()
                    .map(section -> new SectionResponse(section.id(), section.title(),
                            section.poemIds().stream()
                                    .map(loaded.poems()::get)
                                    .filter(Objects::nonNull)
                                    .map(PoemSummary::from)
                                    .toList()))
                    .toList();
            int poemCount = sections.stream().mapToInt(section -> section.poems().size()).sum();
            return new CollectionResponse(collection.getId(), collection.getTitle(), collection.getDescription(),
                    sections, poemCount, collection.getRevision(), collection.getCreatedAt(),
                    collection.getUpdatedAt(), collection.getClientId());
        }
    }

    public record CollectionSummary(
            String id,
            String title,
            String description,
            int sectionCount,
            int poemCount,
            long revision,
            Instant updatedAt) {

        public static CollectionSummary from(Collection collection) {
            return new CollectionSummary(collection.getId(), collection.getTitle(), collection.getDescription(),
                    collection.getSections().size(), collection.poemIds().size(), collection.getRevision(),
                    collection.getUpdatedAt());
        }
    }

    /** A poem as it appears in the manuscript. */
    public record ManuscriptPoem(String id, String title, String body, String language) {
    }

    public record ManuscriptSection(String id, String title, List<ManuscriptPoem> poems) {
    }

    /** The manuscript for preview and print: trashed poems and empty sections left out. */
    public record ManuscriptResponse(String id, String title, String description, List<ManuscriptSection> sections) {

        public static ManuscriptResponse from(Loaded loaded) {
            Collection collection = loaded.collection();
            List<ManuscriptSection> sections = collection.getSections().stream()
                    .map(section -> new ManuscriptSection(section.id(), section.title(),
                            ManuscriptExporter.included(section, loaded.poems()).stream()
                                    .map(poem -> new ManuscriptPoem(poem.getId(), poem.getTitle(), poem.getBody(),
                                            poem.getLanguage()))
                                    .toList()))
                    .filter(section -> !section.poems().isEmpty())
                    .toList();
            return new ManuscriptResponse(collection.getId(), collection.getTitle(), collection.getDescription(),
                    sections);
        }
    }

    /** Where a poem is collected, for the editor. */
    public record CollectionRef(String id, String title) {

        public static CollectionRef from(Collection collection) {
            return new CollectionRef(collection.getId(), collection.getTitle());
        }
    }
}
