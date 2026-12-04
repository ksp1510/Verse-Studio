package com.versestudio.imports.application;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;
import org.springframework.stereotype.Component;

/**
 * Reads a Diaro backup: the {@code .zip} the app exports (DiaroBackup.xml plus
 * optional media) or the XML file on its own. Encrypted backups ({@code .denc})
 * are rejected because their key format is undocumented.
 *
 * <p>The XML is a list of {@code <table name="...">} elements whose {@code <r>}
 * rows hold one child element per column. The file is untrusted input: DTDs and
 * external entities are disabled, and the XML is limited to {@link #MAX_XML_BYTES}
 * after decompression.
 */
@Component
public class DiaroBackupReader {

    static final long MAX_XML_BYTES = 32L * 1024 * 1024;
    static final int MAX_ROWS = 50_000;
    private static final String XML_ENTRY = "DiaroBackup.xml";

    public record Entry(
            String uid,
            Instant date,
            String title,
            String text,
            String folder,
            List<String> tags,
            boolean archived) {
    }

    public List<Entry> read(byte[] file) {
        if (file.length >= 2 && file[0] == 'P' && file[1] == 'K') {
            return parse(xmlFromZip(file));
        }
        if (looksLikeXml(file)) {
            return parse(file);
        }
        throw new InvalidBackupException(
                "That isn't a Diaro backup. Export an unencrypted backup (.zip) from Diaro and upload that.");
    }

    private static boolean looksLikeXml(byte[] file) {
        int i = 0;
        if (file.length >= 3 && (file[0] & 0xFF) == 0xEF && (file[1] & 0xFF) == 0xBB && (file[2] & 0xFF) == 0xBF) {
            i = 3; // UTF-8 byte order mark
        }
        while (i < file.length && Character.isWhitespace(file[i])) {
            i++;
        }
        return i < file.length && file[i] == '<';
    }

    private static byte[] xmlFromZip(byte[] file) {
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(file))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                String name = entry.getName();
                if (!entry.isDirectory() && (name.equals(XML_ENTRY) || name.endsWith("/" + XML_ENTRY))) {
                    return readLimited(zip);
                }
            }
        } catch (IOException ex) {
            throw new InvalidBackupException("The backup file is damaged and couldn't be opened.");
        }
        throw new InvalidBackupException(
                "This zip has no DiaroBackup.xml. If you made an encrypted backup, export one without encryption.");
    }

    private static byte[] readLimited(InputStream in) throws IOException {
        byte[] data = in.readNBytes((int) MAX_XML_BYTES + 1);
        if (data.length > MAX_XML_BYTES) {
            throw new InvalidBackupException("The backup is too large to import.");
        }
        return data;
    }

    private static List<Entry> parse(byte[] xml) {
        if (xml.length > MAX_XML_BYTES) {
            throw new InvalidBackupException("The backup is too large to import.");
        }
        Map<String, List<Map<String, String>>> tables = readTables(xml);

        Map<String, String> folders = titlesByUid(tables.get("diaro_folders"));
        Map<String, String> tags = titlesByUid(tables.get("diaro_tags"));
        List<Map<String, String>> rows = tables.get("diaro_entries");
        if (rows == null) {
            throw new InvalidBackupException("This file has no Diaro entries.");
        }

        List<Entry> entries = new ArrayList<>(rows.size());
        for (Map<String, String> row : rows) {
            String uid = row.getOrDefault("uid", "").strip();
            if (uid.isEmpty()) {
                continue;
            }
            List<String> entryTags = Arrays.stream(row.getOrDefault("tags", "").split(","))
                    .map(String::strip)
                    .filter(tagUid -> !tagUid.isEmpty())
                    .map(tags::get)
                    .filter(Objects::nonNull)
                    .toList();
            entries.add(new Entry(
                    uid,
                    parseDate(row.get("date")),
                    row.getOrDefault("title", ""),
                    row.getOrDefault("text", ""),
                    folders.get(row.getOrDefault("folder_uid", "")),
                    entryTags,
                    "1".equals(row.get("archived"))));
        }
        return entries;
    }

    private static Map<String, String> titlesByUid(List<Map<String, String>> rows) {
        Map<String, String> titles = new HashMap<>();
        if (rows != null) {
            for (Map<String, String> row : rows) {
                String title = row.getOrDefault("title", "").strip();
                if (row.containsKey("uid") && !title.isEmpty()) {
                    titles.put(row.get("uid"), title);
                }
            }
        }
        return titles;
    }

    /** Diaro stores milliseconds since the epoch. */
    private static Instant parseDate(String value) {
        try {
            return value == null || value.isBlank() ? null : Instant.ofEpochMilli(Long.parseLong(value.strip()));
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static Map<String, List<Map<String, String>>> readTables(byte[] xml) {
        XMLInputFactory factory = XMLInputFactory.newFactory();
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        factory.setProperty(XMLInputFactory.IS_COALESCING, true);

        Map<String, List<Map<String, String>>> tables = new HashMap<>();
        int rowCount = 0;
        XMLStreamReader reader = null;
        try {
            reader = factory.createXMLStreamReader(new ByteArrayInputStream(xml));
            List<Map<String, String>> table = null;
            Map<String, String> row = null;
            String column = null;
            StringBuilder value = new StringBuilder();

            while (reader.hasNext()) {
                int event = reader.next();
                if (event == XMLStreamConstants.START_ELEMENT) {
                    String name = reader.getLocalName();
                    if (name.equals("table")) {
                        table = tables.computeIfAbsent(String.valueOf(reader.getAttributeValue(null, "name")),
                                key -> new ArrayList<>());
                    } else if (name.equals("r") && table != null) {
                        if (++rowCount > MAX_ROWS) {
                            throw new InvalidBackupException("The backup has too many entries to import at once.");
                        }
                        row = new HashMap<>();
                    } else if (row != null) {
                        column = name;
                        value.setLength(0);
                    }
                } else if ((event == XMLStreamConstants.CHARACTERS || event == XMLStreamConstants.CDATA)
                        && column != null) {
                    value.append(reader.getText());
                } else if (event == XMLStreamConstants.END_ELEMENT) {
                    String name = reader.getLocalName();
                    if (column != null && name.equals(column)) {
                        row.put(column, value.toString());
                        column = null;
                    } else if (name.equals("r") && row != null) {
                        table.add(row);
                        row = null;
                    } else if (name.equals("table")) {
                        table = null;
                    }
                }
            }
        } catch (XMLStreamException ex) {
            throw new InvalidBackupException("The backup's data file couldn't be read.");
        } finally {
            if (reader != null) {
                try {
                    reader.close();
                } catch (XMLStreamException ignored) {
                    // nothing to release beyond the in-memory stream
                }
            }
        }
        return tables;
    }
}
