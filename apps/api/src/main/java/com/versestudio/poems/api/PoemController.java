package com.versestudio.poems.api;

import com.versestudio.auth.application.VerseUserPrincipal;
import com.versestudio.common.api.ApiResponse;
import com.versestudio.common.api.PageResponse;
import com.versestudio.poems.api.PoemDtos.CreatePoemRequest;
import com.versestudio.poems.api.PoemDtos.PoemResponse;
import com.versestudio.poems.api.PoemDtos.PoemSummary;
import com.versestudio.poems.api.PoemDtos.RestoreVersionRequest;
import com.versestudio.poems.api.PoemDtos.SaveVersionRequest;
import com.versestudio.poems.api.PoemDtos.UpdatePoemRequest;
import com.versestudio.poems.api.PoemDtos.VersionResponse;
import com.versestudio.poems.api.PoemDtos.VersionSummary;
import com.versestudio.poems.application.PoemService;
import com.versestudio.poems.domain.PoemStatus;
import com.versestudio.poems.infrastructure.PoemSearch;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Locale;
import com.versestudio.poems.application.PoemExporter;
import com.versestudio.poems.domain.Poem;
import com.versestudio.common.error.DomainException;
import com.versestudio.common.error.ErrorCode;
import java.nio.charset.StandardCharsets;
import java.time.DateTimeException;
import java.time.ZoneId;
import java.time.ZoneOffset;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Poems and their version history. See docs/api-conventions.md for the endpoint table. */
@RestController
@RequestMapping("/api/v1/poems")
public class PoemController {

    private final PoemService service;

