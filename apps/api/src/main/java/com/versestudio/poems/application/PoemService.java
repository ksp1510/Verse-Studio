package com.versestudio.poems.application;

import com.versestudio.common.audit.AuditLogService;
import com.versestudio.common.error.ResourceNotFoundException;
import com.versestudio.common.error.RevisionConflictException;
import com.versestudio.poems.domain.Poem;
import com.versestudio.poems.domain.PoemContent;
import com.versestudio.poems.domain.PoemDeletedEvent;
import com.versestudio.poems.domain.PoemVersion;
import com.versestudio.poems.domain.VersionKind;
import com.versestudio.poems.infrastructure.PoemRepository;
import com.versestudio.poems.infrastructure.PoemSearch;
import com.versestudio.poems.infrastructure.PoemVersionRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

/**
 * Poem lifecycle and version history. Every operation is scoped to the owner's
 * {@code userId}; another user's poem is reported as not found.
 *
 * <p>Version rules:
 * <ul>
 *   <li>Before an edit changes the text, the previous text is saved as an AUTO
 *       version if the newest version is older than {@code autoVersionInterval}.</li>
 *   <li>An edit based on a stale revision is rejected, and its text is kept as a
 *       CONFLICT version so nothing the writer typed is lost.</li>
 *   <li>Restoring a version first saves the current text as BEFORE_RESTORE.</li>
 *   <li>Applying the companion's proposed edit first saves it as BEFORE_COMPANION.</li>
 * </ul>
 */
@Service
public class PoemService {

    private static final String POEM = "Poem";
    private static final String VERSION = "Version";

    private final PoemRepository poems;
    private final PoemVersionRepository versions;
    private final PoemSearch search;
    private final AuditLogService audit;
    private final PoemProperties properties;
    private final Clock clock;
    private final ApplicationEventPublisher events;

    public PoemService(PoemRepository poems, PoemVersionRepository versions, PoemSearch search,
                       AuditLogService audit, PoemProperties properties, Clock clock,
                       ApplicationEventPublisher events) {
        this.poems = poems;
        this.versions = versions;
        this.search = search;
        this.audit = audit;
        this.properties = properties;
        this.clock = clock;
        this.events = events;
    }

    public Poem create(String userId, PoemContent content) {
        return create(userId, content, null, null).poem();
    }

    /** {@code created} is false when {@code clientId} was seen before and the existing poem is returned. */
    public record Created(Poem poem, boolean created) {
    }

    /**
     * Creates a poem. With a {@code clientId} (an offline client's own id) the
     * call is idempotent: repeating it returns the poem made the first time.
     * {@code writtenAt} lets an offline client keep the time the poem was
     * actually started; it can't be in the future.
     */
    public Created create(String userId, PoemContent content, String clientId, Instant writtenAt) {
        if (clientId != null) {
            Optional<Poem> existing = poems.findByUserIdAndClientId(userId, clientId);
            if (existing.isPresent()) {
                return new Created(existing.get(), false);
            }
        }
        Instant now = Instant.now(clock);
        Instant written = writtenAt == null || writtenAt.isAfter(now) ? now : writtenAt;
        Poem poem;
        try {
            poem = poems.save(new Poem(userId, content, written).withClientId(clientId));
        } catch (DuplicateKeyException ex) {
            // The same clientId raced in from a retry.
            return new Created(poems.findByUserIdAndClientId(userId, clientId).orElseThrow(() -> ex), false);
        }
        audit.record(userId, "poem.created", "poem", poem.getId(), Map.of());
        return new Created(poem, true);
    }

    /** Creates a poem from another app's entry, keeping its original date and identity. */
    public Poem importPoem(String userId, PoemContent content, Instant writtenAt, String source, String sourceId) {
        return poems.save(Poem.imported(userId, content, writtenAt, source, sourceId));
    }

