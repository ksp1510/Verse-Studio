package com.versestudio.config;

import org.mongodb.spring.session.JdkMongoSessionConverter;
import org.mongodb.spring.session.config.annotation.web.http.EnableMongoHttpSession;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.session.web.http.CookieSerializer;
import org.springframework.session.web.http.DefaultCookieSerializer;

/**
 * Server-side sessions stored in MongoDB (collection "sessions"), so restarts and
 * redeploys don't sign the owner out. Spring Boot 4 no longer auto-configures this;
 * the integration is maintained by MongoDB (org.mongodb:mongodb-spring-session).
 */
@Configuration(proxyBeanMethods = false)
@EnableMongoHttpSession
public class SessionConfig {

    /**
     * JDK serialization keeps the stored SecurityContext independent of Jackson type
     * configuration; the principal class is Serializable. Also sets the idle timeout.
     */
    @Bean
    JdkMongoSessionConverter mongoSessionConverter(VerseSecurityProperties properties) {
        return new JdkMongoSessionConverter(properties.sessionIdleTimeout());
    }

    @Bean
    CookieSerializer cookieSerializer(VerseSecurityProperties properties) {
        DefaultCookieSerializer serializer = new DefaultCookieSerializer();
        serializer.setCookieName(properties.sessionCookieName());
        serializer.setCookiePath("/");
        serializer.setUseHttpOnlyCookie(true);
        serializer.setUseSecureCookie(properties.cookieSecure());
        serializer.setSameSite(properties.sameSite());
        return serializer;
    }
}
