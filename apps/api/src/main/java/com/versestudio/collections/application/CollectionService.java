package com.versestudio.collections.application;

import com.versestudio.collections.domain.Collection;
import com.versestudio.collections.domain.Collection.Section;
import com.versestudio.collections.infrastructure.CollectionRepository;
import com.versestudio.common.audit.AuditLogService;
import com.versestudio.common.error.DomainException;
import com.versestudio.common.error.ErrorCode;
import com.versestudio.common.error.ResourceNotFoundException;
import com.versestudio.common.error.RevisionConflictException;
import com.versestudio.poems.application.PoemService;
import com.versestudio.poems.domain.Poem;
import com.versestudio.poems.domain.PoemDeletedEvent;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import com.versestudio.collections.domain.CollectionDeletedEvent;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

/**
 * Collections of poems, scoped to the owner. The structure (sections and poem
 * order) is saved whole with {@code expectedRevision}; adding or removing a
 * single poem needs no revision because it can't overwrite anything.
 */
@Service
public class CollectionService {

    static final int MAX_SECTIONS = 200;
    static final int MAX_POEMS = 2_000;
    private static final String COLLECTION = "Collection";

    private final CollectionRepository collections;
    private final PoemService poems;
    private final AuditLogService audit;
    private final ApplicationEventPublisher events;

    public CollectionService(CollectionRepository collections, PoemService poems, AuditLogService audit,
                             ApplicationEventPublisher events) {
        this.collections = collections;
        this.poems = poems;
        this.audit = audit;
        this.events = events;
    }

    /** A collection with its poems loaded; poems deleted meanwhile are left out. */
    public record Loaded(Collection collection, Map<String, Poem> poems) {
    }

    public record Created(Collection collection, boolean created) {
    }

    /** With a {@code clientId}, repeating the call returns the collection made the first time. */
    public Created create(String userId, String title, String description, String clientId) {
        if (clientId != null) {
            var existing = collections.findByUserIdAndClientId(userId, clientId);
            if (existing.isPresent()) {
                return new Created(existing.get(), false);
            }
        }
        Collection collection;
        try {
            collection = collections.save(new Collection(userId, title, description,
                    List.of(new Section(newSectionId(), "", List.of()))).withClientId(clientId));
        } catch (DuplicateKeyException ex) {
            return new Created(collections.findByUserIdAndClientId(userId, clientId).orElseThrow(() -> ex), false);
        }
        audit.record(userId, "collection.created", "collection", collection.getId(), Map.of());
        return new Created(collection, true);
    }

    public Page<Collection> list(String userId, int page, int size) {
        return collections.findByUserIdOrderByUpdatedAtDesc(userId, PageRequest.of(page, size));
    }

    public Loaded get(String userId, String collectionId) {
        return load(owned(userId, collectionId));
    }

    public List<Collection> containing(String userId, String poemId) {
        return collections.findByUserIdAndSectionsPoemIdsOrderByTitleAsc(userId, poemId);
    }

    public Loaded update(String userId, String collectionId, String title, String description,
                         List<Section> sections, long expectedRevision) {
        Collection collection = owned(userId, collectionId);
        if (collection.getRevision() != expectedRevision) {
            throw new RevisionConflictException(COLLECTION, expectedRevision, collection.getRevision());
        }
        collection.update(title, description, validate(userId, sections));
        try {
            return load(collections.save(collection));
        } catch (OptimisticLockingFailureException ex) {
            throw new RevisionConflictException(COLLECTION, expectedRevision,
                    owned(userId, collectionId).getRevision());
        }
    }

