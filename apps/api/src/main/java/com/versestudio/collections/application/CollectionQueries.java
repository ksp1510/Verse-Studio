package com.versestudio.collections.application;

import com.versestudio.collections.domain.Collection;
import com.versestudio.collections.infrastructure.CollectionRepository;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

/** {@link CollectionQueryService} over the collections repository. */
@Service
class CollectionQueries implements CollectionQueryService {

    private final CollectionRepository collections;

    CollectionQueries(CollectionRepository collections) {
        this.collections = collections;
    }

    @Override
    public List<CollectionBrief> list(String userId, int limit) {
        return collections.findByUserIdOrderByUpdatedAtDesc(userId, PageRequest.of(0, Math.clamp(limit, 1, 100)))
                .map(c -> new CollectionBrief(c.getId(), c.getTitle(), c.getDescription(), c.poemIds().size(),
                        c.getUpdatedAt()))
                .getContent();
    }

    @Override
    public Optional<CollectionView> find(String userId, String collectionId) {
        return collections.findByIdAndUserId(collectionId, userId).map(CollectionQueries::view);
    }

    private static CollectionView view(Collection collection) {
        return new CollectionView(collection.getId(), collection.getTitle(), collection.getDescription(),
                collection.getSections().stream().map(s -> new SectionView(s.title(), s.poemIds())).toList(),
                collection.getUpdatedAt());
    }
}
