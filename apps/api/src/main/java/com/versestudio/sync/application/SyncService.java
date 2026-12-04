package com.versestudio.sync.application;

import com.versestudio.collections.domain.Collection;
import com.versestudio.collections.domain.CollectionDeletedEvent;
import com.versestudio.common.error.DomainException;
import com.versestudio.common.error.ErrorCode;
import com.versestudio.poems.domain.Poem;
import com.versestudio.poems.domain.PoemDeletedEvent;
import com.versestudio.sync.application.SyncCursor.Position;
import com.versestudio.sync.domain.Deletion;
import com.versestudio.sync.infrastructure.DeletionRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.function.Function;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.event.EventListener;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

/**
 * The change feed (ADR 0004): poems (trashed ones included) and collections
 * changed after the client's cursor, and tombstones for what was deleted for
 * good. Changes from the last {@code verse.sync.settle} (2s) are held back
 * until the next call, so a save still being written can't slip behind the cursor.
 */
@Service
public class SyncService {

    static final Duration RETENTION = Duration.ofDays(Deletion.RETENTION_DAYS);

    private final MongoTemplate mongo;
    private final DeletionRepository deletions;
    private final Clock clock;
    private final Duration settle;

    public SyncService(MongoTemplate mongo, DeletionRepository deletions, Clock clock,
                       @Value("${verse.sync.settle:2s}") Duration settle) {
        this.mongo = mongo;
        this.deletions = deletions;
        this.clock = clock;
        this.settle = settle;
    }

    public record Changes(List<Poem> poems, List<Collection> collections, List<Deletion> deletions,
                          SyncCursor cursor, boolean hasMore) {
    }

    private record Stream<T>(List<T> items, Position next, boolean hasMore) {
    }

    public Changes changes(String userId, SyncCursor since, int limit) {
        Instant now = Instant.now(clock);
        if (since != SyncCursor.START && since.deletions().time().isBefore(now.minus(RETENTION))) {
            throw new DomainException(ErrorCode.SYNC_RESET,
                    "This device has been away too long to catch up. Download everything again.");
        }
        Instant upper = now.minus(settle);
        var poems = stream(Poem.class, userId, "updatedAt", since.poems(), upper, limit,
                poem -> new Position(poem.getUpdatedAt(), poem.getId()));
        var collections = stream(Collection.class, userId, "updatedAt", since.collections(), upper, limit,
                collection -> new Position(collection.getUpdatedAt(), collection.getId()));
        var removed = stream(Deletion.class, userId, "deletedAt", since.deletions(), upper, limit,
                deletion -> new Position(deletion.deletedAt(), deletion.id()));
        return new Changes(poems.items(), collections.items(), removed.items(),
                new SyncCursor(poems.next(), collections.next(), removed.next()),
                poems.hasMore() || collections.hasMore() || removed.hasMore());
    }

    private <T> Stream<T> stream(Class<T> type, String userId, String timeField, Position after, Instant upper,
                                 int limit, Function<T, Position> positionOf) {
        Criteria afterPosition = after.id().isEmpty()
                ? Criteria.where(timeField).gte(after.time())
                : new Criteria().orOperator(
                        Criteria.where(timeField).gt(after.time()),
                        Criteria.where(timeField).is(after.time()).and("_id").gt(after.id()));
        Query query = Query.query(new Criteria().andOperator(
                        Criteria.where("userId").is(userId),
                        afterPosition,
                        Criteria.where(timeField).lte(upper)))
                .with(Sort.by(timeField, "_id"))
                .limit(limit + 1);
        List<T> found = mongo.find(query, type);
        if (found.size() > limit) {
            List<T> page = found.subList(0, limit);
            return new Stream<>(List.copyOf(page), positionOf.apply(page.get(limit - 1)), true);
        }
        // Everything up to `upper` has been sent: start next time just after it.
        Position end = new Position(upper.plusMillis(1), "");
        Position next = end.time().isAfter(after.time()) ? end : after;
        return new Stream<>(found, next, false);
    }

    @EventListener
    void onPoemDeleted(PoemDeletedEvent event) {
        record(event.userId(), Deletion.Kind.POEM, event.poemId());
    }

    @EventListener
    void onCollectionDeleted(CollectionDeletedEvent event) {
        record(event.userId(), Deletion.Kind.COLLECTION, event.collectionId());
    }

    private void record(String userId, Deletion.Kind kind, String itemId) {
        deletions.save(new Deletion(null, userId, kind, itemId, Instant.now(clock)));
    }
}
