package insilico.core.tools.utils;

import insilico.core.exception.InitFailureException;
import insilico.core.tools.utils.VegaFolders.VegaFile;
import insilico.core.tools.utils.VegaFolders.VegaFolder;
import insilico.core.version.InsilicoInfo;
import lombok.extern.slf4j.Slf4j;

import java.io.IOException;
import java.io.Reader;
import java.io.StringWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;
import java.util.function.Consumer;
import java.util.stream.Stream;

/**
 * Records in the VEGA root folder which application prepared it, in {@link VegaFile#VERSION}, and cleans the files
 * that depend on the application version when that version changes.
 * <p>
 * The files extracted from the application jar ({@link VegaFolder#MODELS} and {@link VegaFolder#DESCRIPTORS}: scripts
 * and data of the Python models and of the CDDD descriptors) are extracted only when their folder is missing, so a new
 * release shipping a different archive under the same name would keep using the old files. When the application
 * version or build variant differs from the recorded one, those two folders are discarded, to be extracted again by
 * the models. They are small. The Python environments ({@link VegaFolder#PYTHON_ENVS}, {@link VegaFolder#CONDA}) are
 * never touched here: they are large, and an environment that changes gets a new name. A missing or unreadable file
 * counts as a change, so a root prepared before this file existed is cleaned once.
 * <p>
 * {@link #update} must be called by the application at start-up, before any model extracts files or starts Python.
 * It never makes the start-up fail: problems are logged.
 */
@Slf4j
public final class VegaInstallation {

    /** Key of the application name. */
    public static final String KEY_APP_NAME = "app.name";
    /** Key of the application version. */
    public static final String KEY_APP_VERSION = "app.version";
    /** Key of the build variant of the application. */
    public static final String KEY_APP_VARIANT = "app.variant";
    /** Key of the version of this library. */
    public static final String KEY_CORE_VERSION = "core.version";
    /** Key of the date the root was first recorded. */
    public static final String KEY_INSTALLED = "installed";
    /** Key of the date the recorded version last changed. */
    public static final String KEY_UPDATED = "updated";

    /** Folders whose content depends on the application version, discarded when it changes. */
    private static final List<VegaFolder> VERSION_DEPENDENT = List.of(VegaFolder.MODELS, VegaFolder.DESCRIPTORS);

    /** Infix of the folders moved to {@link VegaFolder#TEMP} to be deleted. */
    private static final String DISCARDED_INFIX = "-discarded-";

    private VegaInstallation() {
    }

    /**
     * What {@link #update} found and did.
     *
     * @param previousVersion the recorded application version, null if there was no readable file
     * @param previousVariant the recorded build variant, null if there was no readable file
     * @param changed         true if the version or the variant differed from the recorded ones, or nothing was recorded
     * @param discarded       the folders that were discarded
     * @param recorded        true if the file now records the running application; false if a folder could not be
     *                        discarded, so that the next start-up tries again
     */
    public record Change(String previousVersion, String previousVariant, boolean changed, List<VegaFolder> discarded,
                         boolean recorded) {
    }

    /**
     * Compares the running application with the recorded one and, if they differ, discards the version-dependent
     * folders and records the running application. Holds {@link VegaLock} for the whole time.
     *
     * @param appName    name of the application
     * @param appVersion version of the application
     * @param variant    build variant of the application
     * @return what was found and done
     */
    public static Change update(String appName, String appVersion, String variant) {
        return update(appName, appVersion, variant, null);
    }

    /**
     * As {@link #update(String, String, String)}, telling {@code onWait} when another process holds the lock, so that
     * the application can show it.
     *
     * @param appName    name of the application
     * @param appVersion version of the application
     * @param variant    build variant of the application
     * @param onWait     receives a message for the user before waiting for the lock; may be null
     * @return what was found and done
     */
    public static Change update(String appName, String appVersion, String variant, Consumer<String> onWait) {
        try (VegaLock.Hold ignored = VegaLock.acquire(onWait)) {
            deleteDiscardedLeftovers();

            Properties previous = read();
            String previousVersion = previous == null ? null : previous.getProperty(KEY_APP_VERSION);
            String previousVariant = previous == null ? null : previous.getProperty(KEY_APP_VARIANT);
            boolean changed = previous == null
                    || !Objects.equals(previousVersion, appVersion)
                    || !Objects.equals(previousVariant, variant);

            if (!changed) {
                log.info("Local folder {} prepared by {} {} ({} build): nothing to update.", VegaFolders.root(),
                        appName, appVersion, variant);
                return new Change(previousVersion, previousVariant, false, List.of(), true);
            }

            if (previous == null) {
                log.info("No record of the application that prepared {}: the extracted model files are refreshed.",
                        VegaFolders.root());
            } else {
                log.info("Local folder {} prepared by version {} ({} build), now running {} ({} build): the "
                        + "extracted model files are refreshed.", VegaFolders.root(), previousVersion,
                        previousVariant, appVersion, variant);
            }

            List<VegaFolder> discarded = new ArrayList<>();
            boolean allDiscarded = true;
            for (VegaFolder folder : VERSION_DEPENDENT) {
                if (!Files.exists(VegaFolders.get(folder))) {
                    continue;
                }
                if (discard(folder)) {
                    discarded.add(folder);
                } else {
                    allDiscarded = false;
                }
            }

            if (!allDiscarded) {
                log.warn("Some old files could not be removed: the version is not recorded, they will be removed at "
                        + "the next start.");
                return new Change(previousVersion, previousVariant, true, Collections.unmodifiableList(discarded),
                        false);
            }

            write(appName, appVersion, variant, previous);
            return new Change(previousVersion, previousVariant, true, Collections.unmodifiableList(discarded), true);

        } catch (IOException | RuntimeException ex) {
            log.warn("Unable to check the installation recorded in {}: {}", VegaFolders.get(VegaFile.VERSION),
                    ex.toString());
            return new Change(null, null, false, List.of(), false);
        }
    }

