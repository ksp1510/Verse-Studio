package com.versestudio.imports.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.versestudio.imports.DiaroFixtures;
import com.versestudio.poems.domain.PoemContent;
import com.versestudio.poems.domain.PoemStatus;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class DiaroBackupReaderTest {

    private final DiaroBackupReader reader = new DiaroBackupReader();

    @Test
    void readsEntriesWithFoldersAndTagsFromAZip() {
        List<DiaroBackupReader.Entry> entries = reader.read(DiaroFixtures.zip(DiaroFixtures.xml("x")));

        assertThat(entries).hasSize(6);
        DiaroBackupReader.Entry first = entries.getFirst();
        assertThat(first.uid()).isEqualTo("x-1");
        assertThat(first.date()).isEqualTo(Instant.ofEpochMilli(1690319671000L));
        assertThat(first.title()).isEqualTo(" x Coldness ");
        assertThat(first.text()).isEqualTo("Cold wind & rain\nThrough the night\n\nStill here");
        assertThat(first.folder()).isEqualTo("Posted");
        assertThat(first.tags()).containsExactly("Poems", "Posted");
        assertThat(entries.get(5).archived()).isTrue();
    }

    @Test
    void acceptsTheXmlOnItsOwn() {
        byte[] xml = DiaroFixtures.xml("x").getBytes(StandardCharsets.UTF_8);
        assertThat(reader.read(xml)).hasSize(6);
    }

    @Test
    void rejectsEncryptedBackups() {
        byte[] denc = "htQsCPmrAi64E+fr9CTs6mbjvXpiODtzRwEsJDfm".getBytes(StandardCharsets.US_ASCII);
        assertThatThrownBy(() -> reader.read(denc))
                .isInstanceOf(InvalidBackupException.class)
                .hasMessageContaining("unencrypted");
    }

    @Test
    void rejectsAZipWithoutTheDataFile() {
        byte[] zip = DiaroFixtures.zip("<data/>");
        byte[] renamed = new String(zip, StandardCharsets.ISO_8859_1)
                .replace("DiaroBackup.xml", "OtherBackup.xml")
                .getBytes(StandardCharsets.ISO_8859_1);
        assertThatThrownBy(() -> reader.read(renamed))
                .isInstanceOf(InvalidBackupException.class)
                .hasMessageContaining("no DiaroBackup.xml");
    }

    @Test
    void neverResolvesExternalEntities() {
        String xxe = """
                <?xml version="1.0"?>
                <!DOCTYPE data [<!ENTITY secret SYSTEM "file:///etc/passwd">]>
                <data><table name="diaro_entries"><r><uid>a</uid><text>&secret;</text></r></table></data>
                """;
        assertThatThrownBy(() -> reader.read(xxe.getBytes(StandardCharsets.UTF_8)))
                .isInstanceOf(InvalidBackupException.class);
    }

    @Test
    void classifiesEntries() {
        List<DiaroBackupReader.Entry> entries = reader.read(DiaroFixtures.zip(DiaroFixtures.xml("x")));
        assertThat(entries.stream().map(DiaroImportService::skipReason).toList()).containsExactly(
                null, null, null, "Empty entry", "Reads as prose, not a poem", "Archived in Diaro");
    }

    @Test
    void mapsAnEntryToPoemContent() {
        List<DiaroBackupReader.Entry> entries = reader.read(DiaroFixtures.zip(DiaroFixtures.xml("x")));

        PoemContent posted = DiaroImportService.toContent(entries.get(0));
        assertThat(posted.title()).isEqualTo("x Coldness");
        assertThat(posted.status()).isEqualTo(PoemStatus.FINISHED);
        assertThat(posted.tags()).containsExactly("posted");
        assertThat(posted.language()).isEqualTo("en");

        PoemContent gujarati = DiaroImportService.toContent(entries.get(1));
        assertThat(gujarati.title()).isEmpty();
        assertThat(gujarati.status()).isEqualTo(PoemStatus.DRAFT);
        assertThat(gujarati.tags()).containsExactly("love");
        assertThat(gujarati.language()).isEqualTo("gu");

        PoemContent hindi = DiaroImportService.toContent(entries.get(2));
        assertThat(hindi.language()).isEqualTo("hi");
        assertThat(hindi.tags()).containsExactly("not posted");
    }
}
