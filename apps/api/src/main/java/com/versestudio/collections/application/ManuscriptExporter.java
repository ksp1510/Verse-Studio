package com.versestudio.collections.application;

import com.versestudio.collections.domain.Collection;
import com.versestudio.collections.domain.Collection.Section;
import com.versestudio.poems.application.PoemExporter;
import com.versestudio.poems.application.PoemExporter.Format;
import com.versestudio.poems.domain.Poem;
import java.util.List;
import java.util.Map;

/**
 * A collection as one manuscript file: the title and description, then each
 * section's title and its poems in order. Poems in the trash are left out, and
 * so are sections left with no poems. PDF comes from the browser's print view.
 */
public final class ManuscriptExporter {

    private ManuscriptExporter() {
    }

    public static String render(Collection collection, Map<String, Poem> poems, Format format) {
        return switch (format) {
            case TXT -> text(collection, poems);
            case MD -> markdown(collection, poems);
        };
    }

    public static String fileName(Collection collection, Format format) {
        return PoemExporter.slug(collection.getTitle()) + "." + format.extension;
    }

    static String markdown(Collection collection, Map<String, Poem> poems) {
        StringBuilder out = new StringBuilder("---\n");
        out.append("title: ").append(PoemExporter.yamlString(collection.getTitle())).append('\n');
        if (!collection.getDescription().isBlank()) {
            out.append("description: ").append(PoemExporter.yamlString(collection.getDescription())).append('\n');
        }
        out.append("---\n\n");
        if (!collection.getTitle().isBlank()) {
            out.append("# ").append(PoemExporter.escapeInline(collection.getTitle())).append("\n\n");
        }
        if (!collection.getDescription().isBlank()) {
            out.append(PoemExporter.markdownVerse(collection.getDescription())).append('\n');
        }
        for (Section section : collection.getSections()) {
            List<Poem> included = included(section, poems);
            if (included.isEmpty()) {
                continue;
            }
            if (!section.title().isBlank()) {
                out.append("## ").append(PoemExporter.escapeInline(section.title())).append("\n\n");
            }
            for (Poem poem : included) {
                out.append(poem.getTitle().isBlank()
                        ? "* * *\n\n"
                        : "### " + PoemExporter.escapeInline(poem.getTitle()) + "\n\n");
                out.append(PoemExporter.markdownVerse(poem.getBody())).append('\n');
            }
        }
        return out.toString().stripTrailing() + "\n";
    }

    static String text(Collection collection, Map<String, Poem> poems) {
        StringBuilder out = new StringBuilder();
        if (!collection.getTitle().isBlank()) {
            out.append(collection.getTitle()).append("\n\n");
        }
        if (!collection.getDescription().isBlank()) {
            out.append(collection.getDescription()).append("\n\n");
        }
        for (Section section : collection.getSections()) {
            List<Poem> included = included(section, poems);
            if (included.isEmpty()) {
                continue;
            }
            if (!section.title().isBlank()) {
                out.append("\n").append(section.title()).append("\n\n");
            }
            for (Poem poem : included) {
                out.append("\n");
                out.append(poem.getTitle().isBlank() ? "* * *" : poem.getTitle()).append("\n\n");
                out.append(poem.getBody().stripTrailing()).append("\n\n");
            }
        }
        return out.toString().strip() + "\n";
    }

    /** The section's poems that still exist and aren't in the trash, in order. */
    public static List<Poem> included(Section section, Map<String, Poem> poems) {
        return section.poemIds().stream()
                .map(poems::get)
                .filter(poem -> poem != null && !poem.isTrashed())
                .toList();
    }
}
