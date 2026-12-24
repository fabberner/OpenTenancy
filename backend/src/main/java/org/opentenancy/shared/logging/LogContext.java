package org.opentenancy.shared.logging;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.Callable;

import org.slf4j.MDC;

/**
 * The context of log lines (requirement 128): keys of the MDC and a helper that sets values for a piece of work and
 * restores the previous ones afterwards. Values are ids and names of code, never personal data.
 */
public final class LogContext {

    /** The id of the HTTP request ({@code X-Request-Id}). */
    public static final String REQUEST_ID = "requestId";
    /** The organization (tenant) the work runs for. */
    public static final String ORGANIZATION_ID = "organizationId";
    /** The acting user (staff). */
    public static final String USER_ID = "userId";
    /** The acting portal account. */
    public static final String PORTAL_ACCOUNT_ID = "portalAccountId";
    /** The operation id of the API endpoint. */
    public static final String OPERATION = "operation";
    /** The name of the background job. */
    public static final String JOB_KEY = "job";

    private LogContext() {
    }

    /** Runs {@code work} with the values set (null removes a key), then restores the previous values. */
    public static <T, X extends Throwable> T with(Map<String, String> values, ThrowingCallable<T, X> work) throws X {
        Map<String, String> previous = new HashMap<>();
        values.keySet().forEach(key -> previous.put(key, MDC.get(key)));
        values.forEach(LogContext::put);
        try {
            return work.call();
        } finally {
            previous.forEach(LogContext::put);
        }
    }

    /** Runs a background job with its name in every log line. */
    public static void job(String name, Runnable job) {
        with(Map.of(JOB_KEY, name), () -> {
            job.run();
            return null;
        });
    }

    /** The id of the current request, or null outside a request. */
    public static String requestId() {
        return MDC.get(REQUEST_ID);
    }

    private static void put(String key, String value) {
        if (value == null) {
            MDC.remove(key);
        } else {
            MDC.put(key, value);
        }
    }

    /** Work that may throw; like {@link Callable} with a typed exception. */
    @FunctionalInterface
    public interface ThrowingCallable<T, X extends Throwable> {
        T call() throws X;
    }
}
