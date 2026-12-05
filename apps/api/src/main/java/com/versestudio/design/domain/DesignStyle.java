package com.versestudio.design.domain;

import java.util.List;

/**
 * How a design looks (ADR 0008 §3). Colours are {@code #rrggbb}; {@code background} has
 * one colour, or two for a gradient from top to bottom.
 */
public record DesignStyle(Font font, double textScale, double lineHeight, Align align, List<String> background,
                          String textColor, String accentColor, Frame frame, boolean showTitle,
                          boolean showSignature) {

    public enum Font { SERIF, SANS, DISPLAY, HAND }

    public enum Align { LEFT, CENTER }

    public enum Frame { NONE, LINE, DOUBLE }

    public static final double MIN_SCALE = 0.6;
    public static final double MAX_SCALE = 1.6;
    public static final double MIN_LINE_HEIGHT = 1.1;
    public static final double MAX_LINE_HEIGHT = 2.2;

    /** The Paper template: used when a new design doesn't say. */
    public static DesignStyle paper() {
        return new DesignStyle(Font.SERIF, 1.0, 1.5, Align.CENTER, List.of("#f7f3ec"), "#2b2622", "#7a3e2b",
                Frame.NONE, true, true);
    }

    public DesignStyle withFont(Font newFont) {
        return new DesignStyle(newFont, textScale, lineHeight, align, background, textColor, accentColor, frame,
                showTitle, showSignature);
    }
}
