# 01 · Foundation & cross-cutting concerns
**Phase:** 1 · **SRS:** §9 NFRs, §10, §13 · **Decisions:** D-01, D-03, D-16, D-18, D-22

## Scope
The project skeleton every later slice builds on. There are no business features here, but every later
slice depends on these pieces being right.

## Deliverables
- Maven project `backend/`, Java 21, Spring Boot (D-01), module packages from CLAUDE.md, ArchUnit
  test that enforces module boundaries and layer direction.
- `infra/docker-compose.yml` (MySQL 8.4, Redis, Keycloak 18.0.2, Mailpit; optional profiles `s3` → MinIO, `azure` → Azurite) and Flyway baseline.
- `shared.error`: `@RestControllerAdvice` → `ProblemDetail` with `code`, `traceId`, field errors.
- `shared.tenancy`: `TenantContext`, Hibernate `@TenantId` resolver, a guard that throws if a
  tenant-scoped repository is used with no tenant set.
- `shared.audit`: `AuditLog` entity + `AuditService.record(actor, action, target, details)`.
- `shared.outbox`: `outbox_event` table, `OutboxWriter` (same transaction), relay
  (`@Scheduled`, `FOR UPDATE SKIP LOCKED`, batch, retry with backoff, mark sent), and a `EventPublisher` port.
- `shared.idempotency`: helper for idempotent commands (used by orders).
- `shared.ratelimit`: Redis-backed rate limiter (e.g. Bucket4j + Redis) with a per-endpoint policy config.
- `shared.storage`: `StorageService` port + LOCAL, S3 and AZURE_BLOB adapters selected by `app.storage.provider` (D-17),
  a `/media/{key}` endpoint for LOCAL + `ImageValidator` (magic bytes, size,
  re-encode, EXIF strip).
- Actuator health (DB, Redis), JSON logging in prod, a request correlation ID filter.
- CI pipeline green.

## Acceptance criteria
- AC1 `./mvnw verify` runs in CI with Testcontainers and passes.
- AC2 An ArchUnit test fails if `menu` imports `order.infrastructure` (sample rule) or a controller returns an entity.
- AC3 Calling a tenant-scoped repository without a tenant set throws `TenantNotResolvedException`.
- AC4 An outbox event written in a rolled-back transaction is never published. A committed one is
  published exactly once, even when the relay restarts mid-batch (at-least-once + consumer dedupe by event ID).
- AC5 Image validator rejects: >5 MB, SVG, a PNG renamed to .jpg with a mismatched type, a polyglot file. It accepts jpeg/png/webp and strips EXIF.
- AC6 Rate limiter returns `429` with `Retry-After` after the configured limit.
- AC8 The same storage contract test suite passes against LOCAL, S3 (MinIO container) and AZURE_BLOB (Azurite container).
  A key containing `../` is impossible (keys are generated) and `/media` rejects anything outside the root.
- AC7 `/actuator/health` reports DOWN when MySQL is down.
