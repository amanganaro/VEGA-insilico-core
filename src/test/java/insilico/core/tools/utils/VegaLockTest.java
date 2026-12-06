package insilico.core.tools.utils;

import insilico.core.tools.utils.VegaFolders.VegaFile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.nio.channels.FileChannel;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Checks the lock on the VEGA root. Every test points {@value VegaFolders#ROOT_PROPERTY} at a temporary folder, so the
 * real root of the machine is never touched. The exclusion between two processes rests on {@link FileChannel#lock()}
 * and is checked here only through its effect inside this JVM: the lock file is locked while a hold is open.
 */
class VegaLockTest {

    @TempDir
    Path temp;

    private String previousProperty;

    @BeforeEach
    void pointRootToTemporaryFolder() {
        previousProperty = System.getProperty(VegaFolders.ROOT_PROPERTY);
        System.setProperty(VegaFolders.ROOT_PROPERTY, temp.resolve("vega-root").toString());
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
    void theLockFileIsLockedOnlyWhileAHoldIsOpen() throws Exception {
        Path lockFile = VegaFolders.get(VegaFile.LOCK);
        try (VegaLock.Hold hold = VegaLock.acquire()) {
            assertThat(lockFile).exists();
            assertThat(VegaLock.isHeldByCurrentThread()).isTrue();
            try (FileChannel other = FileChannel.open(lockFile, StandardOpenOption.WRITE)) {
                assertThatThrownBy(other::tryLock).isInstanceOf(OverlappingFileLockException.class);
            }
        }
        assertThat(VegaLock.isHeldByCurrentThread()).isFalse();
        try (FileChannel other = FileChannel.open(lockFile, StandardOpenOption.WRITE)) {
            var lock = other.tryLock();
            assertThat(lock).isNotNull();
            lock.release();
        }
        assertThat(lockFile).as("the lock file is never deleted").exists();
    }

    @Test
    void theLockIsReentrantAndReleasedByTheOutermostHold() throws Exception {
        Path lockFile = VegaFolders.get(VegaFile.LOCK);
        try (VegaLock.Hold outer = VegaLock.acquire()) {
            try (VegaLock.Hold inner = VegaLock.acquire()) {
                assertThat(VegaLock.isHeldByCurrentThread()).isTrue();
            }
            assertThat(VegaLock.isHeldByCurrentThread()).isTrue();
            try (FileChannel other = FileChannel.open(lockFile, StandardOpenOption.WRITE)) {
                assertThatThrownBy(other::tryLock).isInstanceOf(OverlappingFileLockException.class);
            }
        }
        assertThat(VegaLock.isHeldByCurrentThread()).isFalse();
    }

    @Test
    void closingAHoldTwiceReleasesItOnce() throws Exception {
        try (VegaLock.Hold outer = VegaLock.acquire()) {
            VegaLock.Hold inner = VegaLock.acquire();
            inner.close();
            inner.close();
            assertThat(VegaLock.isHeldByCurrentThread()).isTrue();
        }
        assertThat(VegaLock.isHeldByCurrentThread()).isFalse();
    }

    @Test
    @Timeout(30)
    void aSecondThreadWaitsForTheFirst() throws Exception {
        CountDownLatch firstHolds = new CountDownLatch(1);
        CountDownLatch releaseFirst = new CountDownLatch(1);
        AtomicBoolean firstStillHolding = new AtomicBoolean();
        AtomicBoolean secondEnteredWhileFirstHeld = new AtomicBoolean();
        AtomicReference<Throwable> failure = new AtomicReference<>();
        AtomicReference<String> waitMessage = new AtomicReference<>();

        Thread first = new Thread(() -> {
            try (VegaLock.Hold hold = VegaLock.acquire(message -> failure.set(
                    new AssertionError("the first thread must not wait: " + message)))) {
                firstStillHolding.set(true);
                firstHolds.countDown();
                releaseFirst.await();
                firstStillHolding.set(false);
            } catch (Throwable ex) {
                failure.set(ex);
            }
        });
        Thread second = new Thread(() -> {
            try (VegaLock.Hold hold = VegaLock.acquire(waitMessage::set)) {
                secondEnteredWhileFirstHeld.set(firstStillHolding.get());
            } catch (Throwable ex) {
                failure.set(ex);
            }
        });

        first.start();
        assertThat(firstHolds.await(10, TimeUnit.SECONDS)).isTrue();
        second.start();
        // the second thread is now blocked on the lock: give it time to (wrongly) get in
        second.join(500);
        assertThat(second.isAlive()).as("the second thread waits").isTrue();
        releaseFirst.countDown();
        first.join();
        second.join();

        assertThat(failure.get()).isNull();
        assertThat(secondEnteredWhileFirstHeld.get()).isFalse();
        assertThat(waitMessage.get()).as("the waiting thread is told").startsWith("Waiting for another VEGA");
    }

    @Test
    @Timeout(30)
    void aFailingWaitMessageDoesNotPreventTheLock() throws Exception {
        try (VegaLock.Hold outer = VegaLock.acquire()) {
            Thread other = new Thread(() -> {
                try (VegaLock.Hold hold = VegaLock.acquire(message -> {
                    throw new IllegalStateException("window already closed");
                })) {
                    // got the lock despite the failing message
                } catch (Exception ex) {
                    throw new RuntimeException(ex);
                }
            });
            AtomicReference<Throwable> failure = new AtomicReference<>();
            other.setUncaughtExceptionHandler((t, ex) -> failure.set(ex));
            other.start();
            other.join(300);
            assertThat(other.isAlive()).isTrue();
            outer.close();
            other.join(10_000);
            assertThat(other.isAlive()).isFalse();
            assertThat(failure.get()).isNull();
        }
    }
}
