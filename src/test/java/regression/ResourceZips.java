package regression;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Checks the zip files a model module packages in its jar, such as the {@code data/<model>.zip} of the Python models.
 * <p>
 * Each zip must be readable with {@link ZipInputStream}, the reader that Core releases up to 1.3.24 use to extract
 * them on the user's machine. Some tools (for instance .NET {@code ZipArchive} when updating an entry) write wrong
 * sizes in the local headers while the central directory stays correct: the archive opens fine in any unzip program,
 * but those Core releases stop with "invalid entry size" and the model, together with every other Python model, is
 * disabled. This is what happened to MitochondrialDysfunction 1.0.2 and 1.1.0.
 */
public final class ResourceZips {

    private ResourceZips() {
    }

    /**
     * @param root folder to scan, usually the module's {@code target/classes}
     * @throws AssertionError listing every zip that {@link ZipInputStream} cannot read
     * @throws IOException if the folder cannot be walked
     */
    public static void checkReadable(Path root) throws IOException {
        if (!Files.isDirectory(root)) {
            return;
        }
        List<Path> zips;
        try (Stream<Path> files = Files.walk(root)) {
            zips = files.filter(p -> p.getFileName().toString().toLowerCase().endsWith(".zip"))
                    .sorted()
                    .collect(Collectors.toList());
        }
        List<String> failures = new ArrayList<>();
        byte[] buffer = new byte[1 << 16];
        for (Path zip : zips) {
            try (ZipInputStream zis = new ZipInputStream(new BufferedInputStream(Files.newInputStream(zip)))) {
                for (ZipEntry entry; (entry = zis.getNextEntry()) != null; ) {
                    while (zis.read(buffer) > 0) {
                        // read the whole entry: sizes and CRC are checked at its end
                    }
                }
            } catch (IOException ex) {
                failures.add(root.relativize(zip) + ": " + ex.getMessage());
            }
        }
        if (!failures.isEmpty()) {
            throw new AssertionError("Zip files that ZipInputStream cannot read (Core <= 1.3.24 would fail to extract "
                    + "them on a fresh installation). Rebuild them with java.util.zip (ZipFile -> ZipOutputStream), not "
                    + "with .NET or tools that update the archive in place:\n  " + String.join("\n  ", failures));
        }
    }
}