    public PoemController(PoemService service) {
        this.service = service;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<PoemResponse> create(@AuthenticationPrincipal VerseUserPrincipal owner,
                                            @Valid @RequestBody CreatePoemRequest body) {
        return ApiResponse.ok(PoemResponse.from(service.create(owner.id(), body.toContent())));
    }

    @GetMapping
    public ApiResponse<PageResponse<PoemSummary>> list(
            @AuthenticationPrincipal VerseUserPrincipal owner,
            @RequestParam(required = false) @Size(max = 200) String q,
            @RequestParam(required = false) PoemStatus status,
            @RequestParam(required = false) @Size(max = 40) String tag,
            @RequestParam(required = false) @Pattern(regexp = PoemDtos.LANGUAGE) String language,
            @RequestParam(defaultValue = "false") boolean trashed,
            @RequestParam(defaultValue = "updated") @Pattern(regexp = "updated|written|title") String sort,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        var filter = new PoemSearch.Filter(q, status, tag, language, trashed);
        var order = PoemSearch.SortOrder.valueOf(sort.toUpperCase(Locale.ROOT));
        return ApiResponse.ok(PageResponse.from(service.list(owner.id(), filter, order, page, size), PoemSummary::from));
    }

    /** The whole library (outside the trash) as a zip with one file per poem. */
    @GetMapping("/export")
    public ResponseEntity<byte[]> exportLibrary(@AuthenticationPrincipal VerseUserPrincipal owner,
                                                @RequestParam(defaultValue = "md") @Pattern(regexp = "txt|md") String format,
                                                @RequestParam(required = false) String tz) {
        PoemExporter.Format fileFormat = PoemExporter.Format.valueOf(format.toUpperCase(Locale.ROOT));
        byte[] zip = PoemExporter.zip(service.allForExport(owner.id()), fileFormat, zone(tz));
        return download(zip, "application/zip", "verse-studio-poems-" + fileFormat.extension + ".zip");
    }

    @GetMapping("/{id}/export")
    public ResponseEntity<byte[]> export(@AuthenticationPrincipal VerseUserPrincipal owner, @PathVariable String id,
                                         @RequestParam(defaultValue = "md") @Pattern(regexp = "txt|md") String format,
                                         @RequestParam(required = false) String tz) {
        PoemExporter.Format fileFormat = PoemExporter.Format.valueOf(format.toUpperCase(Locale.ROOT));
        Poem poem = service.get(owner.id(), id);
        byte[] body = PoemExporter.render(poem, fileFormat, zone(tz)).getBytes(StandardCharsets.UTF_8);
        return download(body, fileFormat.mediaType + ";charset=UTF-8", PoemExporter.fileName(poem, fileFormat));
    }

    /** The browser's IANA time zone (e.g. Asia/Kolkata), so dates match what the writer sees; else UTC. */
    private static ZoneId zone(String tz) {
        if (tz == null || tz.isBlank()) {
            return ZoneOffset.UTC;
        }
        try {
            return ZoneId.of(tz.strip());
        } catch (DateTimeException ex) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "Unknown time zone.");
        }
    }

    /** Files are the one response that isn't the JSON envelope (errors still are). */
    private static ResponseEntity<byte[]> download(byte[] body, String mediaType, String fileName) {
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(mediaType))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(fileName, StandardCharsets.UTF_8).build().toString())
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(body);
    }

    @GetMapping("/tags")
    public ApiResponse<List<String>> tags(@AuthenticationPrincipal VerseUserPrincipal owner) {
        return ApiResponse.ok(service.tags(owner.id()));
    }

    @GetMapping("/{id}")
    public ApiResponse<PoemResponse> get(@AuthenticationPrincipal VerseUserPrincipal owner, @PathVariable String id) {
        return ApiResponse.ok(PoemResponse.from(service.get(owner.id(), id)));
    }

    @PutMapping("/{id}")
    public ApiResponse<PoemResponse> update(@AuthenticationPrincipal VerseUserPrincipal owner, @PathVariable String id,
                                            @Valid @RequestBody UpdatePoemRequest body) {
        return ApiResponse.ok(PoemResponse.from(
                service.update(owner.id(), id, body.toContent(), body.expectedRevision())));
    }

    /** Moves the poem to the trash, or with {@code permanent=true} deletes a poem already there. */
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal VerseUserPrincipal owner, @PathVariable String id,
                       @RequestParam(defaultValue = "false") boolean permanent) {
        if (permanent) {
            service.deletePermanently(owner.id(), id);
        } else {
            service.moveToTrash(owner.id(), id);
        }
    }

    @PostMapping("/{id}/restore")
    public ApiResponse<PoemResponse> restore(@AuthenticationPrincipal VerseUserPrincipal owner, @PathVariable String id) {
        return ApiResponse.ok(PoemResponse.from(service.restoreFromTrash(owner.id(), id)));
    }

    @GetMapping("/{id}/versions")
    public ApiResponse<PageResponse<VersionSummary>> versions(
            @AuthenticationPrincipal VerseUserPrincipal owner, @PathVariable String id,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "50") @Min(1) @Max(100) int size) {
        return ApiResponse.ok(PageResponse.from(service.versions(owner.id(), id, page, size), VersionSummary::from));
    }

    @PostMapping("/{id}/versions")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<VersionResponse> saveVersion(@AuthenticationPrincipal VerseUserPrincipal owner,
                                                    @PathVariable String id,
                                                    @Valid @RequestBody(required = false) SaveVersionRequest body) {
        String label = body == null ? null : body.label();
        return ApiResponse.ok(VersionResponse.from(service.saveVersion(owner.id(), id, label)));
    }

    @GetMapping("/{id}/versions/{versionId}")
    public ApiResponse<VersionResponse> version(@AuthenticationPrincipal VerseUserPrincipal owner,
                                                @PathVariable String id, @PathVariable String versionId) {
        return ApiResponse.ok(VersionResponse.from(service.version(owner.id(), id, versionId)));
    }

    @PostMapping("/{id}/versions/{versionId}/restore")
    public ApiResponse<PoemResponse> restoreVersion(@AuthenticationPrincipal VerseUserPrincipal owner,
                                                    @PathVariable String id, @PathVariable String versionId,
                                                    @Valid @RequestBody RestoreVersionRequest body) {
        return ApiResponse.ok(PoemResponse.from(
                service.restoreVersion(owner.id(), id, versionId, body.expectedRevision())));
    }
}