    /** Appends the poem to a section (the last one by default). Already there: unchanged. */
    public Loaded addPoem(String userId, String collectionId, String poemId, String sectionId) {
        return retryOnConflict(() -> {
            Collection collection = owned(userId, collectionId);
            if (collection.contains(poemId)) {
                return load(collection);
            }
            poems.get(userId, poemId); // must exist and belong to the owner
            List<Section> sections = new ArrayList<>(collection.getSections());
            if (sections.isEmpty()) {
                sections.add(new Section(newSectionId(), "", List.of()));
            }
            int target = sections.size() - 1;
            if (sectionId != null) {
                target = indexOf(sections, sectionId);
            }
            Section section = sections.get(target);
            List<String> ids = new ArrayList<>(section.poemIds());
            ids.add(poemId);
            sections.set(target, new Section(section.id(), section.title(), ids));
            collection.update(collection.getTitle(), collection.getDescription(), validate(userId, sections));
            return load(collections.save(collection));
        });
    }

    public Loaded removePoem(String userId, String collectionId, String poemId) {
        return retryOnConflict(() -> {
            Collection collection = owned(userId, collectionId);
            if (collection.removePoems(Set.of(poemId))) {
                collection = collections.save(collection);
            }
            return load(collection);
        });
    }

    public void delete(String userId, String collectionId) {
        collections.delete(owned(userId, collectionId));
        audit.record(userId, "collection.deleted", "collection", collectionId, Map.of());
        events.publishEvent(new CollectionDeletedEvent(userId, collectionId));
    }

    @EventListener
    void onPoemDeleted(PoemDeletedEvent event) {
        for (Collection collection : containing(event.userId(), event.poemId())) {
            if (collection.removePoems(Set.of(event.poemId()))) {
                collections.save(collection);
            }
        }
    }

    /** Fills in missing section ids and checks ids, limits and that every poem is the owner's. */
    private List<Section> validate(String userId, List<Section> sections) {
        if (sections.size() > MAX_SECTIONS) {
            throw invalid("A collection can have at most " + MAX_SECTIONS + " sections.");
        }
        Set<String> sectionIds = new HashSet<>();
        Set<String> poemIds = new HashSet<>();
        List<Section> result = new ArrayList<>(sections.size());
        for (Section section : sections) {
            String id = section.id() == null || section.id().isBlank() ? newSectionId() : section.id().strip();
            if (!sectionIds.add(id)) {
                throw invalid("Two sections have the same id.");
            }
            for (String poemId : section.poemIds()) {
                if (!poemIds.add(poemId)) {
                    throw invalid("A poem can appear only once in a collection.");
                }
            }
            result.add(new Section(id, section.title(), section.poemIds()));
        }
        if (poemIds.size() > MAX_POEMS) {
            throw invalid("A collection can have at most " + MAX_POEMS + " poems.");
        }
        Map<String, Poem> found = poems.findOwned(userId, poemIds);
        if (found.size() != poemIds.size()) {
            throw invalid("Some poems in this collection no longer exist. Reload and try again.");
        }
        return result;
    }

    private Loaded load(Collection collection) {
        return new Loaded(collection, poems.findOwned(collection.getUserId(), collection.poemIds()));
    }

    private Collection owned(String userId, String collectionId) {
        return collections.findByIdAndUserId(collectionId, userId)
                .orElseThrow(() -> new ResourceNotFoundException(COLLECTION));
    }

    private static int indexOf(List<Section> sections, String sectionId) {
        for (int i = 0; i < sections.size(); i++) {
            if (sections.get(i).id().equals(sectionId)) {
                return i;
            }
        }
        throw new ResourceNotFoundException("Section");
    }

    private static Loaded retryOnConflict(java.util.function.Supplier<Loaded> change) {
        for (int attempt = 1; ; attempt++) {
            try {
                return change.get();
            } catch (OptimisticLockingFailureException ex) {
                if (attempt == 3) {
                    throw ex;
                }
            }
        }
    }

    private static String newSectionId() {
        return UUID.randomUUID().toString();
    }

    private static DomainException invalid(String message) {
        return new DomainException(ErrorCode.VALIDATION_FAILED, message);
    }
}
