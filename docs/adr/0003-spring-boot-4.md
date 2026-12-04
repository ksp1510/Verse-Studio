# ADR 0003: Spring Boot 4.2 instead of 3.x

- Status: Accepted (owner approved 2026-12-04)
- Date: 2026-12-04
- Amends: TDD §3 (Backend: "Java 21, Spring Boot 3.x")

## Context

The TDD specified Spring Boot 3.x. Spring Boot 3.5, the final 3.x line, reached the end of open-source support on 30 June 2026; further patches require a commercial subscription. Spring Boot 4.2.0 was released on 19 November 2026 with open-source support until December 2027.

## Decision

Use Spring Boot 4.2.x on Java 21.

## Consequences

- Built on Spring Framework 7, Spring Security 7, Jackson 3 (`tools.jackson.*`), Testcontainers 2.
- Boot 4 uses modular starters (`spring-boot-starter-webmvc`, per-technology test starters) and `spring.mongodb.*` connection properties.
- Spring Session MongoDB is now `org.mongodb:mongodb-spring-session` with explicit `@EnableMongoHttpSession`.
- Plan the move to the next minor release each year (4.3 / 5.x) before OSS support ends.
