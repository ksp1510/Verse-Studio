package com.versestudio.design.application;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ReadabilityTest {

    @Test
    void darkPicturesGetLightTextAndLightOnesDark() {
        assertThat(Readability.over("#101828").textColor()).isEqualTo(Contrast.LIGHT);
        assertThat(Readability.over("#f2eee6").textColor()).isEqualTo(Contrast.DARK);
    }

    @Test
    void aMidTonePictureGetsAStrongerScrimThanADarkOne() {
        var dark = Readability.over("#101828");
        var mid = Readability.over("#808080");
        assertThat(mid.scrimOpacity()).isGreaterThan(dark.scrimOpacity());
        assertThat(Contrast.ratio(mid.textColor(), Readability.blend("#808080", mid.scrimColor(), mid.scrimOpacity())))
                .isGreaterThanOrEqualTo(Readability.TARGET);
    }

    @Test
    void blendsColours() {
        assertThat(Readability.blend("#000000", "#ffffff", 0.5)).isEqualTo("#808080");
        assertThat(Readability.blend("#123456", "#000000", 0)).isEqualTo("#123456");
    }
}
