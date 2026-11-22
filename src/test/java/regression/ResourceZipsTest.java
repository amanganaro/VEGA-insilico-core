package regression;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Checks that {@link ResourceZips} accepts sound zips and reports the ones with broken local headers. */
class ResourceZipsTest {

    @TempDir
    Path temp;

    @Test
    void acceptsSoundZipsAndFoldersWithoutZips() throws Exception {
        writeZip(temp.resolve("data/good.zip"));
        assertThatCode(() -> ResourceZips.checkReadable(temp)).doesNotThrowAnyException();
        assertThatCode(() -> ResourceZips.checkReadable(temp.resolve("missing"))).doesNotThrowAnyException();
    }

    @Test
    void reportsAZipWithWrongSizesInItsLocalHeaders() throws Exception {
        writeZip(temp.resolve("data/good.zip"));
        Path broken = temp.resolve("data/broken.zip");
        writeZip(broken);
        byte[] bytes = Files.readAllBytes(broken);
        ByteBuffer buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        buffer.putShort(6, (short) (buffer.getShort(6) & ~0x08)); // no data descriptor
        buffer.putInt(22, 1613037576);                              // meaningless uncompressed size
        Files.write(broken, bytes);

        assertThatThrownBy(() -> ResourceZips.checkReadable(temp))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("broken.zip")
                .hasMessageContaining("invalid entry size")
                .hasMessageNotContaining("good.zip");
    }

    private static void writeZip(Path zip) throws Exception {
        Files.createDirectories(zip.getParent());
        try (OutputStream os = Files.newOutputStream(zip); ZipOutputStream zos = new ZipOutputStream(os)) {
            zos.putNextEntry(new ZipEntry("model/app.py"));
            zos.write("print('ok')\n".getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
        }
    }
}
