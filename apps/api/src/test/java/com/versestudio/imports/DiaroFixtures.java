package com.versestudio.imports;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** A small Diaro backup in the app's real export format. */
public final class DiaroFixtures {

    private DiaroFixtures() {
    }

    public static String xml(String marker) {
        return """
                <?xml version="1.0" encoding="UTF-8"?>
                <data version="2">
                <table name="diaro_folders">
                  <r><uid>f-posted</uid><title>Posted</title><color>#F44336</color><pattern></pattern></r>
                  <r><uid>f-not</uid><title>Not Posted</title><color>#2196F3</color><pattern></pattern></r>
                </table>
                <table name="diaro_tags">
                  <r><uid>t-poems</uid><title>Poems</title></r>
                  <r><uid>t-posted</uid><title>Posted</title></r>
                  <r><uid>t-love</uid><title>Love</title></r>
                </table>
                <table name="diaro_locations"></table>
                <table name="diaro_attachments"></table>
                <table name="diaro_entries">
                  <r><uid>%1$s-1</uid><date>1690319671000</date><archived>0</archived><title> %1$s Coldness </title>
                     <folder_uid>f-posted</folder_uid><tags>,t-poems,t-posted,</tags>
                     <text>Cold wind &amp; rain
                Through the night

                Still here</text></r>
                  <r><uid>%1$s-2</uid><date>1696550400000</date><archived>0</archived><title></title>
                     <folder_uid></folder_uid><tags>,t-poems,t-love,</tags>
                     <text>%1$s ક્ષિતિજ પર તું દેખાય છે
                પણ ઘણા પ્રયત્નો</text></r>
                  <r><uid>%1$s-3</uid><date>1778630400000</date><archived>0</archived><title>%1$s ख़ुद को खोकर</title>
                     <folder_uid>f-not</folder_uid><tags></tags><text>ख़ुद को खोकर
                तुझे पाया</text></r>
                  <r><uid>%1$s-4</uid><date>1762214400000</date><archived>0</archived><title>%1$s The first</title>
                     <folder_uid></folder_uid><tags></tags><text></text></r>
                  <r><uid>%1$s-5</uid><date>1718841600000</date><archived>0</archived><title></title>
                     <folder_uid></folder_uid><tags></tags>
                     <text>%1$s %2$s</text></r>
                  <r><uid>%1$s-6</uid><date>1718841600000</date><archived>1</archived><title>%1$s Gone</title>
                     <folder_uid></folder_uid><tags></tags><text>short line</text></r>
                </table>
                </data>
                """.formatted(marker, "It's not that I'm giving excuses for what I did, but the warmth I got from you "
                        .repeat(3));
    }

    public static byte[] zip(String xml) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
            zip.putNextEntry(new ZipEntry("DiaroBackup.xml"));
            zip.write(xml.getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
            zip.putNextEntry(new ZipEntry("media/photo/demo.jpg"));
            zip.write(new byte[] {(byte) 0xFF, (byte) 0xD8});
            zip.closeEntry();
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
        return bytes.toByteArray();
    }
}
