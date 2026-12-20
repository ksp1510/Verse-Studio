package com.versestudio.publishing.domain;

import com.versestudio.common.error.DomainException;
import com.versestudio.common.error.ErrorCode;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.annotation.Version;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.CompoundIndexes;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * An Instagram post being prepared (PRD PUB-01, PUB-03): a poem, one of its designs as the
 * image, a caption and hashtags. The writer approves it and posts it by hand.
 */
@Document("posts")
@CompoundIndexes({
    @CompoundIndex(name = "owner", def = "{'userId': 1, 'updatedAt': -1}"),
    @CompoundIndex(name = "calendar", def = "{'userId': 1, 'scheduledAt': 1}")
})
public class Post {

    public enum Kind { FEED, STORY }

    public enum Status { DRAFT, APPROVED, POSTED }

    @Id
    private String id;
    private String userId;
    private String poemId;
    private String designId;
    private Kind kind;
    private String caption;
    private List<String> hashtags;
    private String altText;
    /** A carousel's alt text for slides 2 onward; {@link #altText} is the first slide's. */
    private List<String> slideAltTexts;
    private Status status;
    private Instant scheduledAt;
    private Instant postedAt;
    private String postUrl;
    private Engagement engagement;

    @Version
    private Long revision;

    @CreatedDate
    private Instant createdAt;

    @LastModifiedDate
    private Instant updatedAt;

    protected Post() {
        // for persistence
    }

    public Post(String userId, String poemId, String designId, Kind kind, Instant scheduledAt) {
        this.userId = userId;
        this.poemId = poemId;
        this.designId = designId;
        this.kind = kind;
        this.caption = "";
        this.hashtags = List.of();
        this.altText = "";
        this.status = Status.DRAFT;
        this.scheduledAt = scheduledAt;
    }

    /** Edits the post. Changing what would be posted returns an approved post to Draft; a posted post is closed. */
    public void edit(String newDesignId, Kind newKind, String newCaption, List<String> newHashtags, String newAltText,
                     Instant newScheduledAt) {
        edit(newDesignId, newKind, newCaption, newHashtags, newAltText, getSlideAltTexts(), newScheduledAt);
    }

    /** @param newSlideAltTexts alt text for a carousel's slides 2 onward */
    public void edit(String newDesignId, Kind newKind, String newCaption, List<String> newHashtags, String newAltText,
                     List<String> newSlideAltTexts, Instant newScheduledAt) {
        requireOpen();
        boolean contentChanged = !Objects.equals(designId, newDesignId) || kind != newKind
                || !caption.equals(newCaption) || !hashtags.equals(newHashtags) || !altText.equals(newAltText)
                || !getSlideAltTexts().equals(newSlideAltTexts);
        slideAltTexts = List.copyOf(newSlideAltTexts);
        designId = newDesignId;
        kind = newKind;
        caption = newCaption;
        hashtags = List.copyOf(newHashtags);
        altText = newAltText;
        scheduledAt = newScheduledAt;
        if (contentChanged && status == Status.APPROVED) {
            status = Status.DRAFT;
        }
    }

    public void approve() {
        requireOpen();
        if (caption.isBlank() || designId == null) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED,
                    "A post needs a caption and an image before it can be approved.");
        }
        status = Status.APPROVED;
    }

    public void markPosted(Instant at, String url) {
        requireOpen();
        status = Status.POSTED;
        postedAt = at;
        postUrl = url;
    }

    public void reopen() {
        status = Status.DRAFT;
        postedAt = null;
        postUrl = null;
    }

    /** Numbers from Instagram (INS-01): only for a posted post; empty numbers clear them. */
    public void recordEngagement(Engagement numbers) {
        if (status != Status.POSTED) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "Engagement can only be recorded for a posted post.");
        }
        engagement = numbers.isEmpty() ? null : numbers;
    }

    /** The design was deleted: the post has no image, so it can't stay approved. */
    public void designRemoved() {
        designId = null;
        if (status == Status.APPROVED) {
            status = Status.DRAFT;
        }
    }

    private void requireOpen() {
        if (status == Status.POSTED) {
            throw new DomainException(ErrorCode.POST_CLOSED, "This post is marked as posted. Reopen it to change it.");
        }
    }

    public String getId() {
        return id;
    }

    public String getUserId() {
        return userId;
    }

    public String getPoemId() {
        return poemId;
    }

    public String getDesignId() {
        return designId;
    }

    public Kind getKind() {
        return kind;
    }

    public String getCaption() {
        return caption;
    }

    public List<String> getHashtags() {
        return hashtags;
    }

    public String getAltText() {
        return altText;
    }

    public List<String> getSlideAltTexts() {
        return slideAltTexts == null ? List.of() : slideAltTexts;
    }

    public Status getStatus() {
        return status;
    }

    public Instant getScheduledAt() {
        return scheduledAt;
    }

    public Instant getPostedAt() {
        return postedAt;
    }

    public String getPostUrl() {
        return postUrl;
    }

    public Engagement getEngagement() {
        return engagement;
    }

    public long getRevision() {
        return revision == null ? 0 : revision;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
