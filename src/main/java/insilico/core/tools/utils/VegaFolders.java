package insilico.core.tools.utils;

import org.apache.commons.io.FileUtils;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * Single place that knows where VEGA keeps its files on the user's machine.
 * <p>
 * Everything lives under one root folder, {@code ~/vega-gui} by default, with one subfolder per kind of content (see
 * {@link VegaFolder}) and a few files directly in the root (see {@link VegaFile}): the user settings, the record of the
 * application that prepared the folder ({@link VegaInstallation}) and the lock that keeps two processes from
 * installing at the same time ({@link VegaLock}). The root can be moved with the system property {@value #ROOT_PROPERTY} or, if that is not set,
 * with the environment variable {@value #ROOT_ENV_VARIABLE}. This is useful when the user name contains a space, which
 * conda does not support, and in tests, which can work in a temporary folder.
 * <p>
 * The default is the same on every operating system and contains no space on purpose: the conda installers refuse
 * paths with spaces, which rules out folders such as {@code ~/Library/Application Support} on macOS. Its name is
 * deliberately different from the folders used by the VEGA releases before this layout ({@code ~/vega},
 * {@code vega-models}, {@code vega-padel}), so the two can be installed on the same machine without sharing files.
 * Those older folders are not managed here: they are removed by the uninstallation of the old releases.
 * <p>
 * The class has no state: the root is resolved again at every call, so a change of the system property takes effect
 * immediately. Every method that deletes something refuses to touch a path outside the root.
 */
public final class VegaFolders {

    /** System property that overrides the root folder. */
    public static final String ROOT_PROPERTY = "vega.home";

    /** Environment variable that overrides the root folder when {@value #ROOT_PROPERTY} is not set. */
    public static final String ROOT_ENV_VARIABLE = "VEGA_HOME";

    /** Name of the default root folder, created in the user home. */
    public static final String DEFAULT_ROOT_NAME = "vega-qsar";

    /** The subfolders of the root, each with its path relative to the root. */
    public enum VegaFolder {
        /** Application logs. */
        LOGS("logs"),
        /** The conda installation (Miniconda on Windows, Miniforge elsewhere); its environments are in {@code envs}. */
        CONDA("conda"),
        /** Python environments extracted from the conda-pack archives, one subfolder per environment. */
        PYTHON_ENVS("python"),
        /** Scripts and data files of the Python models, one subfolder per model. */
        MODELS("models"),
        /** Support files of the descriptors computed in Python, such as CDDD. */
        DESCRIPTORS("descriptors"),
        /** Files of the PaDEL descriptor service. */
        PADEL("padel"),
        /** Temporary files that can be deleted at any time. */
        TEMP("temp");

        private final String relativePath;

        VegaFolder(String relativePath) {
            this.relativePath = relativePath;
        }

        /** @return the path of this folder relative to the root */
        public String getRelativePath() {
            return relativePath;
        }
    }

    /** The files kept directly in the root, each with its name. */
    public enum VegaFile {
        /** Settings chosen by the user, read by the application at start-up. */
        SETTINGS("vega.cfg"),
        /** Which application version last prepared the root, see {@link VegaInstallation}. */
        VERSION("vega.properties"),
        /** Lock file that keeps two processes from installing in the root at the same time, see {@link VegaLock}. */
        LOCK(".vega-lock");

        private final String fileName;

        VegaFile(String fileName) {
            this.fileName = fileName;
        }

        /** @return the name of the file in the root */
        public String getFileName() {
            return fileName;
        }
    }

    private VegaFolders() {
    }

    /**
     * @return the absolute, normalized root folder: the value of {@value #ROOT_PROPERTY}, otherwise the value of
     * {@value #ROOT_ENV_VARIABLE}, otherwise {@code ~/vega-gui}. The folder is not created.
     */
    public static Path root() {
        String configured = System.getProperty(ROOT_PROPERTY);
        if (configured == null || configured.isBlank()) {
            configured = System.getenv(ROOT_ENV_VARIABLE);
        }
        Path root = (configured == null || configured.isBlank())
                ? Paths.get(System.getProperty("user.home"), DEFAULT_ROOT_NAME)
                : Paths.get(configured.trim());
        return root.toAbsolutePath().normalize();
    }

    /**
     * @param folder the subfolder
     * @return its absolute path; the folder is not created
     */
    public static Path get(VegaFolder folder) {
        return root().resolve(folder.getRelativePath());
    }

    /**
     * @param file a file of the root
     * @return its absolute path; neither the file nor the root is created
     */
    public static Path get(VegaFile file) {
        return root().resolve(file.getFileName());
    }

    /**
     * @param envName name of the environment
     * @return the folder of a Python environment extracted from a conda-pack archive
     */
    public static Path pythonEnv(String envName) {
        return child(get(VegaFolder.PYTHON_ENVS), envName);
    }

    /**
     * @param envName name of the environment
     * @return the folder of an environment created by the conda installation of VEGA
     */
    public static Path condaEnv(String envName) {
        return child(get(VegaFolder.CONDA).resolve("envs"), envName);
    }

    /**
     * @param modelReferenceName the reference name of a Python model, the same used for its resource zip
     * @return the folder holding the script and the data files of that model
     */
    public static Path model(String modelReferenceName) {
        return child(get(VegaFolder.MODELS), modelReferenceName);
    }

    /**
     * @param cdddReferenceName the versioned name of the CDDD calculator ({@code cddd_1_1_0}), the same used for its
     *                          resource zip
     * @return the folder holding the scripts and the trained encoder of that CDDD version
     */
    public static Path cddd(String cdddReferenceName) {
        return child(get(VegaFolder.DESCRIPTORS), cdddReferenceName);
    }

    /**
     * Creates the subfolder if it does not exist yet.
     *
     * @param folder the subfolder
     * @return its absolute path
     * @throws IOException if the folder cannot be created
     */
    public static Path ensure(VegaFolder folder) throws IOException {
        return ensure(get(folder));
    }

    /**
     * Creates a folder, and its parents, if it does not exist yet. Meant for the paths returned by this class, such
     * as {@link #pythonEnv(String)} or {@link #model(String)}.
     *
     * @param path the folder, which must be under the root
     * @return the same path, absolute and normalized
     * @throws IOException if the folder cannot be created
     * @throws IllegalArgumentException if the path is not under the root
     */
    public static Path ensure(Path path) throws IOException {
        Path checked = requireUnderRoot(path);
        Files.createDirectories(checked);
        return checked;
    }

    /**
     * Deletes a subfolder with everything it contains. Nothing happens if it does not exist.
     *
     * @param folder the subfolder
     * @throws IOException if the folder cannot be deleted
     */
    public static void remove(VegaFolder folder) throws IOException {
        remove(get(folder));
    }

    /**
     * Deletes a folder with everything it contains. Nothing happens if it does not exist.
     *
     * @param path the folder, which must be under the root and cannot be the root itself
     * @throws IOException if the folder cannot be deleted
     * @throws IllegalArgumentException if the path is not under the root, or is the root
     */
    public static void remove(Path path) throws IOException {
        Path checked = requireUnderRoot(path);
        if (checked.equals(root())) {
            throw new IllegalArgumentException("Refusing to delete the VEGA root folder with remove(): use removeAll()");
        }
        if (Files.exists(checked)) {
            // commons-io directly, not FileUtilities: that class has a logger, and loading it after the logging has
            // been shut down (as the uninstallation does before deleting the logs) would start log4j again and reopen
            // the log file
            FileUtils.deleteDirectory(checked.toFile());
        }
    }

    /**
     * Deletes everything VEGA keeps on the user's machine, as an uninstallation does: every {@link VegaFolder}, logs
     * included, and every {@link VegaFile}, settings included.
     * <p>
     * Only what VEGA knows is deleted, never other files a user may have put in the root, which matters when the root
     * has been moved to a folder that holds something else. The root itself is deleted when nothing else is left.
     * <p>
     * The content is deleted holding {@link VegaLock}, so that no other process is installing meanwhile. The lock file
     * and the root are deleted after the lock is released, and only if this thread holds no other hold on it. The
     * caller must stop logging first, since the log file is deleted too; if it acquires the lock before doing so (to
     * be able to log while waiting for it), it must release it before calling this method, or the lock file and the
     * root are left in place.
     * <p>
     * Deletion goes on after a failure, so that as much as possible is removed; the first failure is then thrown.
     *
     * @throws IOException if something cannot be deleted
     */
    public static void removeAll() throws IOException {
        IOException failure = null;
        try (VegaLock.Hold ignored = VegaLock.acquire()) {
            for (VegaFolder folder : VegaFolder.values()) {
                try {
                    remove(folder);
                } catch (IOException ex) {
                    failure = failure == null ? ex : failure;
                }
            }
            for (VegaFile file : VegaFile.values()) {
                if (file != VegaFile.LOCK) {
                    try {
                        Files.deleteIfExists(get(file));
                    } catch (IOException ex) {
                        failure = failure == null ? ex : failure;
                    }
                }
            }
        }
        if (!VegaLock.isHeldByCurrentThread()) {
            Path root = root();
            try {
                Files.deleteIfExists(get(VegaFile.LOCK));
                if (Files.isDirectory(root)) {
                    try (var content = Files.list(root)) {
                        if (content.findAny().isEmpty()) {
                            Files.delete(root);
                        }
                    }
                }
            } catch (IOException ex) {
                failure = failure == null ? ex : failure;
            }
        }
        if (failure != null) {
            throw failure;
        }
    }

    /**
     * Resolves a single path component under a parent, rejecting names that would escape it (separators, "..").
     */
    private static Path child(Path parent, String name) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Empty folder name");
        }
        Path resolved = parent.resolve(name).normalize();
        if (!parent.equals(resolved.getParent())) {
            throw new IllegalArgumentException("Invalid folder name: " + name);
        }
        return resolved;
    }

    /**
     * @param path a path that must be inside the root (or the root itself)
     * @return the path, absolute and normalized
     * @throws IllegalArgumentException if it is outside the root
     */
    private static Path requireUnderRoot(Path path) {
        Path checked = path.toAbsolutePath().normalize();
        if (!checked.startsWith(root())) {
            throw new IllegalArgumentException("Path " + checked + " is outside the VEGA root folder " + root());
        }
        return checked;
    }
}
