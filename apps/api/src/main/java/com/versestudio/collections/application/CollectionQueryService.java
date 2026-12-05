package com.versestudio.collections.application;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Read-only access to collections for the companion (TDD §3.3, ADR 0005 §5). Poems are
 * given by id only; the companion looks their titles up through {@code PoetryQueryService},
 * which leaves out poems kept away from it.
 */
public interface CollectionQueryService {

    record CollectionBrief(String id, String title, String description, int poemCount, Instant updatedAt) {
    }

    record SectionView(String title, List<String> poemIds) {
    }

    record CollectionView(String id, String title, String description, List<SectionView> sections,
                          Instant updatedAt) {
    }

    /** Most recently edited first. */
    List<CollectionBrief> list(String userId, int limit);

    Optional<CollectionView> find(String userId, String collectionId);
}
