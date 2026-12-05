package com.versestudio.literary.application;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class QuotesTest {

    private static final String POEM = "The rain writes letters\non the tin roof all night,\n\nand no one answers but the gutter.";

    @Test
    void findsExactQuotesIncludingAcrossALineBreak() {
        assertThat(Quotes.in("on the tin roof", POEM)).isTrue();
        assertThat(Quotes.in("The rain writes letters on the tin roof", POEM)).isTrue();
        assertThat(Quotes.in("letters / on the tin roof", POEM)).isTrue();
        assertThat(Quotes.in("“and no one answers but the gutter.”", POEM)).isTrue();
        assertThat(Quotes.in("THE RAIN", POEM)).isTrue();
    }

    @Test
    void rejectsWhatIsNotInThePoem() {
        assertThat(Quotes.in("the rain writes poems", POEM)).isFalse();
        assertThat(Quotes.in("", POEM)).isFalse();
        assertThat(Quotes.in("  \"\"  ", POEM)).isFalse();
        assertThat(Quotes.in(null, POEM)).isFalse();
    }

    @Test
    void worksInOtherScripts() {
        String gujarati = "વરસાદની સાંજે\nબારીમાં ભીની યાદો.";
        assertThat(Quotes.in("બારીમાં ભીની યાદો", gujarati)).isTrue();
        assertThat(Quotes.in("ભીની સાંજ", gujarati)).isFalse();
    }
}
