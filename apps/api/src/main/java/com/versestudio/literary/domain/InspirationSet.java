package com.versestudio.literary.domain;

import java.time.Instant;
import java.util.List;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

/** Six writing prompts drawn from the writer's work (PRD LIT-09); the latest few are kept. */
@Document("inspiration_sets")
@CompoundIndex(name = "latest", def = "{'userId': 1, 'createdAt': -1}")
public record InspirationSet(@Id String id, String userId, List<Prompt> prompts, String model, Instant createdAt) {

    public enum Kind { THEME, FORM, REVISIT, WILDCARD }

    /** @param poemId for REVISIT: the poem to return to (one the companion could see) */
    public record Prompt(Kind kind, String title, String prompt, String poemId) {
    }
}
