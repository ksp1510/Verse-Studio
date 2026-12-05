package com.versestudio.memory.application;

import com.versestudio.ai.application.AiCall;
import com.versestudio.ai.application.AiGateway;
import com.versestudio.ai.application.AiProperties;
import com.versestudio.ai.domain.AiPurpose;
import com.versestudio.common.error.DomainException;
import com.versestudio.memory.domain.PoemEmbedding;
import com.versestudio.memory.infrastructure.PoemEmbeddingRepository;
import com.versestudio.poems.application.PoetryQueryService;
import com.versestudio.poems.application.PoetryQueryService.PoemDetail;
import com.versestudio.poems.domain.PoemDeletedEvent;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;

/**
 * Keeps each writer's poem embeddings in step with their visible poems (ADR 0006 §7, §8):
 * new and changed poems are embedded, and poems kept away, trashed or deleted lose theirs.
 * Holds the vectors in memory per writer for {@link SemanticSearch}, reloaded after a change.
 */
@Service
public class SemanticIndex implements SemanticStatus {

    /** Inputs per embedding request. */
    static final int BATCH = 64;
    /** Characters of one poem sent (the model reads about 8k tokens). */
    static final int MAX_TEXT = 24_000;

    private static final Logger log = LoggerFactory.getLogger(SemanticIndex.class);

    /** What one refresh did. */
    public record Refreshed(int embedded, int removed, int waiting) {
        static final Refreshed NOTHING = new Refreshed(0, 0, 0);
    }

    /** A writer's vectors, unit length, ready for cosine similarity. */
    record Vectors(List<String> poemIds, float[][] vectors) {
    }

    private final PoemEmbeddingRepository embeddings;
    private final PoetryQueryService poems;
    private final AiGateway gateway;
    private final CompanionAccess access;
    private final MongoTemplate mongo;
    private final Clock clock;
    private final Map<String, ReentrantLock> locks = new ConcurrentHashMap<>();
    private final Map<String, Vectors> cache = new ConcurrentHashMap<>();

    public SemanticIndex(PoemEmbeddingRepository embeddings, PoetryQueryService poems, AiGateway gateway,
                         CompanionAccess access, MongoTemplate mongo, Clock clock) {
        this.embeddings = embeddings;
        this.poems = poems;
        this.gateway = gateway;
        this.access = access;
        this.mongo = mongo;
        this.clock = clock;
    }

    /** Meaning search can run for this writer: an OpenAI key is set and their companion is on. */
    public boolean available(String userId) {
        return gateway.embeddingsAvailable() && access.allows(userId);
    }

    /**
     * Brings the writer's index up to date, embedding at most {@code maxPoems} (newest
     * edits first). Skipped when another refresh for the writer is running. Stops quietly
     * when the provider is down or the budget is spent; the next refresh carries on.
     */
    public Refreshed refresh(String userId, int maxPoems) {
        if (!available(userId)) {
            return Refreshed.NOTHING;
        }
        ReentrantLock lock = locks.computeIfAbsent(userId, id -> new ReentrantLock());
        if (!lock.tryLock()) {
            return Refreshed.NOTHING;
        }
        try {
            return update(userId, maxPoems);
        } finally {
            lock.unlock();
        }
    }

    private Refreshed update(String userId, int maxPoems) {
        AiProperties.Embeddings model = gateway.embeddingModel();
        Map<String, Instant> visible = poems.visibleEditTimes(userId);
        Map<String, PoemEmbedding> stored = new HashMap<>();
        for (PoemEmbedding e : storedWithoutVectors(userId)) {
            stored.put(e.poemId(), e);
        }

        List<String> gone = stored.keySet().stream().filter(id -> !visible.containsKey(id)).toList();
        if (!gone.isEmpty()) {
            embeddings.deleteAllById(gone);
            cache.remove(userId);
        }

        List<String> stale = visible.entrySet().stream()
                .filter(e -> !current(stored.get(e.getKey()), e.getValue(), model))
                .sorted(Map.Entry.<String, Instant>comparingByValue(Comparator.nullsFirst(Comparator.naturalOrder()))
                        .reversed())
                .map(Map.Entry::getKey).toList();
        List<PoemDetail> todo = poems.findAll(userId, stale.stream().limit(maxPoems).toList());

        List<PoemDetail> toEmbed = new ArrayList<>();
        Map<String, String> hashes = new HashMap<>();
        Instant now = Instant.now(clock);
        for (PoemDetail poem : todo) {
            String hash = hash(text(poem), model);
            hashes.put(poem.id(), hash);
            PoemEmbedding existing = stored.get(poem.id());
            if (existing != null && hash.equals(existing.contentHash()) && sameModel(existing, model)) {
                // Changed, but not what's embedded (its status, say): no call needed.
                mongo.updateFirst(Query.query(Criteria.where("_id").is(poem.id())),
                        Update.update("sourceUpdatedAt", poem.updatedAt()), PoemEmbedding.class);
            } else {
                toEmbed.add(poem);
            }
        }

        int embedded = 0;
        try {
            for (int from = 0; from < toEmbed.size(); from += BATCH) {
                List<PoemDetail> batch = toEmbed.subList(from, Math.min(from + BATCH, toEmbed.size()));
                List<float[]> vectors = gateway.embed(new AiCall(userId, null, AiPurpose.EMBEDDING_INDEX, null),
                        batch.stream().map(SemanticIndex::text).toList());
                List<PoemEmbedding> saved = new ArrayList<>();
                for (int i = 0; i < batch.size(); i++) {
                    PoemDetail poem = batch.get(i);
                    saved.add(new PoemEmbedding(poem.id(), userId, model.model(), model.dimensions(),
                            hashes.get(poem.id()), poem.updatedAt(), unit(vectors.get(i)), now));
                }
                embeddings.saveAll(saved);
                embedded += saved.size();
                cache.remove(userId);
            }
        } catch (DomainException ex) { // budget spent, switched off, or the provider failed (AiUnavailableException)
            log.debug("Meaning search index paused for now: {}", ex.getMessage());
        }
        return new Refreshed(embedded, gone.size(), stale.size() - (todo.size() - toEmbed.size()) - embedded);
    }

