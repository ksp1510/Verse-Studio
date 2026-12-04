# ADR 0001: Monorepo with a modular-monolith API

- Status: Accepted
- Date: 2026-12-04

## Context

Verse Studio is a private, single-user product built by one developer, web first and iOS later (PRD §4, §12). The TDD sets a modular monolith with a Next.js client and a Spring Boot API.

## Decision

- One repository: `apps/web` (Next.js) and `apps/api` (Spring Boot). The iOS client will be `apps/ios`.
- The API is a single deployable, organised by business module under `com.versestudio.<module>`, each with `api/`, `application/`, `domain/`, `infrastructure/` packages (TDD §5).
- Cross-cutting code lives in `common` (response envelope, errors, request IDs, audit) and `config`.
- Rules: controllers call application services only; repositories stay inside their module; other modules interact through application services or events, never another module's repository.

## Consequences

- One CI pipeline and one version history; API contract changes and client changes land together.
- Module boundaries are a convention, not enforced by the build. If they start to erode, add Spring Modulith or ArchUnit tests rather than splitting services.
