package com.versestudio.design.domain;

/**
 * A picture behind a design's text: painted by Gemini, or the writer's own photo. The image itself is in GridFS under
 * {@code imageId}; a {@code scrim} (a colour laid over the picture at {@code scrimOpacity})
 * keeps the text readable, judged against the picture's {@code averageColor}.
 *
 * @param idea   what the writer asked for, if anything
 * @param reason one sentence to the writer on the picture
 * @param style  the look the writer chose, if any
 * @param photo  true for the writer's own photo; null or false for a painted one
 */
public record BackgroundImage(String imageId, String averageColor, String scrimColor, double scrimOpacity,
                              String idea, String reason, BackgroundStyle style, Boolean photo) {

    public static final double MAX_SCRIM = 0.9;

    public BackgroundImage withScrimOpacity(double opacity) {
        return new BackgroundImage(imageId, averageColor, scrimColor, Math.clamp(opacity, 0, MAX_SCRIM), idea, reason,
                style, photo);
    }

    public BackgroundImage withImageId(String newImageId) {
        return new BackgroundImage(newImageId, averageColor, scrimColor, scrimOpacity, idea, reason, style, photo);
    }
}
