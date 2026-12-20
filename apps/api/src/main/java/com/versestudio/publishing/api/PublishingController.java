package com.versestudio.publishing.api;

import com.versestudio.auth.application.VerseUserPrincipal;
import com.versestudio.common.api.ApiResponse;
import com.versestudio.publishing.application.CaptionService;
import com.versestudio.publishing.application.PostService;
import com.versestudio.publishing.domain.Engagement;
import com.versestudio.publishing.domain.Post;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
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

/** Posts prepared for Instagram (ADR 0009). */
@RestController
@RequestMapping("/api/v1/publishing")
public class PublishingController {

    public record CreatePostRequest(@NotBlank String poemId, String designId, Post.Kind kind, Instant scheduledAt) {
    }

    public record UpdatePostRequest(String designId, @NotNull Post.Kind kind, @NotNull @Size(max = 2_200) String caption,
                                    @NotNull @Size(max = 60) List<@NotNull @Size(max = 101) String> hashtags,
                                    @NotNull @Size(max = 1_000) String altText, Instant scheduledAt,
                                    @NotNull @PositiveOrZero Long expectedRevision,
                                    @Size(max = 19) List<@Size(max = 1_000) String> slideAltTexts) {
    }

    public record PostedRequest(@Size(max = 320) String postUrl) {
    }

    public record EngagementRequest(@PositiveOrZero @Max(1_000_000_000) Integer likes,
                                    @PositiveOrZero @Max(1_000_000_000) Integer comments,
                                    @PositiveOrZero @Max(1_000_000_000) Integer saves,
                                    @PositiveOrZero @Max(1_000_000_000) Integer reach) {
    }

    public record PostResponse(String id, String poemId, String designId, Post.Kind kind, String caption,
                               List<String> hashtags, String altText, Post.Status status, Instant scheduledAt,
                               Instant postedAt, String postUrl, Engagement engagement, long revision,
                               Instant createdAt, Instant updatedAt, List<String> slideAltTexts) {

        static PostResponse from(Post p) {
            return new PostResponse(p.getId(), p.getPoemId(), p.getDesignId(), p.getKind(), p.getCaption(),
                    p.getHashtags(), p.getAltText(), p.getStatus(), p.getScheduledAt(), p.getPostedAt(), p.getPostUrl(),
                    p.getEngagement(), p.getRevision(), p.getCreatedAt(), p.getUpdatedAt(), p.getSlideAltTexts());
        }
    }

    public record CaptionRequest(@NotBlank String poemId, String designId, Post.Kind kind) {
    }

    private final PostService posts;
    private final CaptionService captions;

    public PublishingController(PostService posts, CaptionService captions) {
        this.posts = posts;
        this.captions = captions;
    }

    /** A caption and hashtags from the companion (PUB-04). Nothing is stored. */
    @PostMapping("/captions")
    public ApiResponse<CaptionService.Suggestion> caption(@AuthenticationPrincipal VerseUserPrincipal owner,
                                                          @Valid @RequestBody CaptionRequest body) {
        return ApiResponse.ok(captions.suggest(owner.id(), body.poemId(), body.designId(), body.kind()));
    }

    @GetMapping("/posts")
    public ApiResponse<List<PostResponse>> list(@AuthenticationPrincipal VerseUserPrincipal owner,
                                                @RequestParam(required = false) Instant from,
                                                @RequestParam(required = false) Instant to) {
        return ApiResponse.ok(posts.list(owner.id(), from, to).stream().map(PostResponse::from).toList());
    }

    @PostMapping("/posts")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<PostResponse> create(@AuthenticationPrincipal VerseUserPrincipal owner,
                                            @Valid @RequestBody CreatePostRequest body) {
        return ApiResponse.ok(PostResponse.from(
                posts.create(owner.id(), body.poemId(), body.designId(), body.kind(), body.scheduledAt())));
    }

    @GetMapping("/posts/{id}")
    public ApiResponse<PostResponse> get(@AuthenticationPrincipal VerseUserPrincipal owner, @PathVariable String id) {
        return ApiResponse.ok(PostResponse.from(posts.get(owner.id(), id)));
    }

    @PutMapping("/posts/{id}")
    public ApiResponse<PostResponse> update(@AuthenticationPrincipal VerseUserPrincipal owner, @PathVariable String id,
                                            @Valid @RequestBody UpdatePostRequest body) {
        return ApiResponse.ok(PostResponse.from(posts.update(owner.id(), id, new PostService.Content(body.designId(),
                body.kind(), body.caption(), body.hashtags(), body.altText(), body.scheduledAt(), body.slideAltTexts()),
                body.expectedRevision())));
    }

    @PostMapping("/posts/{id}/approve")
    public ApiResponse<PostResponse> approve(@AuthenticationPrincipal VerseUserPrincipal owner,
                                             @PathVariable String id) {
        return ApiResponse.ok(PostResponse.from(posts.approve(owner.id(), id)));
    }

    @PostMapping("/posts/{id}/posted")
    public ApiResponse<PostResponse> posted(@AuthenticationPrincipal VerseUserPrincipal owner, @PathVariable String id,
                                            @Valid @RequestBody(required = false) PostedRequest body) {
        return ApiResponse.ok(PostResponse.from(posts.markPosted(owner.id(), id, body == null ? null : body.postUrl())));
    }

    @PostMapping("/posts/{id}/reopen")
    public ApiResponse<PostResponse> reopen(@AuthenticationPrincipal VerseUserPrincipal owner,
                                            @PathVariable String id) {
        return ApiResponse.ok(PostResponse.from(posts.reopen(owner.id(), id)));
    }

    /** Likes, comments, saves and reach from Instagram, for a posted post (INS-01). */
    @PutMapping("/posts/{id}/engagement")
    public ApiResponse<PostResponse> engagement(@AuthenticationPrincipal VerseUserPrincipal owner,
                                                @PathVariable String id, @Valid @RequestBody EngagementRequest body) {
        return ApiResponse.ok(PostResponse.from(posts.recordEngagement(owner.id(), id, body.likes(), body.comments(),
                body.saves(), body.reach())));
    }

    @DeleteMapping("/posts/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal VerseUserPrincipal owner, @PathVariable String id) {
        posts.delete(owner.id(), id);
    }
}
