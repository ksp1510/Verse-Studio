package com.versestudio.memory.application;

import com.versestudio.ai.application.AiCall;
import com.versestudio.ai.application.AiGateway;
import com.versestudio.ai.domain.AiPurpose;
import com.versestudio.poems.application.PoetryQueryService;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;

/**
 * Finds poems by meaning (ADR 0006 §7, §9): exact cosine similarity over the writer's
 * vectors. Results are poem ids only; callers read them through {@link PoetryQueryService},
 * so a poem kept away or trashed since it was embedded is never returned.
 */
@Service
public class SemanticSearch {

    /** Below this, a poem isn't returned at all. */
    static final double FLOOR = 0.20;
    /** At or above this, a match is "strong". */
    static final double STRONG = 0.40;
    /** Poems embedded on the spot before a search, so one written a moment ago can be found. */
    static final int REFRESH_BEFORE_SEARCH = SemanticIndex.BATCH;

    /** @param score cosine similarity, 1 for the same meaning */
    public record Match(String poemId, double score) {

        public boolean strong() {
            return score >= STRONG;
        }
    }

    private final SemanticIndex index;
    private final AiGateway gateway;
    private final PoetryQueryService poems;

    public SemanticSearch(SemanticIndex index, AiGateway gateway, PoetryQueryService poems) {
        this.index = index;
        this.gateway = gateway;
        this.poems = poems;
    }

    public boolean available(String userId) {
        return index.available(userId);
    }

    /** Poems closest in meaning to {@code text}, best first. */
    public List<Match> about(String userId, String text, int limit) {
        index.refresh(userId, REFRESH_BEFORE_SEARCH);
        float[] query = SemanticIndex.unit(gateway.embed(new AiCall(userId, null, AiPurpose.EMBEDDING_QUERY, null),
                List.of(text)).getFirst());
        return rank(index.vectors(userId), query, null, limit);
    }

    /**
     * Poems closest in meaning to the given visible poem, best first; empty when the poem
     * isn't understood yet. Never includes the poem itself.
     */
    public Optional<List<Match>> similarTo(String userId, String poemId, int limit) {
        if (poems.find(userId, poemId).isEmpty()) {
            return Optional.empty();
        }
        index.refresh(userId, REFRESH_BEFORE_SEARCH);
        SemanticIndex.Vectors vectors = index.vectors(userId);
        int at = vectors.poemIds().indexOf(poemId);
        return at < 0 ? Optional.of(List.of()) : Optional.of(rank(vectors, vectors.vectors()[at], poemId, limit));
    }

    static List<Match> rank(SemanticIndex.Vectors vectors, float[] query, String leaveOut, int limit) {
        List<Match> matches = new ArrayList<>();
        for (int i = 0; i < vectors.poemIds().size(); i++) {
            String id = vectors.poemIds().get(i);
            if (id.equals(leaveOut)) {
                continue;
            }
            double score = dot(vectors.vectors()[i], query);
            if (score >= FLOOR) {
                matches.add(new Match(id, score));
            }
        }
        return matches.stream().sorted(Comparator.comparingDouble(Match::score).reversed()).limit(limit).toList();
    }

    private static double dot(float[] a, float[] b) {
        if (a.length != b.length) {
            return 0;
        }
        double sum = 0;
        for (int i = 0; i < a.length; i++) {
            sum += a[i] * b[i];
        }
        return sum;
    }
}
