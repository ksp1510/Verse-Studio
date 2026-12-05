package com.versestudio.insights.application;

import com.versestudio.poems.domain.PoemStatus;
import com.versestudio.publishing.domain.Post;
import java.time.Instant;
import java.util.List;

/** What insights are computed from (ADR 0010 §2): the writer's work outside the trash, without poem text. */
public record Library(List<PoemFact> poems, List<Instant> versionTimes, List<CollectionFact> collections,
                      List<Post> posts) {

    public record PoemFact(String id, String title, PoemStatus status, String language, List<String> tags,
                           int words, Instant writtenAt, Instant updatedAt, boolean aiExcluded) {
    }

    public record CollectionFact(String id, String title, List<String> poemIds, Instant createdAt) {
    }
}