    /**
     * @return the recorded values, or null if the file is missing or unreadable
     */
    public static Properties read() {
        Path file = VegaFolders.get(VegaFile.VERSION);
        if (!Files.isRegularFile(file)) {
            return null;
        }
        Properties properties = new Properties();
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            properties.load(reader);
            return properties;
        } catch (IOException | IllegalArgumentException ex) {
            // load() throws IllegalArgumentException on a malformed \\uXXXX escape
            log.warn("{} is unreadable and is written again: {}", file, ex.getMessage());
            return null;
        }
    }

    /**
     * Moves the folder to {@link VegaFolder#TEMP} and then deletes it. The move is done in one step: if a file in the
     * folder is in use (Windows), it fails and the folder stays complete, instead of being left half deleted as a
     * recursive deletion would.
     */
    private static boolean discard(VegaFolder folder) {
        Path path = VegaFolders.get(folder);
        Path target;
        try {
            target = VegaFolders.ensure(VegaFolder.TEMP)
                    .resolve(folder.getRelativePath() + DISCARDED_INFIX + System.currentTimeMillis());
            Files.move(path, target, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException ex) {
            log.warn("Unable to remove {}, maybe a file in it is in use by another VEGA: {}", path, ex.toString());
            return false;
        }
        log.info("Removed {}.", path);
        try {
            VegaFolders.remove(target);
        } catch (IOException ex) {
            log.warn("Unable to delete {}, it will be deleted at the next start: {}", target, ex.getMessage());
        }
        return true;
    }

    /** Deletes what {@link #discard} could not delete at a previous start. */
    private static void deleteDiscardedLeftovers() {
        Path temp = VegaFolders.get(VegaFolder.TEMP);
        if (!Files.isDirectory(temp)) {
            return;
        }
        try (Stream<Path> content = Files.list(temp)) {
            for (Path leftover : content.filter(p -> p.getFileName().toString().contains(DISCARDED_INFIX)).toList()) {
                try {
                    VegaFolders.remove(leftover);
                } catch (IOException ex) {
                    log.warn("Unable to delete {}: {}", leftover, ex.getMessage());
                }
            }
        } catch (IOException ex) {
            log.warn("Unable to list {}: {}", temp, ex.getMessage());
        }
    }

    private static void write(String appName, String appVersion, String variant, Properties previous)
            throws IOException {
        String now = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS).toString();
        String installed = previous == null ? null : previous.getProperty(KEY_INSTALLED);

        Map<String, String> values = new LinkedHashMap<>();
        values.put(KEY_APP_NAME, appName);
        values.put(KEY_APP_VERSION, appVersion);
        values.put(KEY_APP_VARIANT, variant);
        values.put(KEY_CORE_VERSION, coreVersion());
        values.put(KEY_INSTALLED, installed == null || installed.isBlank() ? now : installed);
        values.put(KEY_UPDATED, now);

        Path file = VegaFolders.get(VegaFile.VERSION);
        Files.createDirectories(file.getParent());
        Path partial = file.resolveSibling(file.getFileName() + ".tmp");
        try (Writer writer = Files.newBufferedWriter(partial, StandardCharsets.UTF_8)) {
            writer.write("# Written by VEGA: the application that last prepared this folder. Do not edit.\n");
            writer.write("# When the application version changes, the extracted model files are refreshed.\n");
            for (Map.Entry<String, String> entry : values.entrySet()) {
                writer.write(propertyLine(entry.getKey(), entry.getValue()));
            }
        }
        Files.move(partial, file, StandardCopyOption.REPLACE_EXISTING);
        log.info("Recorded {} {} ({} build) in {}.", appName, appVersion, variant, file);
    }

    /** @return one line {@code key=value}, escaped as {@link Properties#load} expects */
    static String propertyLine(String key, String value) throws IOException {
        Properties single = new Properties();
        single.setProperty(key, value == null ? "" : value);
        StringWriter out = new StringWriter();
        single.store(out, null);
        StringBuilder line = new StringBuilder();
        for (String row : out.toString().split("\\R")) {
            if (!row.isEmpty() && !row.startsWith("#")) {
                line.append(row).append('\n');
            }
        }
        return line.toString();
    }

    private static String coreVersion() {
        try {
            return new InsilicoInfo().getVersion();
        } catch (InitFailureException ex) {
            return "unknown";
        }
    }
}
