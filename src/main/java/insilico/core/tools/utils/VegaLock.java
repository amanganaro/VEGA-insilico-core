package insilico.core.tools.utils;

import insilico.core.tools.utils.VegaFolders.VegaFile;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Consumer;

/**
 * Keeps two processes from installing files in the VEGA root folder at the same time.
 * <p>
 * Whatever decides whether something must be installed (a folder missing, an old version to clean) and then installs
 * it must hold this lock for the whole time, from the check to the end of the installation. Without it, two processes
 * sharing the root, such as the GUI and the regression tests of a model module, could both find a folder missing and
 * extract it together, or one could use a folder the other is still writing.
 * <p>
 * The lock works at two levels: a {@link ReentrantLock} among the threads of this JVM, and a {@link FileLock} on
 * {@link VegaFile#LOCK} among processes. It is reentrant: a thread already holding it can acquire it again, and the
 * file lock is released only when the outermost hold is closed. A process waiting for another one waits as long as
 * needed; the operating system releases the file lock if the process holding it dies, so no stale lock is left.
 * <p>
 * Usage:
 * <pre>{@code
 * try (VegaLock.Hold hold = VegaLock.acquire()) {
 *     // check and install
 * }
 * }</pre>
 * The lock file is never deleted: deleting it while another process holds a lock on it would let a third process lock
 * a new file with the same name.
 */
public final class VegaLock {

    /** Exclusion among the threads of this JVM, and count of the nested holds. */
    private static final ReentrantLock JVM_LOCK = new ReentrantLock();

    /** Channel of the lock file, open while the outermost hold is held. Guarded by {@link #JVM_LOCK}. */
    private static FileChannel channel;

    /** Lock on the lock file, held while the outermost hold is held. Guarded by {@link #JVM_LOCK}. */
    private static FileLock fileLock;

    private VegaLock() {
    }

    /**
     * The logger is taken only when there is something to log (a wait, a failure): taking it starts log4j, and the
     * uninstallation acquires this lock after shutting the logging down, to delete the log file.
     */
    private static Logger log() {
        return LoggerFactory.getLogger(VegaLock.class);
    }

    /**
     * A hold on the lock, released by {@link #close()}. It must be closed by the thread that acquired it.
     */
    public static final class Hold implements AutoCloseable {

        private boolean closed;

        private Hold() {
        }

        @Override
        public void close() {
            if (closed) {
                return;
            }
            closed = true;
            try {
                if (JVM_LOCK.getHoldCount() == 1) {
                    releaseFile();
                }
            } finally {
                JVM_LOCK.unlock();
            }
        }
    }

    /**
     * Acquires the lock, waiting for other threads and other processes that hold it. The root folder is created if
     * missing, since the lock file lives in it.
     *
     * @return the hold, to be closed when the installation is over
     * @throws IOException if the lock file cannot be created or locked
     */
    public static Hold acquire() throws IOException {
        return acquire(null);
    }

    /**
     * Acquires the lock as {@link #acquire()} does, telling {@code onWait} when it has to wait, so that an application
     * can show it: a wait for another process can last minutes, while that process extracts a Python environment.
     *
     * @param onWait receives a message for the user before waiting; may be null
     * @return the hold, to be closed when the installation is over
     * @throws IOException if the lock file cannot be created or locked
     */
    public static Hold acquire(Consumer<String> onWait) throws IOException {
        if (!JVM_LOCK.tryLock()) {
            tellWaiting(onWait, "Waiting for another VEGA task that is installing files");
            JVM_LOCK.lock();
        }
        try {
            if (JVM_LOCK.getHoldCount() == 1) {
                lockFile(onWait);
            }
        } catch (IOException | RuntimeException | Error ex) {
            JVM_LOCK.unlock();
            throw ex;
        }
        return new Hold();
    }

    /**
     * @return true if the current thread holds the lock
     */
    public static boolean isHeldByCurrentThread() {
        return JVM_LOCK.isHeldByCurrentThread();
    }

    private static void lockFile(Consumer<String> onWait) throws IOException {
        Path file = VegaFolders.get(VegaFile.LOCK);
        Files.createDirectories(file.getParent());
        FileChannel opened = FileChannel.open(file, StandardOpenOption.CREATE, StandardOpenOption.WRITE);
        try {
            FileLock locked = opened.tryLock();
            if (locked == null) {
                log().info("Another VEGA process is installing files in {}: waiting for it to finish.",
                        file.getParent());
                tellWaiting(onWait, "Waiting for another VEGA that is installing files in " + file.getParent());
                locked = opened.lock();
                log().info("The other VEGA process has finished: going on.");
            }
            channel = opened;
            fileLock = locked;
        } catch (IOException | RuntimeException ex) {
            opened.close();
            throw ex;
        }
    }

    private static void tellWaiting(Consumer<String> onWait, String message) {
        if (onWait != null) {
            try {
                onWait.accept(message);
            } catch (RuntimeException ex) {
                // showing the message is a courtesy: it must never prevent the lock from being taken
                log().warn("Unable to show the message '{}': {}", message, ex.toString());
            }
        }
    }

    private static void releaseFile() {
        try {
            if (fileLock != null && fileLock.isValid()) {
                fileLock.release();
            }
        } catch (IOException ex) {
            log().warn("Unable to release the lock on {}: {}", VegaFolders.get(VegaFile.LOCK), ex.getMessage());
        } finally {
            try {
                if (channel != null) {
                    channel.close();
                }
            } catch (IOException ex) {
                log().warn("Unable to close {}: {}", VegaFolders.get(VegaFile.LOCK), ex.getMessage());
            }
            channel = null;
            fileLock = null;
        }
    }
}
