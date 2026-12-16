package org.opentenancy.shared.security;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Counts requests per key in a sliding window, in memory (requirements 177 and 180): requests without login – the
 * calendar feed, public listing pages and applications – are limited per token or address. One instance of the
 * application is assumed; after a restart the counts start again.
 */
public final class RequestLimiter {

    /** Keys kept before old ones are dropped, so memory stays bounded. */
    private static final int MAX_KEYS = 10_000;

    private final int limit;
    private final Duration window;
    private final Clock clock;
    private final Map<String, Deque<Instant>> requests = new ConcurrentHashMap<>();

    public RequestLimiter(int limit, Duration window, Clock clock) {
        this.limit = limit;
        this.window = window;
        this.clock = clock;
    }

    /** Records a request of the key; false when the key has used its requests in the window. */
    public boolean allow(String key) {
        Instant now = clock.instant();
        if (requests.size() > MAX_KEYS) {
            requests.entrySet().removeIf(e -> e.getValue().isEmpty()
                    || e.getValue().peekLast().isBefore(now.minus(window)));
        }
        Deque<Instant> times = requests.computeIfAbsent(key, k -> new ArrayDeque<>());
        synchronized (times) {
            while (!times.isEmpty() && times.peekFirst().isBefore(now.minus(window))) {
                times.pollFirst();
            }
            if (times.size() >= limit) {
                return false;
            }
            times.addLast(now);
            return true;
        }
    }
}
