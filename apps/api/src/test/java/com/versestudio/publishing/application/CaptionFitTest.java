package com.versestudio.publishing.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;

class CaptionFitTest {

    @Test
    void aLongCaptionIsCutAtAWordSoItFitsWithItsHashtags() {
        String caption = String.join(" ", Collections.nCopies(500, "rain"));
        List<String> tags = List.of("poetry", "monsoon");
        String fitted = CaptionService.fit(caption, tags);
        assertThat(Hashtags.length(Hashtags.postText(fitted, tags))).isLessThanOrEqualTo(Hashtags.MAX_CAPTION);
        assertThat(fitted).endsWith("rain…").doesNotContain("rai…");
    }

    @Test
    void aCaptionThatFitsIsLeftAlone() {
        assertThat(CaptionService.fit("Rain, all night.", List.of("poetry"))).isEqualTo("Rain, all night.");
    }

    @Test
    void hashtagsAreCleaned() {
        var s = CaptionService.cleaned(new CaptionService.Reply(" Hi ",
                List.of("#Poetry", "poetry", "gujarati poetry", "hindi-kavita", "bad!", "ગુજરાતીકવિતા")));
        assertThat(s.caption()).isEqualTo("Hi");
        assertThat(s.hashtags()).containsExactly("Poetry", "gujarati_poetry", "hindi_kavita", "ગુજરાતીકવિતા");
    }
}
