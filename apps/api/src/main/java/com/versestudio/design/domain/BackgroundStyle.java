package com.versestudio.design.domain;

/** A look for a painted background, chosen with one tap; the prompt writer uses it as the medium. */
public enum BackgroundStyle {
    WATERCOLOUR("watercolour: soft washes, visible paper texture, colours bleeding at the edges"),
    FILM_PHOTO("a film photograph: natural light, fine grain, shallow depth of field, 35mm"),
    INK_WASH("ink wash in the sumi-e manner: monochrome or one accent colour, much empty space"),
    RISOGRAPH("a risograph print: two or three flat spot colours, grain, slight misregistration"),
    PAPER_CUT("layered cut paper: flat shapes with soft shadows between the layers"),
    OIL("an oil painting: visible brushstrokes, rich colour, painterly light");

    private final String medium;

    BackgroundStyle(String medium) {
        this.medium = medium;
    }

    /** How the prompt writer should paint it. */
    public String medium() {
        return medium;
    }
}
