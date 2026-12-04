package com.versestudio.imports.application;

import com.versestudio.common.audit.AuditLogService;
import com.versestudio.poems.application.PoemService;
import com.versestudio.poems.domain.Poem;
import com.versestudio.poems.domain.PoemContent;
import com.versestudio.poems.domain.PoemStatus;
import com.versestudio.poems.domain.PoemText;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;

/**
 * Turns Diaro journal entries into poems.
 *
 * <ul>
 *   <li>Skipped: empty entries, entries archived in Diaro, and prose (long lines
 *       read as journal notes, not verse).</li>
 *   <li>Already imported: an earlier import created a poem from this entry,
 *       even if it has since been edited or trashed; it is left untouched.</li>
 *   <li>Imported: title and text as written, the Diaro date as {@code writtenAt},
 *       Diaro tags and folder as tags (without the redundant "poems" tag),
 *       FINISHED if marked "posted" else DRAFT, and the language from the script.</li>
 * </ul>
 *
 * A dry run returns the same report without saving anything.
 */
@Service
public class DiaroImportService {

    public static final String SOURCE = "diaro";

    /** Average characters per non-blank line above which an entry reads as prose. */
    static final int PROSE_LINE_LENGTH = 150;
    static final int MAX_TITLE = 200;
    static final int MAX_BODY = 100_000;
    private static final Set<String> REDUNDANT_TAGS = Set.of("poems", "poem", "poetry");

    public enum Action { IMPORT, ALREADY_IMPORTED, SKIP }

    public record Item(
            String sourceId,
            String title,
            String excerpt,
            Instant writtenAt,
            String language,
            PoemStatus status,
            List<String> tags,
            Action action,
            String reason,
            String poemId) {
    }

    public record Report(boolean dryRun, int imported, int alreadyImported, int skipped, List<Item> items) {
    }

    private final DiaroBackupReader reader;
    private final PoemService poems;
    private final AuditLogService audit;
    private final Clock clock;

    public DiaroImportService(DiaroBackupReader reader, PoemService poems, AuditLogService audit, Clock clock) {
        this.reader = reader;
        this.poems = poems;
        this.audit = audit;
        this.clock = clock;
    }

    public Report importBackup(String userId, byte[] file, boolean dryRun) {
        List<DiaroBackupReader.Entry> entries = new ArrayList<>(reader.read(file));
        entries.sort(Comparator.comparing(DiaroBackupReader.Entry::date,
                Comparator.nullsLast(Comparator.naturalOrder())));
        Map<String, String> existing = poems.importedPoemIds(userId, SOURCE);

        List<Item> items = new ArrayList<>(entries.size());
        int imported = 0;
        int already = 0;
        int skipped = 0;
        for (DiaroBackupReader.Entry entry : entries) {
            PoemContent content = toContent(entry);
            Instant writtenAt = entry.date() != null ? entry.date() : Instant.now(clock);
            String skipReason = skipReason(entry);

            Action action;
            String reason = null;
            String poemId = existing.get(entry.uid());
            if (poemId != null) {
                action = Action.ALREADY_IMPORTED;
                already++;
            } else if (skipReason != null) {
                action = Action.SKIP;
                reason = skipReason;
                skipped++;
            } else {
                action = Action.IMPORT;
                imported++;
                if (!dryRun) {
                    Poem poem = poems.importPoem(userId, content, writtenAt, SOURCE, entry.uid());
                    poemId = poem.getId();
                }
            }
            items.add(new Item(entry.uid(), content.title(), PoemText.excerpt(content.body()), writtenAt,
                    content.language(), content.status(), content.tags(), action, reason, poemId));
        }

        if (!dryRun && imported > 0) {
            audit.record(userId, "poems.imported", "poem", null,
                    Map.of("source", SOURCE, "count", String.valueOf(imported)));
        }
        return new Report(dryRun, imported, already, skipped, items);
    }

    static String skipReason(DiaroBackupReader.Entry entry) {
        if (entry.archived()) {
            return "Archived in Diaro";
        }
        List<String> lines = entry.text().lines().filter(line -> !line.isBlank()).toList();
        if (lines.isEmpty()) {
            return "Empty entry";
        }
        double averageLength = lines.stream().mapToInt(line -> line.strip().length()).average().orElse(0);
        if (averageLength > PROSE_LINE_LENGTH) {
            return "Reads as prose, not a poem";
        }
        if (entry.text().length() > MAX_BODY) {
            return "Longer than a poem can be (" + MAX_BODY + " characters)";
        }
        return null;
    }

    static PoemContent toContent(DiaroBackupReader.Entry entry) {
        String title = entry.title().strip();
        if (title.length() > MAX_TITLE) {
            title = title.substring(0, MAX_TITLE);
        }
        List<String> tags = new ArrayList<>();
        entry.tags().stream()
                .filter(tag -> !REDUNDANT_TAGS.contains(tag.strip().toLowerCase(Locale.ROOT)))
                .forEach(tags::add);
        if (entry.folder() != null) {
            tags.add(entry.folder());
        }
        boolean posted = tags.stream().anyMatch(tag -> tag.strip().equalsIgnoreCase("posted"));
        return new PoemContent(title, stripTrailingBlankLines(entry.text()), detectLanguage(title + "\n" + entry.text()),
                posted ? PoemStatus.FINISHED : PoemStatus.DRAFT, tags.stream().limit(20).toList());
    }

    /** The script with the most letters decides: Gujarati, Devanagari (Hindi), else English. */
    static String detectLanguage(String text) {
        int gujarati = 0;
        int devanagari = 0;
        int latin = 0;
        for (int i = 0; i < text.length(); ) {
            int cp = text.codePointAt(i);
            Character.UnicodeScript script = Character.UnicodeScript.of(cp);
            if (script == Character.UnicodeScript.GUJARATI) {
                gujarati++;
            } else if (script == Character.UnicodeScript.DEVANAGARI) {
                devanagari++;
            } else if (script == Character.UnicodeScript.LATIN && Character.isLetter(cp)) {
                latin++;
            }
            i += Character.charCount(cp);
        }
        if (gujarati > 0 && gujarati >= devanagari && gujarati >= latin) {
            return "gu";
        }
        if (devanagari > 0 && devanagari >= latin) {
            return "hi";
        }
        return latin > 0 ? "en" : null;
    }

    private static String stripTrailingBlankLines(String text) {
        return text.replace("\r\n", "\n").replace('\r', '\n').stripTrailing();
    }
}