    /** Source entry id → poem id, for every poem imported from {@code source}, trashed ones included. */
    public Map<String, String> importedPoemIds(String userId, String source) {
        return poems.findImportedIds(userId, source).stream()
                .collect(java.util.stream.Collectors.toMap(Poem::getImportId, Poem::getId, (a, b) -> a));
    }

    /** The owner's poems with these ids, by id; trashed poems included, unknown ids absent. */
    public Map<String, Poem> findOwned(String userId, java.util.Collection<String> poemIds) {
        if (poemIds.isEmpty()) {
            return Map.of();
        }
        return poems.findByUserIdAndIdIn(userId, poemIds).stream()
                .collect(java.util.stream.Collectors.toMap(Poem::getId, poem -> poem));
    }

    /** Every poem outside the trash, oldest first, for a library export. */
    public List<Poem> allForExport(String userId) {
        List<Poem> all = poems.findByUserIdAndDeletedAtIsNull(userId,
                org.springframework.data.domain.Sort.by("writtenAt", "createdAt"));
        audit.record(userId, "poems.exported", "poem", null, Map.of("count", String.valueOf(all.size())));
        return all;
    }

    /** Includes poems in the trash, so the trash view can open them. */
    public Poem get(String userId, String poemId) {
        return poems.findByIdAndUserId(poemId, userId)
                .orElseThrow(() -> new ResourceNotFoundException(POEM));
    }

    public Page<Poem> list(String userId, PoemSearch.Filter filter, PoemSearch.SortOrder order, int page, int size) {
        return search.find(userId, filter, order, page, size);
    }

    public List<String> tags(String userId) {
        return search.tags(userId);
    }

    public Poem update(String userId, String poemId, PoemContent content, long expectedRevision) {
        Poem poem = active(userId, poemId);
        if (poem.getRevision() != expectedRevision) {
            throw conflict(poem, content, expectedRevision);
        }
        if (!poem.hasSameText(content.title(), content.body())) {
            saveAutoVersionIfDue(poem);
        }
        poem.apply(content);
        try {
            return poems.save(poem);
        } catch (OptimisticLockingFailureException ex) {
            // Another save landed between our read and write.
            throw conflict(active(userId, poemId), content, expectedRevision);
        }
    }

    public void moveToTrash(String userId, String poemId) {
        Poem poem = active(userId, poemId);
        poem.moveToTrash(Instant.now(clock));
        poems.save(poem);
        audit.record(userId, "poem.trashed", "poem", poemId, Map.of());
    }

    public Poem restoreFromTrash(String userId, String poemId) {
        Poem poem = trashed(userId, poemId);
        poem.restoreFromTrash();
        Poem saved = poems.save(poem);
        audit.record(userId, "poem.restored", "poem", poemId, Map.of());
        return saved;
    }

    /** Permanent: only for poems already in the trash. Removes their versions too. */
    public void deletePermanently(String userId, String poemId) {
        Poem poem = trashed(userId, poemId);
        versions.deleteByUserIdAndPoemId(userId, poemId);
        poems.delete(poem);
        audit.record(userId, "poem.deleted", "poem", poemId, Map.of());
        events.publishEvent(new PoemDeletedEvent(userId, poemId));
    }

    public Page<PoemVersion> versions(String userId, String poemId, int page, int size) {
        get(userId, poemId);
        return versions.findByUserIdAndPoemIdOrderByCreatedAtDesc(userId, poemId, PageRequest.of(page, size));
    }

    public PoemVersion version(String userId, String poemId, String versionId) {
        get(userId, poemId);
        return versions.findByIdAndUserIdAndPoemId(versionId, userId, poemId)
                .orElseThrow(() -> new ResourceNotFoundException(VERSION));
    }

    public PoemVersion saveVersion(String userId, String poemId, String label) {
        Poem poem = active(userId, poemId);
        String cleanLabel = label == null || label.isBlank() ? null : label.strip();
        return versions.save(PoemVersion.of(poem, VersionKind.MANUAL, cleanLabel, Instant.now(clock)));
    }

