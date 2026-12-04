package com.versestudio.auth.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class LoginAttemptLimiterTest {

    private MutableClock clock;
    private LoginAttemptLimiter limiter;

    @BeforeEach
    void setUp() {
        clock = new MutableClock(Instant.parse("2026-12-04T10:00:00Z"));
        limiter = new LoginAttemptLimiter(clock, 3, Duration.ofMinutes(15));
    }

    @Test
    void locksAfterMaxFailures() {
        limiter.recordFailure("1.2.3.4");
        limiter.recordFailure("1.2.3.4");
        assertThat(limiter.lockedFor("1.2.3.4")).isEmpty();

        limiter.recordFailure("1.2.3.4");
        assertThat(limiter.lockedFor("1.2.3.4")).contains(Duration.ofMinutes(15));
    }

    @Test
    void lockExpires() {
        for (int i = 0; i < 3; i++) {
            limiter.recordFailure("1.2.3.4");
        }
        clock.advance(Duration.ofMinutes(15));
        assertThat(limiter.lockedFor("1.2.3.4")).isEmpty();

        limiter.recordFailure("1.2.3.4");
        assertThat(limiter.lockedFor("1.2.3.4")).isEmpty();
    }

    @Test
    void failuresOutsideTheWindowDoNotAccumulate() {
        limiter.recordFailure("1.2.3.4");
        limiter.recordFailure("1.2.3.4");
        clock.advance(Duration.ofMinutes(16));
        limiter.recordFailure("1.2.3.4");
        assertThat(limiter.lockedFor("1.2.3.4")).isEmpty();
    }

    @Test
    void successResetsAndKeysAreIndependent() {
        limiter.recordFailure("1.2.3.4");
        limiter.recordFailure("1.2.3.4");
        limiter.reset("1.2.3.4");
        limiter.recordFailure("1.2.3.4");
        for (int i = 0; i < 3; i++) {
            limiter.recordFailure("5.6.7.8");
        }
        assertThat(limiter.lockedFor("1.2.3.4")).isEmpty();
        assertThat(limiter.lockedFor("5.6.7.8")).isPresent();
    }

    static final class MutableClock extends Clock {
        private Instant now;

        MutableClock(Instant now) {
            this.now = now;
        }

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
