package org.opentenancy.shared.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;

/** The sliding window of requests without login (requirements 177, 180). */
class RequestLimiterTest {

    @Test
    void allowsTheLimitPerKeyAndWindow() {
        AtomicReference<Instant> now = new AtomicReference<>(Instant.parse("2026-12-06T10:00:00Z"));
        Clock clock = new Clock() {
            @Override
            public ZoneId getZone() {
                return ZoneOffset.UTC;
            }

            @Override
            public Clock withZone(ZoneId zone) {
                return this;
            }

            @Override
            public Instant instant() {
                return now.get();
            }
        };
        RequestLimiter limiter = new RequestLimiter(2, Duration.ofMinutes(1), clock);

        assertThat(limiter.allow("a")).isTrue();
        assertThat(limiter.allow("a")).isTrue();
        assertThat(limiter.allow("a")).isFalse();
        assertThat(limiter.allow("b")).isTrue();
        now.set(now.get().plusSeconds(61));
        assertThat(limiter.allow("a")).isTrue();
    }

    @Test
    void keepsAtMostTheMaximumOfKeysAndDropsTheLongestUnused() {
        RequestLimiter limiter = new RequestLimiter(1, Duration.ofHours(1), Clock.systemUTC());

        for (int i = 0; i < RequestLimiter.MAX_KEYS + 500; i++) {
            limiter.allow("key-" + i);
        }

        assertThat(limiter.keys()).isEqualTo(RequestLimiter.MAX_KEYS);
        assertThat(limiter.allow("key-" + (RequestLimiter.MAX_KEYS + 499))).isFalse();
        assertThat(limiter.allow("key-0")).isTrue();
    }

    @Test
    void countsIpv6ClientsByTheirNetwork() {
        assertThat(RequestLimiter.network("2001:db8:1:2::1")).isEqualTo(RequestLimiter.network("2001:db8:1:2:a:b:c:d"))
                .isNotEqualTo(RequestLimiter.network("2001:db8:1:3::1"));
        assertThat(RequestLimiter.network("203.0.113.7")).isEqualTo("203.0.113.7");
        assertThat(RequestLimiter.network("not:an:address")).isEqualTo("not:an:address");
    }
}
