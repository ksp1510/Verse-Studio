package com.versestudio.design.api;

import com.versestudio.design.application.BackgroundService;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.multipart.MultipartFile;
import java.io.IOException;
import com.versestudio.common.error.DomainException;
import com.versestudio.common.error.ErrorCode;
import com.versestudio.design.domain.BackgroundImage;
import com.versestudio.design.domain.BackgroundStyle;
import java.time.Duration;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import com.versestudio.auth.application.VerseUserPrincipal;
import com.versestudio.common.api.ApiResponse;
import com.versestudio.design.application.DesignService;
import com.versestudio.design.application.DesignSuggestionService;
import com.versestudio.design.domain.Design;
import com.versestudio.design.domain.DesignBrand;
import com.versestudio.design.domain.DesignStyle;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import org.springframework.http.HttpStatus;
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

/** Designs and the brand kit (ADR 0008 §3). */
@RestController
@RequestMapping("/api/v1/design")
public class DesignController {

    static final String COLOR = "^#[0-9a-fA-F]{6}$";
    static final String TEMPLATE = "^[A-Z_]{1,20}$";

    public record StyleBody(
            @NotNull DesignStyle.Font font,
            @DecimalMin("0.6") @DecimalMax("1.6") double textScale,
            @DecimalMin("1.1") @DecimalMax("2.2") double lineHeight,
            @NotNull DesignStyle.Align align,
            @NotNull @Size(min = 1, max = 2) List<@NotNull @Pattern(regexp = COLOR) String> background,
            @NotNull @Pattern(regexp = COLOR) String textColor,
            @NotNull @Pattern(regexp = COLOR) String accentColor,
            @NotNull DesignStyle.Frame frame,
            boolean showTitle,
            boolean showSignature) {

        DesignStyle toStyle() {
            return new DesignStyle(font, textScale, lineHeight, align,
                    background.stream().map(String::toLowerCase).toList(), textColor.toLowerCase(),
                    accentColor.toLowerCase(), frame, showTitle, showSignature);
        }
    }

    public record CreateDesignRequest(@NotBlank String poemId, @Size(max = 100) String name, Design.Format format,
                                      @Pattern(regexp = TEMPLATE) String template, @Valid StyleBody style) {
    }

    public record UpdateDesignRequest(@NotBlank @Size(max = 100) String name, @NotNull Design.Format format,
                                      @NotNull @Pattern(regexp = TEMPLATE) String template,
                                      @NotNull @Valid StyleBody style,
                                      @Size(max = 2_000) List<@NotNull @PositiveOrZero Integer> lines,
                                      @NotNull @PositiveOrZero Long expectedRevision,
                                      Boolean carousel) {
    }

    public record DesignResponse(String id, String poemId, String name, Design.Format format, String template,
                                 DesignStyle style, List<Integer> lines, long revision, Instant createdAt,
                                 Instant updatedAt, BackgroundImage backgroundImage, boolean carousel) {

        static DesignResponse from(Design d) {
            return new DesignResponse(d.getId(), d.getPoemId(), d.getName(), d.getFormat(), d.getTemplate(),
                    d.getStyle(), d.getLines(), d.getRevision(), d.getCreatedAt(), d.getUpdatedAt(),
                    d.getBackgroundImage(), d.isCarousel());
        }
    }

    /** @param idea what the writer would like to see, if anything */
    public record BackgroundRequest(@Size(max = BackgroundService.MAX_IDEA_LENGTH) String idea,
                                    BackgroundStyle style) {
    }

    public record ScrimRequest(@DecimalMin("0") @DecimalMax("0.9") double scrimOpacity) {
    }

    public record BrandBody(@Size(max = DesignBrand.MAX_SIGNATURE) String signature,
                            @Size(max = DesignBrand.MAX_PALETTE) List<@NotNull @Pattern(regexp = COLOR) String> palette,
                            DesignStyle.Font font,
                            @Pattern(regexp = TEMPLATE) String template) {
    }

    public record BrandResponse(String signature, List<String> palette, DesignStyle.Font font, String template) {

        static BrandResponse from(DesignBrand b) {
            return new BrandResponse(b.signature(), b.palette(), b.font(), b.template());
        }
    }

    public record SuggestRequest(@NotBlank String poemId) {
    }

    private final DesignService designs;
    private final DesignSuggestionService suggestions;
    private final BackgroundService backgrounds;

    public DesignController(DesignService designs, DesignSuggestionService suggestions, BackgroundService backgrounds) {
        this.designs = designs;
        this.suggestions = suggestions;
        this.backgrounds = backgrounds;
    }

    /** Paints a new background picture with Gemini, replacing any earlier one (takes 10–30 seconds). */
    @PostMapping("/designs/{id}/background")
    public ApiResponse<DesignResponse> generateBackground(@AuthenticationPrincipal VerseUserPrincipal owner,
                                                          @PathVariable String id,
                                                          @Valid @RequestBody(required = false) BackgroundRequest body) {
        return ApiResponse.ok(DesignResponse.from(backgrounds.generate(owner.id(), id,
                body == null ? null : body.idea(), body == null ? null : body.style())));
    }

