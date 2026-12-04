package com.versestudio.poems.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

class PoemTextTest {

    @Test
    void countsWordsAcrossScripts() {
        assertThat(PoemText.wordCount("")).isZero();
        assertThat(PoemText.wordCount("  \n ")).isZero();
        assertThat(PoemText.wordCount("rain on\ttin  roofs\n")).isEqualTo(4);
        assertThat(PoemText.wordCount("દરિયો શાંત છે")).isEqualTo(3);
        assertThat(PoemText.wordCount("बारिश की बूँदें")).isEqualTo(3);
    }

    @Test
    void stanzaBreaksAreNotLines() {
        assertThat(PoemText.lineCount("one\n\ntwo\n   \nthree\n")).isEqualTo(3);
        assertThat(PoemText.lineCount("")).isZero();
    }

    @Test
    void excerptTakesTheFirstThreeNonBlankLines() {
        assertThat(PoemText.excerpt("\n  one \n\ntwo\nthree\nfour")).isEqualTo("one\ntwo\nthree");
    }

    @Test
    void longExcerptsAreCutWithoutSplittingCharacters() {
        String line = "દ".repeat(150) + "😀".repeat(100);
        String excerpt = PoemText.excerpt(line);
        assertThat(excerpt).endsWith("…");
        String withoutEllipsis = excerpt.substring(0, excerpt.length() - 1);
        assertThat(withoutEllipsis.codePointCount(0, withoutEllipsis.length())).isEqualTo(PoemText.EXCERPT_CHARS);
        assertThat(Character.isHighSurrogate(withoutEllipsis.charAt(withoutEllipsis.length() - 1))).isFalse();
    }

    @Test
    void contentIsNormalized() {
        PoemContent content = new PoemContent(null, "a\r\nb\rc", "  ", null,
                Arrays.asList(" Sea ", "sea", null, "", "Two  Words"));
        assertThat(content.title()).isEmpty();
        assertThat(content.body()).isEqualTo("a\nb\nc");
        assertThat(content.language()).isNull();
        assertThat(content.status()).isEqualTo(PoemStatus.DRAFT);
        assertThat(content.tags()).isEqualTo(List.of("sea", "two words"));
    }
}
