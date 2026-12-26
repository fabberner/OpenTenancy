package org.opentenancy.shared.security;

import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Counts requests per key in a sliding window, in memory (requirements 177 and 180): requests without login – the
 * calendar feed, public listing pages and applications – are limited per address or listing. One instance of the
 * application is assumed; after a restart the counts start again.
 */
public final class RequestLimiter {

    /** Keys kept at most; a new key then replaces the one unused for longest, so memory stays bounded. */
    static final int MAX_KEYS = 10_000;

    private final int limit;
    private final Duration window;
    private final Clock clock;
    /** In the order of the last use. */
    private final Map<String, Deque<Instant>> requests = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Deque<Instant>> eldest) {
            return size() > MAX_KEYS;
        }
    };

    public RequestLimiter(int limit, Duration window, Clock clock) {
        this.limit = limit;
        this.window = window;
        this.clock = clock;
    }

    /** Records a request of the key; false when the key has used its requests in the window. */
    public boolean allow(String key) {
        Instant now = clock.instant();
        synchronized (requests) {
            Deque<Instant> times = requests.computeIfAbsent(key, _ -> new ArrayDeque<>());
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

    /**
     * The part of a client address to count by. Of an IPv6 address only the network (/64) counts: a single connection
     * usually has a whole network and could take a new address for every request.
     */
    public static String network(String address) {
        if (address == null || !address.contains(":")) {
            return String.valueOf(address);
        }
        try {
            // A literal with a colon is never looked up as a name.
            return InetAddress.getByName(address) instanceof Inet6Address v6
                    ? HexFormat.of().formatHex(Arrays.copyOf(v6.getAddress(), 8)) + "/64" : address;
        } catch (UnknownHostException _) {
            return address;
        }
    }

    int keys() {
        synchronized (requests) {
            return requests.size();
        }
    }
}
