package com.versestudio.design.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

/** Prose designs show one to three short paragraphs. */
class PassageTest {

    private static final String SHORT = "The rain came early that year.";
    private static final String LONG = "word ".repeat(88).strip();

    @Test
    void keepsAtMostThreeParagraphsAndSkipsBlankOnes() {
        List<String> lines = List.of(SHORT, "", SHORT, "", SHORT, "", SHORT);
        assertThat(DesignSuggestionService.passage(1, 7, lines)).containsExactly(0, 2, 4);
    }

    @Test
    void stopsBeforeTheWordLimitButAlwaysKeepsOneParagraph() {
        List<String> lines = List.of(LONG, "", LONG, "", SHORT);
        assertThat(DesignSuggestionService.passage(1, 5, lines)).containsExactly(0);
        assertThat(DesignSuggestionService.passage(3, 5, lines)).containsExactly(2);
    }

    @Test
    void movesOffABlankStartAndStaysWithinThePiece() {
        List<String> lines = List.of("", SHORT, "", SHORT);
        assertThat(DesignSuggestionService.passage(1, 1, lines)).containsExactly(1);
        assertThat(DesignSuggestionService.passage(0, 99, lines)).containsExactly(1, 3);
    }
}
