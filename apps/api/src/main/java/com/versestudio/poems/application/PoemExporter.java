package com.versestudio.poems.application;

import com.versestudio.poems.domain.Poem;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Poems as files the writer owns outside Verse Studio.
 *
 * <ul>
 *   <li><b>txt</b>: the title, a blank line, then the poem exactly as written.</li>
 *   <li><b>md</b>: YAML front matter (title, written date, status, language, tags),
 *       a heading, then the poem with Markdown hard line breaks (two trailing
 *       spaces) so every line survives rendering; stanza breaks stay blank lines
 *       and line starts that Markdown would read as syntax are escaped.</li>
 * </ul>
 *
 * PDF is produced by the browser's print view, which shapes Gujarati and
 * Devanagari correctly.
 */
public final class PoemExporter {

    public enum Format {
        TXT("txt", "text/plain"),
        MD("md", "text/markdown");

        public final String extension;
        public final String mediaType;

        Format(String extension, String mediaType) {
            this.extension = extension;
            this.mediaType = mediaType;
        }
    }

    /** Line starts Markdown treats as headings, quotes, lists, rules, code fences or tables. */
    private static final Pattern MARKDOWN_LINE_START =
            Pattern.compile("^(\\s*)([#>*+\\-=_|~`]|\\d+[.)])");
    private static final Pattern NOT_FILENAME_SAFE = Pattern.compile("[^\\p{L}\\p{M}\\p{N}]+");
    private static final int MAX_NAME = 60;

    private PoemExporter() {
    }

    /** Dates (front matter, zip file names) are the writer's calendar dates in {@code zone}. */
    public static String render(Poem poem, Format format, ZoneId zone) {
        return switch (format) {
            case TXT -> text(poem);
            case MD -> markdown(poem, zone);
        };
    }

    private static DateTimeFormatter dates(ZoneId zone) {
        return DateTimeFormatter.ISO_LOCAL_DATE.withZone(zone);
    }

    static String text(Poem poem) {
        StringBuilder out = new StringBuilder();
        if (!poem.getTitle().isBlank()) {
            out.append(poem.getTitle()).append("\n\n");
        }
        out.append(poem.getBody().stripTrailing()).append('\n');
        return out.toString();
    }

    static String markdown(Poem poem, ZoneId zone) {
        StringBuilder out = new StringBuilder("---\n");
        out.append("title: ").append(yamlString(poem.getTitle())).append('\n');
        if (poem.getWrittenAt() != null) {
            out.append("written: ").append(dates(zone).format(poem.getWrittenAt())).append('\n');
        }
        out.append("status: ").append(poem.getStatus().name().toLowerCase(Locale.ROOT)).append('\n');
        if (poem.getLanguage() != null) {
            out.append("language: ").append(poem.getLanguage()).append('\n');
        }
        out.append("tags: [")
                .append(poem.getTags().stream().map(PoemExporter::yamlString).collect(Collectors.joining(", ")))
                .append("]\n---\n\n");

        if (!poem.getTitle().isBlank()) {
            out.append("# ").append(escapeInline(poem.getTitle())).append("\n\n");
        }
        return out.append(markdownVerse(poem.getBody())).toString();
    }

    /**
     * A poem body as Markdown: hard line breaks inside stanzas, blank lines
     * between them, escaped line starts. Ends with a single newline.
     */
    public static String markdownVerse(String body) {
        StringBuilder out = new StringBuilder();
        List<String> lines = body.stripTrailing().lines().toList();
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i).stripTrailing();
            if (line.isEmpty()) {
                out.append('\n');
                continue;
            }
            boolean nextIsVerse = i + 1 < lines.size() && !lines.get(i + 1).isBlank();
            out.append(escapeLineStart(line));
            out.append(nextIsVerse ? "  \n" : "\n");
        }
        return out.toString();
    }

    /** One file per poem, oldest first, named "2023-07-25 coldness.md". */
    public static byte[] zip(List<Poem> poems, Format format, ZoneId zone) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        Set<String> used = new HashSet<>();
        try (ZipOutputStream zip = new ZipOutputStream(bytes, StandardCharsets.UTF_8)) {
            for (Poem poem : poems) {
                String base = (poem.getWrittenAt() != null ? dates(zone).format(poem.getWrittenAt()) + " " : "")
                        + slug(poem.getTitle());
                String name = base;
                for (int n = 2; !used.add(name); n++) {
                    name = base + "-" + n;
                }
                zip.putNextEntry(new ZipEntry("poems/" + name + "." + format.extension));
                zip.write(render(poem, format, zone).getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
        return bytes.toByteArray();
    }

    public static String fileName(Poem poem, Format format) {
        return slug(poem.getTitle()) + "." + format.extension;
    }

    /** Lower-case words joined by hyphens, in any script; "untitled" when there are none. */
    public static String slug(String title) {
        String normalized = Normalizer.normalize(title == null ? "" : title, Normalizer.Form.NFC)
                .toLowerCase(Locale.ROOT);
        String slug = NOT_FILENAME_SAFE.matcher(normalized).replaceAll("-").replaceAll("^-+|-+$", "");
        if (slug.codePointCount(0, slug.length()) > MAX_NAME) {
            slug = slug.substring(0, slug.offsetByCodePoints(0, MAX_NAME)).replaceAll("-+$", "");
        }
        return slug.isEmpty() ? "untitled" : slug;
    }

    private static String escapeLineStart(String line) {
        return MARKDOWN_LINE_START.matcher(line).replaceFirst(match -> {
            String marker = match.group(2);
            String escaped = Character.isDigit(marker.charAt(0))
                    // "1." starts a list; "1\." does not.
                    ? marker.substring(0, marker.length() - 1) + "\\" + marker.charAt(marker.length() - 1)
                    : "\\" + marker;
            return Matcher.quoteReplacement(match.group(1) + escaped);
        });
    }

    public static String escapeInline(String text) {
        return text.replace("\\", "\\\\").replace("*", "\\*").replace("_", "\\_");
    }

    /** A YAML double-quoted scalar (also valid JSON). */
    public static String yamlString(String value) {
        StringBuilder out = new StringBuilder("\"");
        for (char c : value.toCharArray()) {
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\n' -> out.append("\\n");
                case '\t' -> out.append("\\t");
                default -> {
                    if (c < 0x20) {
                        out.append(String.format("\\u%04x", (int) c));
                    } else {
                        out.append(c);
                    }
                }
            }
        }
        return out.append('"').toString();
    }
}
