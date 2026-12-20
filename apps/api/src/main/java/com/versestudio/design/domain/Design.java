package com.versestudio.design.domain;

import java.time.Instant;
import java.util.List;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.annotation.Version;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * A poem as a designed image (PRD DES-01). The text isn't stored: the design shows the
 * poem's current words, all of them or the chosen {@code lines} (0-based line numbers).
 */
@Document("designs")
@CompoundIndex(name = "owner", def = "{'userId': 1, 'updatedAt': -1}")
public class Design {

    public enum Format { SQUARE, PORTRAIT, STORY, LANDSCAPE }

    @Id
    private String id;
    private String userId;
    private String poemId;
    private String name;
    private Format format;
    private String template;
    private DesignStyle style;
    private List<Integer> lines;

    /** Split the text across several images for an Instagram carousel (the web works out the slides). */
    private boolean carousel;

    /** A generated picture behind the text; null for a plain or gradient background. */
    private BackgroundImage backgroundImage;

    @Version
    private Long revision;

    @CreatedDate
    private Instant createdAt;

    @LastModifiedDate
    private Instant updatedAt;

    protected Design() {
        // for persistence
    }

    public Design(String userId, String poemId, String name, Format format, String template, DesignStyle style,
                  List<Integer> lines) {
        this.userId = userId;
        this.poemId = poemId;
        update(name, format, template, style, lines);
    }

    public final void update(String newName, Format newFormat, String newTemplate, DesignStyle newStyle,
                             List<Integer> newLines) {
        this.name = newName;
        this.format = newFormat;
        this.template = newTemplate;
        this.style = newStyle;
        this.lines = newLines == null ? null : newLines.stream().distinct().sorted().toList();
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

    public String getName() {
        return name;
    }

    public Format getFormat() {
        return format;
    }

    public String getTemplate() {
        return template;
    }

    public DesignStyle getStyle() {
        return style;
    }

    public List<Integer> getLines() {
        return lines;
    }

    public boolean isCarousel() {
        return carousel;
    }

    public void setCarousel(boolean carousel) {
        this.carousel = carousel;
    }

    public BackgroundImage getBackgroundImage() {
        return backgroundImage;
    }

    /** Replaces the picture (null removes it); the style's colours stay as the fallback. */
    public void setBackgroundImage(BackgroundImage image, DesignStyle newStyle) {
        this.backgroundImage = image;
        if (newStyle != null) {
            this.style = newStyle;
        }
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