    @Override
    public IndexStatus status(String userId) {
        AiProperties.Embeddings model = gateway.embeddingModel();
        Map<String, Instant> visible = poems.visibleEditTimes(userId);
        long searchable = 0;
        long waiting = visible.size();
        for (PoemEmbedding e : storedWithoutVectors(userId)) {
            if (visible.containsKey(e.poemId()) && sameModel(e, model)) {
                searchable++;
                if (current(e, visible.get(e.poemId()), model)) {
                    waiting--;
                }
            }
        }
        return new IndexStatus(available(userId), searchable, waiting, model.model());
    }

    /** The writer's vectors of the current model; loaded once and kept until the index changes. */
    Vectors vectors(String userId) {
        return cache.computeIfAbsent(userId, id -> {
            AiProperties.Embeddings model = gateway.embeddingModel();
            List<PoemEmbedding> all = embeddings.findByUserId(id).stream().filter(e -> sameModel(e, model)).toList();
            return new Vectors(all.stream().map(PoemEmbedding::poemId).toList(),
                    all.stream().map(PoemEmbedding::vector).toArray(float[][]::new));
        });
    }

    @EventListener
    void onPoemDeleted(PoemDeletedEvent event) {
        embeddings.deleteById(event.poemId());
        cache.remove(event.userId());
    }

    @EventListener
    void onForgotEverything(MemoryService.ForgotEverything event) {
        embeddings.deleteByUserId(event.userId());
        cache.remove(event.userId());
    }

    private List<PoemEmbedding> storedWithoutVectors(String userId) {
        Query query = Query.query(Criteria.where("userId").is(userId));
        query.fields().exclude("vector");
        return mongo.find(query, PoemEmbedding.class);
    }

    private static boolean current(PoemEmbedding stored, Instant editedAt, AiProperties.Embeddings model) {
        return stored != null && sameModel(stored, model) && stored.sourceUpdatedAt() != null
                && stored.sourceUpdatedAt().equals(editedAt);
    }

    private static boolean sameModel(PoemEmbedding stored, AiProperties.Embeddings model) {
        return model.model().equals(stored.model()) && stored.dimensions() == model.dimensions();
    }

    /** What is embedded for a poem: title, tags and lines. */
    static String text(PoemDetail poem) {
        StringBuilder text = new StringBuilder(poem.title() == null || poem.title().isBlank()
                ? "(untitled)" : poem.title().strip());
        if (poem.tags() != null && !poem.tags().isEmpty()) {
            text.append("\nTags: ").append(String.join(", ", poem.tags()));
        }
        text.append("\n\n").append(poem.body() == null ? "" : poem.body().strip());
        return text.length() <= MAX_TEXT ? text.toString() : text.substring(0, MAX_TEXT);
    }

    static String hash(String text, AiProperties.Embeddings model) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            digest.update((model.model() + "|" + model.dimensions() + "|").getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest.digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    /** Scaled to length 1, so cosine similarity is a dot product. */
    static float[] unit(float[] vector) {
        double sum = 0;
        for (float v : vector) {
            sum += v * v;
        }
        double length = Math.sqrt(sum);
        float[] unit = new float[vector.length];
        if (length == 0) {
            return unit;
        }
        for (int i = 0; i < vector.length; i++) {
            unit[i] = (float) (vector[i] / length);
        }
        return unit;
    }
}
