package org.opentenancy.shared.pdf;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.opentenancy.shared.api.ConflictException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** The time limit of template previews (requirement 217, L6). */
class RenderLimitTest {

    private RenderLimit limit;
    /** Own threads: the common pool has only one on a machine with two processors. */
    private final ExecutorService callers = Executors.newCachedThreadPool();

    @AfterEach
    void tearDown() {
        limit.destroy();
        callers.shutdownNow();
    }

    @Test
    void aTaskOverTheLimitIsStoppedWithPreviewTimeout() {
        limit = new RenderLimit(Duration.ofMillis(100));
        CountDownLatch release = new CountDownLatch(1);

        assertThatThrownBy(() -> limit.call(() -> await(release)))
                .isInstanceOfSatisfying(ConflictException.class, e -> {
                    assertThat(RenderLimit.isTimeout(e)).isTrue();
                    assertThat(e.getBody().getProperties()).containsEntry("code", "PREVIEW_TIMEOUT");
                });
        release.countDown();
    }

    @Test
    void aFastTaskGivesItsResultAndExceptionsPassUnchanged() {
        limit = new RenderLimit(Duration.ofSeconds(5));

        assertThat(limit.call(() -> "pages")).isEqualTo("pages");
        assertThat(Thread.currentThread().getName()).doesNotStartWith("pdf-preview");
        assertThat(limit.call(() -> Thread.currentThread().getName())).startsWith("pdf-preview-");
        assertThatThrownBy(() -> limit.call(() -> {
            throw new IllegalArgumentException("broken");
        })).isInstanceOf(IllegalArgumentException.class).hasMessage("broken");
        assertThat(RenderLimit.isTimeout(new IllegalStateException())).isFalse();
    }

    @Test
    void aThirdTaskWaitsForAFreeThreadWithinTheLimit() throws Exception {
        limit = new RenderLimit(Duration.ofSeconds(5));
        CountDownLatch release = new CountDownLatch(1);
        CountDownLatch started = new CountDownLatch(RenderLimit.THREADS);
        CompletableFuture<?>[] busy = new CompletableFuture<?>[RenderLimit.THREADS];
        for (int i = 0; i < RenderLimit.THREADS; i++) {
            busy[i] = CompletableFuture.supplyAsync(() -> limit.call(() -> {
                started.countDown();
                return await(release);
            }), callers);
        }
        assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();
        CompletableFuture<String> third = CompletableFuture.supplyAsync(() -> limit.call(() -> "third"), callers);
        // Both threads are busy: the third task waits in the queue.
        Thread.sleep(100);
        assertThat(third).isNotDone();

        release.countDown();
        assertThat(third.get(5, TimeUnit.SECONDS)).isEqualTo("third");
        CompletableFuture.allOf(busy).get(5, TimeUnit.SECONDS);
    }

    @Test
    void theTimeInTheQueueCountsForTheLimit() throws Exception {
        limit = new RenderLimit(Duration.ofMillis(300));
        CountDownLatch release = new CountDownLatch(1);
        CountDownLatch started = new CountDownLatch(RenderLimit.THREADS);
        for (int i = 0; i < RenderLimit.THREADS; i++) {
            CompletableFuture.runAsync(() -> {
                try {
                    limit.call(() -> {
                        started.countDown();
                        return await(release);
                    });
                } catch (ConflictException expected) {
                    // over the limit
                }
            }, callers);
        }
        assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();

        assertThatThrownBy(() -> limit.call(() -> "never started")).isInstanceOf(ConflictException.class);
        release.countDown();
    }

    /** Waits like OpenHTMLtoPDF works: interrupts do not stop it. */
    private static String await(CountDownLatch latch) {
        boolean interrupted = false;
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (latch.getCount() > 0 && System.nanoTime() < end) {
            try {
                latch.await(10, TimeUnit.MILLISECONDS);
            } catch (InterruptedException e) {
                interrupted = true;
            }
        }
        if (interrupted) {
            Thread.currentThread().interrupt();
        }
        return "done";
    }
}
