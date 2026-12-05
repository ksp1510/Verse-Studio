package com.versestudio.literary.domain;

import java.util.List;

/**
 * A structured reading of one poem (PRD LIT-01). Every quote is in the poem: points whose
 * quote isn't are dropped before it's kept (LIT-02).
 *
 * @param strongest null when the model's choice couldn't be found in the poem
 */
public record Analysis(String summary, Originality originality, List<Point> imagery, List<Point> sound, String form,
                       String tone, Strongest strongest, List<WorkOn> toWorkOn, List<String> titles) {

    public record Originality(int score, String reason) {
    }

    public record Point(String quote, String note) {
    }

    public record Strongest(String quote, String why) {
    }

    public record WorkOn(String quote, String suggestion) {
    }
}
