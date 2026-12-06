package insilico.core.tools.utils;

import insilico.core.tools.utils.VegaFolders.VegaFile;
import insilico.core.tools.utils.VegaFolders.VegaFolder;
import insilico.core.tools.utils.VegaInstallation.Change;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Checks the record of the application that prepared the VEGA root. Every test points
 * {@value VegaFolders#ROOT_PROPERTY} at a temporary folder, so the real root of the machine is never touched.
 */
class VegaInstallationTest {

    @TempDir
    Path temp;

    private String previousProperty;

    @BeforeEach
    void pointRootToTemporaryFolder() throws Exception {
        previousProperty = System.getProperty(VegaFolders.ROOT_PROPERTY);
        System.setProperty(VegaFolders.ROOT_PROPERTY, temp.resolve("vega-root").toString());
        for (VegaFolder folder : new VegaFolder[]{VegaFolder.MODELS, VegaFolder.DESCRIPTORS, VegaFolder.PYTHON_ENVS,
                VegaFolder.CONDA, VegaFolder.LOGS}) {
            Files.writeString(VegaFolders.ensure(folder).resolve("content.txt"), "x");
        }
    }

    @AfterEach
    void restoreProperty() {
        if (previousProperty == null) {
            System.clearProperty(VegaFolders.ROOT_PROPERTY);
        } else {
            System.setProperty(VegaFolders.ROOT_PROPERTY, previousProperty);
        }
    }

    @Test
    void withoutRecordTheModelFilesAreDiscardedAndTheEnvironmentsKept() {
        Change change = VegaInstallation.update("VEGA", "1.2.9", "win-x64");

        assertThat(change.changed()).isTrue();
        assertThat(change.recorded()).isTrue();
        assertThat(change.previousVersion()).isNull();
        assertThat(change.discarded()).containsExactly(VegaFolder.MODELS, VegaFolder.DESCRIPTORS);
        assertThat(VegaFolders.get(VegaFolder.MODELS)).doesNotExist();
        assertThat(VegaFolders.get(VegaFolder.DESCRIPTORS)).doesNotExist();
        assertThat(VegaFolders.get(VegaFolder.PYTHON_ENVS).resolve("content.txt")).exists();
        assertThat(VegaFolders.get(VegaFolder.CONDA).resolve("content.txt")).exists();
        assertThat(VegaFolders.get(VegaFolder.LOGS).resolve("content.txt")).exists();

        Properties recorded = VegaInstallation.read();
        assertThat(recorded).isNotNull();
        assertThat(recorded.getProperty(VegaInstallation.KEY_APP_NAME)).isEqualTo("VEGA");
        assertThat(recorded.getProperty(VegaInstallation.KEY_APP_VERSION)).isEqualTo("1.2.9");
        assertThat(recorded.getProperty(VegaInstallation.KEY_APP_VARIANT)).isEqualTo("win-x64");
        assertThat(recorded.getProperty(VegaInstallation.KEY_CORE_VERSION)).isNotBlank();
        assertThat(recorded.getProperty(VegaInstallation.KEY_INSTALLED)).isNotBlank();
        assertThat(recorded.getProperty(VegaInstallation.KEY_UPDATED)).isNotBlank();
    }

    @Test
    void theSameVersionTouchesNothing() throws Exception {
        VegaInstallation.update("VEGA", "1.2.9", "win-x64");
        Files.writeString(VegaFolders.ensure(VegaFolder.MODELS).resolve("content.txt"), "x");
        String before = Files.readString(VegaFolders.get(VegaFile.VERSION));

        Change change = VegaInstallation.update("VEGA", "1.2.9", "win-x64");

        assertThat(change.changed()).isFalse();
        assertThat(change.discarded()).isEmpty();
        assertThat(VegaFolders.get(VegaFolder.MODELS).resolve("content.txt")).exists();
        assertThat(Files.readString(VegaFolders.get(VegaFile.VERSION))).isEqualTo(before);
    }

    @Test
    void anotherVersionOrVariantDiscardsTheModelFilesAndKeepsTheInstallationDate() throws Exception {
        VegaInstallation.update("VEGA", "1.2.9", "win-x64");
        String installed = VegaInstallation.read().getProperty(VegaInstallation.KEY_INSTALLED);

        Files.writeString(VegaFolders.ensure(VegaFolder.MODELS).resolve("content.txt"), "x");
        Change newVersion = VegaInstallation.update("VEGA", "1.3.0", "win-x64");
        assertThat(newVersion.changed()).isTrue();
        assertThat(newVersion.previousVersion()).isEqualTo("1.2.9");
        assertThat(newVersion.discarded()).containsExactly(VegaFolder.MODELS);
        assertThat(VegaFolders.get(VegaFolder.MODELS)).doesNotExist();

        Files.writeString(VegaFolders.ensure(VegaFolder.MODELS).resolve("content.txt"), "x");
        Change newVariant = VegaInstallation.update("VEGA", "1.3.0", "generic");
        assertThat(newVariant.changed()).isTrue();
        assertThat(newVariant.previousVariant()).isEqualTo("win-x64");
        assertThat(VegaFolders.get(VegaFolder.MODELS)).doesNotExist();

        assertThat(VegaInstallation.read().getProperty(VegaInstallation.KEY_INSTALLED)).isEqualTo(installed);
        assertThat(VegaFolders.get(VegaFolder.PYTHON_ENVS).resolve("content.txt")).exists();
    }

    @Test
    void anUnreadableRecordCountsAsMissing() throws Exception {
        Files.writeString(VegaFolders.get(VegaFile.VERSION), "app.version=\\u12\n", StandardCharsets.ISO_8859_1);
        assertThat(VegaInstallation.read()).isNull();

        Change change = VegaInstallation.update("VEGA", "1.2.9", "win-x64");

        assertThat(change.changed()).isTrue();
        assertThat(change.recorded()).isTrue();
        assertThat(VegaInstallation.read().getProperty(VegaInstallation.KEY_APP_VERSION)).isEqualTo("1.2.9");
    }

    @Test
    void valuesAreEscapedAndReadBack() throws Exception {
        VegaInstallation.update("VEGA in silico = platform", "1.2.9 #b", "win-x64");
        Properties recorded = VegaInstallation.read();
        assertThat(recorded.getProperty(VegaInstallation.KEY_APP_NAME)).isEqualTo("VEGA in silico = platform");
        assertThat(recorded.getProperty(VegaInstallation.KEY_APP_VERSION)).isEqualTo("1.2.9 #b");
    }

    @Test
    void aFolderInUseIsKeptWholeAndTheVersionIsNotRecorded() throws Exception {
        assumeTrue(System.getProperty("os.name").toLowerCase().contains("win"),
                "only Windows refuses to move a folder holding an open file");
        Path inUse = VegaFolders.get(VegaFolder.MODELS).resolve("content.txt");
        try (FileChannel open = FileChannel.open(inUse, StandardOpenOption.READ)) {
            Change change = VegaInstallation.update("VEGA", "1.2.9", "win-x64");

            assertThat(change.recorded()).isFalse();
            assertThat(change.discarded()).doesNotContain(VegaFolder.MODELS);
            assertThat(inUse).exists();
            assertThat(VegaInstallation.read()).isNull();
        }
        Change retry = VegaInstallation.update("VEGA", "1.2.9", "win-x64");
        assertThat(retry.changed()).isTrue();
        assertThat(retry.recorded()).isTrue();
        assertThat(VegaFolders.get(VegaFolder.MODELS)).doesNotExist();
    }
}