    /** Puts the writer's own photo behind the text (multipart/form-data, the image in the "file" part). */
    @PostMapping(path = "/designs/{id}/background/photo", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<DesignResponse> uploadBackground(@AuthenticationPrincipal VerseUserPrincipal owner,
                                                        @PathVariable String id,
                                                        @RequestPart("file") MultipartFile file) throws IOException {
        if (file.getSize() > BackgroundService.MAX_PHOTO_BYTES) {
            throw new DomainException(ErrorCode.PAYLOAD_TOO_LARGE, "That photo is too large (10 MB at most).");
        }
        return ApiResponse.ok(DesignResponse.from(backgrounds.upload(owner.id(), id, file.getBytes())));
    }

    @PutMapping("/designs/{id}/background")
    public ApiResponse<DesignResponse> setScrim(@AuthenticationPrincipal VerseUserPrincipal owner,
                                                @PathVariable String id, @Valid @RequestBody ScrimRequest body) {
        return ApiResponse.ok(DesignResponse.from(backgrounds.setScrim(owner.id(), id, body.scrimOpacity())));
    }

    @DeleteMapping("/designs/{id}/background")
    public ApiResponse<DesignResponse> removeBackground(@AuthenticationPrincipal VerseUserPrincipal owner,
                                                        @PathVariable String id) {
        return ApiResponse.ok(DesignResponse.from(backgrounds.remove(owner.id(), id)));
    }

    /** A background picture. Its id changes whenever it's replaced, so the browser may keep it. */
    @GetMapping("/backgrounds/{imageId}")
    public ResponseEntity<InputStreamResource> background(@AuthenticationPrincipal VerseUserPrincipal owner,
                                                          @PathVariable String imageId) {
        BackgroundService.Picture picture = backgrounds.picture(owner.id(), imageId);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(picture.mimeType()))
                .contentLength(picture.length())
                .cacheControl(CacheControl.maxAge(Duration.ofDays(365)).cachePrivate().immutable())
                .body(new InputStreamResource(picture.content()));
    }

    /** Lines, template, font and colours from the companion (DES-09). Nothing is stored. */
    @PostMapping("/suggestions")
    public ApiResponse<DesignSuggestionService.Suggestion> suggest(@AuthenticationPrincipal VerseUserPrincipal owner,
                                                                   @Valid @RequestBody SuggestRequest body) {
        return ApiResponse.ok(suggestions.suggest(owner.id(), body.poemId()));
    }

    @GetMapping("/designs")
    public ApiResponse<List<DesignResponse>> list(@AuthenticationPrincipal VerseUserPrincipal owner,
                                                  @RequestParam(required = false) String poemId) {
        return ApiResponse.ok(designs.list(owner.id(), poemId).stream().map(DesignResponse::from).toList());
    }

    @PostMapping("/designs")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<DesignResponse> create(@AuthenticationPrincipal VerseUserPrincipal owner,
                                              @Valid @RequestBody CreateDesignRequest body) {
        return ApiResponse.ok(DesignResponse.from(designs.create(owner.id(), body.poemId(), body.name(), body.format(),
                body.template(), body.style() == null ? null : body.style().toStyle())));
    }

    @GetMapping("/designs/{id}")
    public ApiResponse<DesignResponse> get(@AuthenticationPrincipal VerseUserPrincipal owner, @PathVariable String id) {
        return ApiResponse.ok(DesignResponse.from(designs.get(owner.id(), id)));
    }

    @PutMapping("/designs/{id}")
    public ApiResponse<DesignResponse> update(@AuthenticationPrincipal VerseUserPrincipal owner,
                                              @PathVariable String id,
                                              @Valid @RequestBody UpdateDesignRequest body) {
        return ApiResponse.ok(DesignResponse.from(designs.update(owner.id(), id, body.name(), body.format(),
                body.template(), body.style().toStyle(), body.lines(), body.expectedRevision(), body.carousel())));
    }

    @PostMapping("/designs/{id}/duplicate")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<DesignResponse> duplicate(@AuthenticationPrincipal VerseUserPrincipal owner,
                                                 @PathVariable String id) {
        return ApiResponse.ok(DesignResponse.from(backgrounds.copy(owner.id(), id, designs.duplicate(owner.id(), id))));
    }

    @DeleteMapping("/designs/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal VerseUserPrincipal owner, @PathVariable String id) {
        designs.delete(owner.id(), id);
    }

    @GetMapping("/brand")
    public ApiResponse<BrandResponse> brand(@AuthenticationPrincipal VerseUserPrincipal owner) {
        return ApiResponse.ok(BrandResponse.from(designs.brand(owner.id())));
    }

    @PutMapping("/brand")
    public ApiResponse<BrandResponse> saveBrand(@AuthenticationPrincipal VerseUserPrincipal owner,
                                                @Valid @RequestBody BrandBody body) {
        return ApiResponse.ok(BrandResponse.from(designs.saveBrand(owner.id(), body.signature(), body.palette(),
                body.font(), body.template())));
    }
}
