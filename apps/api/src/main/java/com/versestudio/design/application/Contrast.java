package com.versestudio.design.application;

import java.util.List;

/** WCAG 2 contrast between {@code #rrggbb} colours. */
public final class Contrast {

    public static final double MIN = 4.5;
    static final String DARK = "#1a1a1a";
    static final String LIGHT = "#f7f3ec";

    private Contrast() {
    }

    static double luminance(String hex) {
        int n = Integer.parseInt(hex.substring(1), 16);
        return 0.2126 * channel((n >> 16) & 255) + 0.7152 * channel((n >> 8) & 255) + 0.0722 * channel(n & 255);
    }

    private static double channel(int v) {
        double s = v / 255.0;
        return s <= 0.03928 ? s / 12.92 : Math.pow((s + 0.055) / 1.055, 2.4);
    }

    public static double ratio(String a, String b) {
        double la = luminance(a);
        double lb = luminance(b);
        return (Math.max(la, lb) + 0.05) / (Math.min(la, lb) + 0.05);
    }

    /** The worst contrast of the text against any background colour. */
    public static double against(String text, List<String> background) {
        return background.stream().mapToDouble(bg -> ratio(text, bg)).min().orElse(21);
    }

    /** The text colour if it reads well enough; otherwise near-black or near-white, whichever reads better. */
    public static String readable(String text, List<String> background) {
        if (against(text, background) >= MIN) {
            return text;
        }
        return against(DARK, background) >= against(LIGHT, background) ? DARK : LIGHT;
    }
}
