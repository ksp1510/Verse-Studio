package com.versestudio.design.application;

import java.util.List;
import java.util.Locale;

/**
 * Text over a picture: near-white or near-black text, whichever suits the picture's
 * average colour, and the lightest scrim (black under light text, white under dark) that
 * gives it {@link #TARGET} contrast. The average hides busy patches, hence a target well
 * above the usual 4.5.
 */
public final class Readability {

    static final double TARGET = 7.0;
    static final double START = 0.15;
    static final double STEP = 0.05;
    static final double MAX = 0.8;

    public record Choice(String textColor, String scrimColor, double scrimOpacity) {
    }

    private Readability() {
    }

    public static Choice over(String averageColor) {
        boolean light = Contrast.ratio(Contrast.LIGHT, averageColor) >= Contrast.ratio(Contrast.DARK, averageColor);
        String text = light ? Contrast.LIGHT : Contrast.DARK;
        String scrim = light ? "#000000" : "#ffffff";
        double opacity = START;
        while (opacity < MAX && Contrast.ratio(text, blend(averageColor, scrim, opacity)) < TARGET) {
            opacity = Math.round((opacity + STEP) * 100) / 100.0;
        }
        return new Choice(text, scrim, Math.min(opacity, MAX));
    }

    /** The colour seen when {@code over} is laid on {@code under} at {@code opacity}. */
    public static String blend(String under, String over, double opacity) {
        int a = Integer.parseInt(under.substring(1), 16);
        int b = Integer.parseInt(over.substring(1), 16);
        int[] out = new int[3];
        for (int i = 0; i < 3; i++) {
            int shift = 16 - 8 * i;
            double mixed = ((a >> shift) & 255) * (1 - opacity) + ((b >> shift) & 255) * opacity;
            out[i] = (int) Math.round(mixed);
        }
        return String.format(Locale.ROOT, "#%02x%02x%02x", out[0], out[1], out[2]);
    }

    /** Whether {@code color} reads on the picture under its scrim. */
    public static boolean reads(String color, String averageColor, String scrim, double opacity, double minimum) {
        return Contrast.against(color, List.of(blend(averageColor, scrim, opacity))) >= minimum;
    }
}