    public Poem restoreVersion(String userId, String poemId, String versionId, long expectedRevision) {
        Poem poem = active(userId, poemId);
        PoemVersion version = versions.findByIdAndUserIdAndPoemId(versionId, userId, poemId)
                .orElseThrow(() -> new ResourceNotFoundException(VERSION));
        if (poem.getRevision() != expectedRevision) {
            throw new RevisionConflictException(POEM, expectedRevision, poem.getRevision());
        }
        return replaceText(poem, version.title(), version.body(), VersionKind.BEFORE_RESTORE, expectedRevision);
    }

    /**
     * Replaces the title and text with an edit the companion proposed and the writer applied
     * (ADR 0007 §4), keeping the current text as a BEFORE_COMPANION version.
     */
    public Poem applyCompanionEdit(String userId, String poemId, String title, String body, long expectedRevision) {
        Poem poem = active(userId, poemId);
        if (poem.getRevision() != expectedRevision) {
            throw new RevisionConflictException(POEM, expectedRevision, poem.getRevision());
        }
        Poem saved = replaceText(poem, title, body, VersionKind.BEFORE_COMPANION, expectedRevision);
        audit.record(userId, "poem.companion_edit_applied", "poem", poemId, Map.of());
        return saved;
    }

    private Poem replaceText(Poem poem, String title, String body, VersionKind before, long expectedRevision) {
        if (poem.hasSameText(title, body)) {
            return poem;
        }
        if (!poem.isEmpty() && !latestVersionHasText(poem)) {
            versions.save(PoemVersion.of(poem, before, null, Instant.now(clock)));
        }
        poem.replaceText(title, body);
        try {
            return poems.save(poem);
        } catch (OptimisticLockingFailureException ex) {
            throw new RevisionConflictException(POEM, expectedRevision, active(poem.getUserId(), poem.getId()).getRevision());
        }
    }

    private void saveAutoVersionIfDue(Poem poem) {
        if (poem.isEmpty()) {
            return;
        }
        Instant now = Instant.now(clock);
        Optional<PoemVersion> latest = versions.findFirstByUserIdAndPoemIdOrderByCreatedAtDesc(
                poem.getUserId(), poem.getId());
        boolean recent = latest.isPresent()
                && latest.get().createdAt().isAfter(now.minus(properties.autoVersionInterval()));
        boolean alreadySaved = latest.isPresent() && latest.get().hasSameText(poem.getTitle(), poem.getBody());
        if (!recent && !alreadySaved) {
            versions.save(PoemVersion.of(poem, VersionKind.AUTO, null, now));
        }
    }

    private boolean latestVersionHasText(Poem poem) {
        return versions.findFirstByUserIdAndPoemIdOrderByCreatedAtDesc(poem.getUserId(), poem.getId())
                .map(latest -> latest.hasSameText(poem.getTitle(), poem.getBody()))
                .orElse(false);
    }

    /** Keeps the rejected edit as a CONFLICT version, then reports the conflict. */
    private RevisionConflictException conflict(Poem current, PoemContent rejected, long expectedRevision) {
        if (!current.hasSameText(rejected.title(), rejected.body())) {
            versions.save(new PoemVersion(null, current.getUserId(), current.getId(), expectedRevision,
                    rejected.title(), rejected.body(), VersionKind.CONFLICT, null, Instant.now(clock)));
        }
        return new RevisionConflictException(POEM, expectedRevision, current.getRevision());
    }

    private Poem active(String userId, String poemId) {
        return poems.findByIdAndUserId(poemId, userId)
                .filter(poem -> !poem.isTrashed())
                .orElseThrow(() -> new ResourceNotFoundException(POEM));
    }

    private Poem trashed(String userId, String poemId) {
        return poems.findByIdAndUserId(poemId, userId)
                .filter(Poem::isTrashed)
                .orElseThrow(() -> new ResourceNotFoundException("Poem in trash"));
    }
}
