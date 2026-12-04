package com.versestudio.auth.application;

import com.versestudio.config.VerseSecurityProperties;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Locks out a client address after repeated failed logins. Keyed by address, not
 * email, so a stranger can't lock the owner out of every device by guessing at
 * the owner's email. In-memory: fine for one API instance; move to MongoDB if the
 * API is ever scaled out.
 */
@Component
public class LoginAttemptLimiter {

    private static final int MAX_TRACKED_KEYS = 10_000;

    private record Attempts(int failures, Instant windowStart, Instant lockedUntil) {
    }

    private final ConcurrentHashMap<String, Attempts> attempts = new ConcurrentHashMap<>();
    private final Clock clock;
    private final int maxFailures;
    private final Duration lockout;

    @Autowired
    public LoginAttemptLimiter(Clock clock, VerseSecurityProperties properties) {
        this(clock, properties.maxLoginFailures(), properties.loginLockout());
    }

    LoginAttemptLimiter(Clock clock, int maxFailures, Duration lockout) {
        this.clock = clock;
        this.maxFailures = maxFailures;
        this.lockout = lockout;
    }

    /** Remaining lockout for this key, if it is currently locked. */
    public Optional<Duration> lockedFor(String key) {
        Attempts current = attempts.get(key);
        if (current == null || current.lockedUntil() == null) {
            return Optional.empty();
        }
        Instant now = clock.instant();
        if (now.isBefore(current.lockedUntil())) {
            return Optional.of(Duration.between(now, current.lockedUntil()));
        }
        attempts.remove(key, current);
        return Optional.empty();
    }

    public void recordFailure(String key) {
        Instant now = clock.instant();
        if (attempts.size() >= MAX_TRACKED_KEYS) {
            purgeExpired(now);
        }
        attempts.compute(key, (k, current) -> {
            boolean startNewWindow = current == null
                    || (current.lockedUntil() != null && !now.isBefore(current.lockedUntil()))
                    || !now.isBefore(current.windowStart().plus(lockout));
            int failures = startNewWindow ? 1 : current.failures() + 1;
            Instant windowStart = startNewWindow ? now : current.windowStart();
            Instant lockedUntil = failures >= maxFailures ? now.plus(lockout) : null;
            return new Attempts(failures, windowStart, lockedUntil);
        });
    }

    public void reset(String key) {
        attempts.remove(key);
    }

    private void purgeExpired(Instant now) {
        attempts.entrySet().removeIf(entry -> {
            Attempts a = entry.getValue();
            Instant expiry = a.lockedUntil() != null ? a.lockedUntil() : a.windowStart().plus(lockout);
            return !now.isBefore(expiry);
        });
    }
}
