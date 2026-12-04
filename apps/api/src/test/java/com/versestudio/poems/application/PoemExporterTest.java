package com.versestudio.poems.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.versestudio.poems.domain.Poem;
import com.versestudio.poems.domain.PoemContent;
import com.versestudio.poems.domain.PoemStatus;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.junit.jupiter.api.Test;

class PoemExporterTest {

    private static Poem poem(String title, String body, String language, List<String> tags) {
        return new Poem("u", new PoemContent(title, body, language, PoemStatus.FINISHED, tags),
                Instant.parse("2023-07-25T21:14:31Z"));
    }

    @Test
    void plainTextIsTheTitleThenThePoemAsWritten() {
        assertThat(PoemExporter.text(poem("Coldness", "Cold wind\n  rain\n\nStill here\n\n", "en", List.of())))
                .isEqualTo("Coldness\n\nCold wind\n  rain\n\nStill here\n");
        assertThat(PoemExporter.text(poem("", "one", null, List.of()))).isEqualTo("one\n");
    }

    @Test
    void markdownKeepsEveryLineAndStanza() {
        String md = PoemExporter.markdown(poem("Cold \"wind\"", "Cold wind\nrain\n\nStill here", "en",
                List.of("posted", "winter nights")), ZoneOffset.UTC);

        assertThat(md).isEqualTo("""
                ---
                title: "Cold \\"wind\\""
                written: 2023-07-25
                status: finished
                language: en
                tags: ["posted", "winter nights"]
                ---

                # Cold "wind"

                Cold wind \s
                rain

                Still here
                """);
    }

    @Test
    void markdownEscapesLineStartsThatWouldBecomeSyntax() {
        String md = PoemExporter.markdown(poem("", "# not a heading\n- not a list\n1. not ordered\n> not a quote\n"
                + "2026 was a year\n  * indented", null, List.of()), ZoneOffset.UTC);
        String body = md.substring(md.indexOf("---\n\n") + 5);

        assertThat(body).isEqualTo("""
                \\# not a heading \s
                \\- not a list \s
                1\\. not ordered \s
                \\> not a quote \s
                2026 was a year \s
                  \\* indented
                """);
    }

    @Test
    void datesAreTheWritersCalendarDate() {
        // 21:14 UTC on 25 July is already 26 July in India.
        Poem late = poem("Coldness", "a", "en", List.of());
        assertThat(PoemExporter.markdown(late, ZoneId.of("Asia/Kolkata"))).contains("written: 2023-07-26\n");
        assertThat(PoemExporter.markdown(late, ZoneOffset.UTC)).contains("written: 2023-07-25\n");
    }

    @Test
    void fileNamesWorkInEveryScript() {
        assertThat(PoemExporter.slug("  The Hand That Saved Me! ")).isEqualTo("the-hand-that-saved-me");
        assertThat(PoemExporter.slug("ख़ुद को खोकर")).isEqualTo("ख़ुद-को-खोकर");
        assertThat(PoemExporter.slug("")).isEqualTo("untitled");
        assertThat(PoemExporter.slug("?!")).isEqualTo("untitled");
        assertThat(PoemExporter.slug("a".repeat(100))).hasSize(60);
    }

    @Test
    void libraryZipHasOneUniquelyNamedFilePerPoem() throws IOException {
        byte[] zip = PoemExporter.zip(List.of(
                poem("Nights", "a", "en", List.of()),
                poem("Nights", "b", "en", List.of()),
                poem("", "c", null, List.of())), PoemExporter.Format.TXT, ZoneOffset.UTC);

        List<String> names = new ArrayList<>();
        List<String> contents = new ArrayList<>();
        try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(zip), StandardCharsets.UTF_8)) {
            ZipEntry entry;
            while ((entry = in.getNextEntry()) != null) {
                names.add(entry.getName());
                contents.add(new String(in.readAllBytes(), StandardCharsets.UTF_8));
            }
        }
        assertThat(names).containsExactly(
                "poems/2023-07-25 nights.txt", "poems/2023-07-25 nights-2.txt", "poems/2023-07-25 untitled.txt");
        assertThat(contents).containsExactly("Nights\n\na\n", "Nights\n\nb\n", "c\n");
    }
}
