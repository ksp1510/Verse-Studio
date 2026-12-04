package com.versestudio.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Security settings under {@code verse.security}.
 *
 * @param sessionCookieName  must match SESSION_COOKIE in apps/web/src/proxy.ts
 * @param cookieSecure       false only for local HTTP development
 * @param sameSite           Lax keeps links into the app working; CSRF tokens cover the rest
 * @param sessionIdleTimeout sign-out after this much inactivity
 * @param maxLoginFailures   failed logins from one client address before a lockout
 * @param loginLockout       lockout length, and the window in which failures are counted
 */
@ConfigurationProperties("verse.security")
public record VerseSecurityProperties(
        @DefaultValue("VS_SESSION") String sessionCookieName,
        @DefaultValue("true") boolean cookieSecure,
        @DefaultValue("Lax") String sameSite,
        @DefaultValue("8h") Duration sessionIdleTimeout,
        @DefaultValue("5") int maxLoginFailures,
        @DefaultValue("15m") Duration loginLockout) {
}
