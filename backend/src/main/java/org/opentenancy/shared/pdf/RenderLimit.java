package org.opentenancy.shared.pdf;

import java.time.Duration;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;

import org.opentenancy.shared.api.ConflictException;
import org.opentenancy.shared.api.ProblemCodes;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * The time limit of template previews (requirement 217, L6; requirement 054): the CPU-bound part of a preview
 * (template engine, PDF, page images) runs on two dedicated threads, and the caller waits at most the limit, time in
 * the queue included. The data has to be loaded before, on the request thread, so tenant, transaction and document
 * language stay there.
 *
 * <p>OpenHTMLtoPDF cannot be interrupted: a render over the limit finishes in the background and its result is
 * dropped. The two threads keep such renders from taking the whole server. Real documents are not limited.
 */
@Component
public class RenderLimit implements DisposableBean {

    static final int THREADS = 2;

    private final Duration limit;
    private final ExecutorService executor;

    public RenderLimit(@Value("${app.templates.preview-limit:PT10S}") Duration limit) {
        this.limit = limit;
        ThreadFactory threads = Thread.ofPlatform().name("pdf-preview-", 1).daemon(true).factory();
        this.executor = Executors.newFixedThreadPool(THREADS, threads);
    }

    /** The limit, e.g. for messages. */
    public Duration limit() {
        return limit;
    }

    /**
     * The result of the task, or {@link ConflictException} {@code PREVIEW_TIMEOUT} when it takes longer than the
     * limit. Exceptions of the task are passed on as they are.
     */
    public <T> T call(Supplier<T> task) {
        Future<T> future = executor.submit(task::get);
        try {
            return future.get(limit.toNanos(), TimeUnit.NANOSECONDS);
        } catch (TimeoutException e) {
            future.cancel(true);
            throw new ConflictException(ProblemCodes.PREVIEW_TIMEOUT,
                    "The preview took longer than " + limit.toSeconds() + " seconds and was stopped.");
        } catch (ExecutionException e) {
            switch (e.getCause()) {
                case RuntimeException runtime -> throw runtime;
                case Error error -> throw error;
                default -> throw new IllegalStateException(e.getCause());
            }
        } catch (InterruptedException e) {
            future.cancel(true);
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while waiting for the preview", e);
        }
    }

    /** Whether the exception is the timeout of {@link #call}. */
    public static boolean isTimeout(RuntimeException e) {
        return e instanceof ConflictException conflict && conflict.getBody().getProperties() != null
                && ProblemCodes.PREVIEW_TIMEOUT.equals(conflict.getBody().getProperties().get("code"));
    }

    @Override
    public void destroy() {
        executor.shutdownNow();
    }
}
