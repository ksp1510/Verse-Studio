package com.versestudio.collections.api;

import com.versestudio.auth.application.VerseUserPrincipal;
import com.versestudio.collections.api.CollectionDtos.CollectionRef;
import com.versestudio.collections.api.CollectionDtos.CollectionResponse;
import com.versestudio.collections.api.CollectionDtos.CollectionSummary;
import com.versestudio.collections.api.CollectionDtos.CreateCollectionRequest;
import com.versestudio.collections.api.CollectionDtos.ManuscriptResponse;
import com.versestudio.collections.api.CollectionDtos.UpdateCollectionRequest;
import com.versestudio.collections.application.CollectionService;
import com.versestudio.collections.application.CollectionService.Loaded;
import com.versestudio.collections.application.ManuscriptExporter;
import com.versestudio.common.api.ApiResponse;
import com.versestudio.common.api.PageResponse;
import com.versestudio.common.web.FileDownloads;
import com.versestudio.poems.application.PoemExporter;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Collections of poems. See docs/api-conventions.md for the endpoint table. */
@RestController
public class CollectionController {

    private static final String BASE = "/api/v1/collections";

    private final CollectionService service;

    public CollectionController(CollectionService service) {
        this.service = service;
    }

    /** 201 for a new collection; 200 when {@code clientId} was seen before (a retried offline create). */
    @PostMapping(BASE)
    public ResponseEntity<ApiResponse<CollectionResponse>> create(@AuthenticationPrincipal VerseUserPrincipal owner,
                                                                  @Valid @RequestBody CreateCollectionRequest body) {
        var result = service.create(owner.id(), body.title(), body.description(), body.clientId());
        return ResponseEntity.status(result.created() ? HttpStatus.CREATED : HttpStatus.OK)
                .body(ApiResponse.ok(CollectionResponse.from(service.get(owner.id(), result.collection().getId()))));
    }

    @GetMapping(BASE)
    public ApiResponse<PageResponse<CollectionSummary>> list(
            @AuthenticationPrincipal VerseUserPrincipal owner,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "50") @Min(1) @Max(100) int size) {
        return ApiResponse.ok(PageResponse.from(service.list(owner.id(), page, size), CollectionSummary::from));
    }

    @GetMapping(BASE + "/{id}")
    public ApiResponse<CollectionResponse> get(@AuthenticationPrincipal VerseUserPrincipal owner,
                                               @PathVariable String id) {
        return ApiResponse.ok(CollectionResponse.from(service.get(owner.id(), id)));
    }

    /** Saves title, description and the whole structure (sections and poem order). */
    @PutMapping(BASE + "/{id}")
    public ApiResponse<CollectionResponse> update(@AuthenticationPrincipal VerseUserPrincipal owner,
                                                  @PathVariable String id,
                                                  @Valid @RequestBody UpdateCollectionRequest body) {
        return ApiResponse.ok(CollectionResponse.from(service.update(owner.id(), id, body.title(),
                body.description(), body.toSections(), body.expectedRevision())));
    }

    @DeleteMapping(BASE + "/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal VerseUserPrincipal owner, @PathVariable String id) {
        service.delete(owner.id(), id);
    }

    /** Adds a poem at the end of a section (the last one by default); no-op if it's already in. */
    @PutMapping(BASE + "/{id}/poems/{poemId}")
    public ApiResponse<CollectionResponse> addPoem(@AuthenticationPrincipal VerseUserPrincipal owner,
                                                   @PathVariable String id, @PathVariable String poemId,
                                                   @RequestParam(required = false) @Size(max = 64) String sectionId) {
        return ApiResponse.ok(CollectionResponse.from(service.addPoem(owner.id(), id, poemId, sectionId)));
    }

    @DeleteMapping(BASE + "/{id}/poems/{poemId}")
    public ApiResponse<CollectionResponse> removePoem(@AuthenticationPrincipal VerseUserPrincipal owner,
                                                      @PathVariable String id, @PathVariable String poemId) {
        return ApiResponse.ok(CollectionResponse.from(service.removePoem(owner.id(), id, poemId)));
    }

    /** The manuscript with full poem text, for the preview and print view. */
    @GetMapping(BASE + "/{id}/manuscript")
    public ApiResponse<ManuscriptResponse> manuscript(@AuthenticationPrincipal VerseUserPrincipal owner,
                                                      @PathVariable String id) {
        return ApiResponse.ok(ManuscriptResponse.from(service.get(owner.id(), id)));
    }

    /** The manuscript as one file; poems in the trash are left out. */
    @GetMapping(BASE + "/{id}/export")
    public ResponseEntity<byte[]> export(@AuthenticationPrincipal VerseUserPrincipal owner, @PathVariable String id,
                                         @RequestParam(defaultValue = "md") @Pattern(regexp = "txt|md") String format) {
        PoemExporter.Format fileFormat = PoemExporter.Format.valueOf(format.toUpperCase(Locale.ROOT));
        Loaded loaded = service.get(owner.id(), id);
        byte[] body = ManuscriptExporter.render(loaded.collection(), loaded.poems(), fileFormat)
                .getBytes(StandardCharsets.UTF_8);
        return FileDownloads.attachment(body, fileFormat.mediaType + ";charset=UTF-8",
                ManuscriptExporter.fileName(loaded.collection(), fileFormat));
    }

    /** The collections a poem is in, for the editor. */
    @GetMapping("/api/v1/poems/{poemId}/collections")
    public ApiResponse<List<CollectionRef>> containing(@AuthenticationPrincipal VerseUserPrincipal owner,
                                                       @PathVariable String poemId) {
        return ApiResponse.ok(service.containing(owner.id(), poemId).stream().map(CollectionRef::from).toList());
    }
}
