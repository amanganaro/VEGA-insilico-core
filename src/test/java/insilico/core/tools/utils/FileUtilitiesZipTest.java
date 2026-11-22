package insilico.core.tools.utils;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Checks {@link FileUtilities#extractFilesFromZip(String, String)} on archives that {@link ZipInputStream} cannot
 * read: the model zip of MitochondrialDysfunction 1.0.2 and 1.1.0 has wrong sizes in its local headers and a correct
 * central directory, and stopped every fresh installation with "invalid entry size".
 */
class FileUtilitiesZipTest {

    @TempDir
    Path temp;

    @Test
    void extractsAnArchiveWhoseLocalHeadersCarryWrongSizes() throws Exception {
        Path zip = temp.resolve("broken.zip");
        writeDeflatedZip(zip, "model/env.yml", "name: test\n", "model/app.py", "print('ok')\n");
        corruptFirstLocalHeaderSize(zip);

        // the defect reproduced: the stream reader stops on the first entry
        assertThatThrownBy(() -> readAllWithZipInputStream(zip))
                .isInstanceOf(java.util.zip.ZipException.class)
                .hasMessageContaining("invalid entry size");

        Path out = temp.resolve("out");
        FileUtilities.extractFilesFromZip(zip.toString(), out.toString());

        assertThat(out.resolve("model/env.yml")).hasContent("name: test\n");
        assertThat(out.resolve("model/app.py")).hasContent("print('ok')\n");
    }

    @Test
    void createsTheFoldersOfEntriesWithoutAFolderEntry() throws Exception {
        Path zip = temp.resolve("nofolders.zip");
        writeStoredZip(zip, "a/b/c.txt", "c");

        Path out = temp.resolve("out");
        FileUtilities.extractFilesFromZip(zip.toString(), out.toString());

        assertThat(out.resolve("a/b/c.txt")).hasContent("c");
    }

    @Test
    void rejectsEntriesPointingOutsideTheDestination() throws Exception {
        Path zip = temp.resolve("slip.zip");
        writeStoredZip(zip, "../evil.txt", "x");

        Path out = temp.resolve("out");
        assertThatThrownBy(() -> FileUtilities.extractFilesFromZip(zip.toString(), out.toString()))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("outside of the target dir");
        assertThat(temp.resolve("evil.txt")).doesNotExist();
    }

    /** Writes a zip with STORED entries, so that the sizes are in the local headers. Arguments: name, content, ... */
    private static void writeStoredZip(Path zip, String... namesAndContents) throws IOException {
        try (OutputStream os = Files.newOutputStream(zip); ZipOutputStream zos = new ZipOutputStream(os)) {
            for (int i = 0; i < namesAndContents.length; i += 2) {
                byte[] data = namesAndContents[i + 1].getBytes(StandardCharsets.UTF_8);
                CRC32 crc = new CRC32();
                crc.update(data);
                ZipEntry e = new ZipEntry(namesAndContents[i]);
                e.setMethod(ZipEntry.STORED);
                e.setSize(data.length);
                e.setCompressedSize(data.length);
                e.setCrc(crc.getValue());
                zos.putNextEntry(e);
                zos.write(data);
                zos.closeEntry();
            }
        }
    }

    /** Writes a zip with DEFLATED entries, the method of the real archive. Arguments: name, content, ... */
    private static void writeDeflatedZip(Path zip, String... namesAndContents) throws IOException {
        try (OutputStream os = Files.newOutputStream(zip); ZipOutputStream zos = new ZipOutputStream(os)) {
            for (int i = 0; i < namesAndContents.length; i += 2) {
                zos.putNextEntry(new ZipEntry(namesAndContents[i]));
                zos.write(namesAndContents[i + 1].getBytes(StandardCharsets.UTF_8));
                zos.closeEntry();
            }
        }
    }

    /**
     * Makes the first local header look like the ones of the broken model zip: no data descriptor (bit 3 of the flags
     * cleared) and a meaningless uncompressed size, while the central directory stays correct.
     */
    private static void corruptFirstLocalHeaderSize(Path zip) throws IOException {
        byte[] bytes = Files.readAllBytes(zip);
        ByteBuffer buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        assertThat(buffer.getInt(0)).isEqualTo(0x04034b50); // local file header signature
        buffer.putShort(6, (short) (buffer.getShort(6) & ~0x08)); // general purpose flags: no data descriptor
        buffer.putInt(18, 524308);       // compressed size
        buffer.putInt(22, 1613037576);   // uncompressed size, the value found in the real archive
        Files.write(zip, bytes);
    }

    private static void readAllWithZipInputStream(Path zip) throws IOException {
        byte[] buf = new byte[4096];
        try (ZipInputStream zis = new ZipInputStream(new BufferedInputStream(Files.newInputStream(zip)))) {
            while (zis.getNextEntry() != null) {
                while (zis.read(buf) > 0) {
                    // read everything
                }
            }
        }
    }
}
