package insilico.core.tools.utils;

import insilico.core.tools.utils.VegaFolders.VegaFolder;
import insilico.core.tools.utils.VegaFolders.VegaFile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Checks the layout of the local VEGA folders. Every test points {@value VegaFolders#ROOT_PROPERTY} at a temporary
 * folder, so the real {@code ~/vega} of the machine running the tests is never touched.
 */
class VegaFoldersTest {

    @TempDir
    Path temp;

    private Path root;
    private String previousProperty;

    @BeforeEach
    void pointRootToTemporaryFolder() {
        previousProperty = System.getProperty(VegaFolders.ROOT_PROPERTY);
        root = temp.resolve("vega-root");
        System.setProperty(VegaFolders.ROOT_PROPERTY, root.toString());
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
    void theSystemPropertyMovesTheRoot() {
        assertThat(VegaFolders.root()).isEqualTo(root.toAbsolutePath().normalize());
    }

    @Test
    void withoutOverrideTheRootIsVegaGuiInTheUserHome() {
        assumeTrue(System.getenv(VegaFolders.ROOT_ENV_VARIABLE) == null,
                VegaFolders.ROOT_ENV_VARIABLE + " is set on this machine");
        System.clearProperty(VegaFolders.ROOT_PROPERTY);
        assertThat(VegaFolders.root())
                .isEqualTo(Paths.get(System.getProperty("user.home"), "vega-gui").toAbsolutePath().normalize());
    }

    @Test
    void everyFolderIsUnderTheRoot() {
        Path normalizedRoot = VegaFolders.root();
        for (VegaFolder folder : VegaFolder.values()) {
            assertThat(VegaFolders.get(folder).getParent()).isEqualTo(normalizedRoot);
        }
        assertThat(VegaFolders.pythonEnv("VEGA_global_V4"))
                .isEqualTo(normalizedRoot.resolve("python").resolve("VEGA_global_V4"));
        assertThat(VegaFolders.condaEnv("VEGA_cddd_V2"))
                .isEqualTo(normalizedRoot.resolve("conda").resolve("envs").resolve("VEGA_cddd_V2"));
        assertThat(VegaFolders.model("dili-bayer"))
                .isEqualTo(normalizedRoot.resolve("models").resolve("dili-bayer"));
        assertThat(VegaFolders.cddd("cddd_1_1_0"))
                .isEqualTo(normalizedRoot.resolve("descriptors").resolve("cddd_1_1_0"));
    }

    @Test
    void namesThatEscapeTheirFolderAreRejected() {
        assertThatThrownBy(() -> VegaFolders.model("../conda")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> VegaFolders.cddd("../models")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> VegaFolders.pythonEnv("a/b")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> VegaFolders.pythonEnv("")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void ensureCreatesTheFolderAndCanBeRepeated() throws Exception {
        Path models = VegaFolders.ensure(VegaFolder.MODELS);
        assertThat(models).isDirectory();
        assertThat(VegaFolders.ensure(VegaFolder.MODELS)).isEqualTo(models);

        Path env = VegaFolders.ensure(VegaFolders.pythonEnv("test-env"));
        assertThat(env).isDirectory();
    }

    @Test
    void removeDeletesTheFolderWithItsContent() throws Exception {
        Path env = VegaFolders.ensure(VegaFolders.pythonEnv("test-env"));
        Files.writeString(env.resolve("python.exe"), "fake");

        VegaFolders.remove(VegaFolder.PYTHON_ENVS);

        assertThat(VegaFolders.get(VegaFolder.PYTHON_ENVS)).doesNotExist();
        // removing a folder that does not exist is not an error
        VegaFolders.remove(VegaFolder.PYTHON_ENVS);
    }

    @Test
    void pathsOutsideTheRootAreNeverCreatedOrDeleted() throws Exception {
        Path outside = Files.createDirectories(temp.resolve("outside"));
        Files.writeString(outside.resolve("keep.txt"), "keep");

        assertThatThrownBy(() -> VegaFolders.remove(outside)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> VegaFolders.ensure(temp.resolve("other"))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> VegaFolders.remove(VegaFolders.root())).isInstanceOf(IllegalArgumentException.class);

        assertThat(outside.resolve("keep.txt")).exists();
        assertThat(temp.resolve("other")).doesNotExist();
    }

    /** Fills the root with every folder and every file VEGA knows, the lock file included. */
    private void fillRoot() throws Exception {
        for (VegaFolder folder : VegaFolder.values()) {
            Files.writeString(VegaFolders.ensure(folder).resolve("content.txt"), "x");
        }
        for (VegaFile file : VegaFile.values()) {
            Files.writeString(VegaFolders.get(file), "x");
        }
    }

    @Test
    void removeAllDeletesEverythingOfVegaAndTheRoot() throws Exception {
        fillRoot();

        VegaFolders.removeAll();

        assertThat(VegaFolders.root()).doesNotExist();
    }

    @Test
    void removeAllNeverDeletesFilesItDoesNotKnow() throws Exception {
        fillRoot();
        Path userFile = VegaFolders.root().resolve("notes.txt");
        Files.writeString(userFile, "mine");

        VegaFolders.removeAll();

        assertThat(userFile).exists();
        for (VegaFolder folder : VegaFolder.values()) {
            assertThat(VegaFolders.get(folder)).doesNotExist();
        }
        for (VegaFile file : VegaFile.values()) {
            assertThat(VegaFolders.get(file)).doesNotExist();
        }
    }

    @Test
    void removeAllLeavesTheLockFileAndTheRootWhileTheCallerHoldsTheLock() throws Exception {
        fillRoot();

        try (VegaLock.Hold hold = VegaLock.acquire()) {
            VegaFolders.removeAll();
            assertThat(VegaFolders.get(VegaFile.LOCK)).exists();
            assertThat(VegaFolders.get(VegaFile.SETTINGS)).doesNotExist();
            assertThat(VegaFolders.get(VegaFolder.LOGS)).doesNotExist();
        }
        VegaFolders.removeAll();
        assertThat(VegaFolders.root()).doesNotExist();
    }
}
