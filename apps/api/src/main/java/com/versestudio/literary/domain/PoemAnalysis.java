package com.versestudio.literary.domain;

import java.time.Instant;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * The kept analysis of a poem (ADR 0007 §3), one per poem.
 *
 * @param contentHash SHA-256 of the title and text analysed: a different hash means the poem changed since
 */
@Document("poem_analyses")
public record PoemAnalysis(@Id String poemId, @Indexed String userId, String contentHash, String model,
                           Analysis analysis, Instant createdAt) {
}
