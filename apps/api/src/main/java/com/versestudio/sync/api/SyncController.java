package com.versestudio.sync.api;

import com.versestudio.auth.application.VerseUserPrincipal;
import com.versestudio.collections.domain.Collection;
import com.versestudio.common.api.ApiResponse;
import com.versestudio.poems.api.PoemDtos.PoemResponse;
import com.versestudio.sync.application.SyncCursor;
import com.versestudio.sync.application.SyncService;
import com.versestudio.sync.domain.Deletion;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The change feed for offline clients (ADR 0004). See docs/api-conventions.md. */
@RestController
@RequestMapping("/api/v1/sync")
public class SyncController {

    private final SyncService service;

    public SyncController(SyncService service) {
        this.service = service;
    }

    public record SyncSection(String id, String title, List<String> poemIds) {
    }

    /** A collection's structure; the poems themselves come in {@code poems}. */
    public record SyncCollection(String id, String title, String description, List<SyncSection> sections,
                                 long revision, Instant createdAt, Instant updatedAt, String clientId) {

        static SyncCollection from(Collection collection) {
            return new SyncCollection(collection.getId(), collection.getTitle(), collection.getDescription(),
                    collection.getSections().stream()
                            .map(section -> new SyncSection(section.id(), section.title(), section.poemIds()))
                            .toList(),
                    collection.getRevision(), collection.getCreatedAt(), collection.getUpdatedAt(),
                    collection.getClientId());
        }
    }

    public record SyncDeletion(Deletion.Kind kind, String id, Instant deletedAt) {
    }

    public record ChangesResponse(List<PoemResponse> poems, List<SyncCollection> collections,
                                  List<SyncDeletion> deletions, String cursor, boolean hasMore) {
    }

    @GetMapping("/changes")
    public ApiResponse<ChangesResponse> changes(@AuthenticationPrincipal VerseUserPrincipal owner,
                                                @RequestParam(required = false) @Size(max = 400) String since,
                                                @RequestParam(defaultValue = "200") @Min(1) @Max(500) int limit) {
        var changes = service.changes(owner.id(), SyncCursor.decode(since), limit);
        return ApiResponse.ok(new ChangesResponse(
                changes.poems().stream().map(PoemResponse::from).toList(),
                changes.collections().stream().map(SyncCollection::from).toList(),
                changes.deletions().stream()
                        .map(deletion -> new SyncDeletion(deletion.kind(), deletion.itemId(), deletion.deletedAt()))
                        .toList(),
                changes.cursor().encode(),
                changes.hasMore()));
    }
}
