# QR Menu SaaS: project memory for Claude Code

Multi-tenant SaaS: restaurants publish digital menus. Customers scan a table QR,
order without an account, track status and review dishes. Cashiers manage orders in real time.
**Current phase: BACKEND ONLY.** No frontend code until the backend MVP passes Phase 11.

## Read before working
- `docs/overview.md`: the product in 2 pages. Always read it.
- `docs/decisions.md`: binding decisions. Items marked `PENDING` + blocking = **stop and ask**.
- `docs/build-plan.md`: phases, the current phase, and the definition of done.
- `docs/features/NN-*.md`: read **only** the feature file(s) for your task.
- `docs/requirements.md`: the full original SRS. Only architect/security read it end-to-end.
- `docs/architecture.md`, `docs/api/openapi.yaml`, `docs/db/schema.md`: written in Phase 0. They are the contract.

## Stack
- Java 21, **Spring Boot 4.1.x** (Hibernate 7, Jackson 3; use Boot 4 docs, not Boot 3 examples), Maven wrapper (`./mvnw`)
- MySQL 8.4 (InnoDB, utf8mb4), Flyway, Spring Data JPA / Hibernate 7
- **Keycloak 18.0.2** for staff/admin identity only. Backend = OAuth2 resource server (JWT). Admin API via `RestClient`, never `keycloak-admin-client` (D-02)
- Customers: opaque customer-session token (D-04), never Keycloak
- Redis: caching, rate limiting, WebSocket fan-out (D-16). **Never the source of truth**
- WebSocket: STOMP over `/ws`, JWT or customer token checked on CONNECT and SUBSCRIBE
- File storage: `StorageService` with LOCAL / S3 / AZURE_BLOB adapters, chosen by `app.storage.provider` (D-17).
  ZXing for QR, springdoc-openapi
- Tests: JUnit 5, Testcontainers (MySQL, Redis, Keycloak), ArchUnit, Awaitility

## Repository layout & ownership
Only edit files you own. To change another owner's files, report what you need instead.
| Path | Owner agent |
|---|---|
| `docs/architecture.md`, `docs/adr/`, `docs/api/openapi.yaml` | architect |
| `docs/db/`, `backend/src/main/resources/db/migration/` | db-engineer |
| `backend/src/main/java/**` (except `migration`), `backend/src/test/java/**/unit/` | backend-engineer |
| `backend/src/test/java/**/it/`, `**/concurrency/`, `**/security/`, `docs/qa/` | qa-engineer |
| `docs/security/` (findings only, never source code) | security-reviewer |
| `infra/`, `docker-compose*.yml`, `.github/workflows/`, `backend/Dockerfile` | devops-engineer |
| `frontend/` | frontend-engineer (**not active yet**) |
| `docs/decisions.md`, `docs/requirements.md`, `CLAUDE.md` | **the human only**. Agents may append to "New questions" in decisions.md |

## Backend structure (modular monolith; no microservices)
Base package `lk.qrmenu`. Still a modular monolith, one deployable, one logical DB.
One package per module: `auth`, `tenant`, `restaurant`, `menu`, `table`,
`dining` (dining + customer sessions), `cart`, `order`, `payment`, `review`,
`notification`, `subscription`, `analytics`, `platformadmin`, plus `shared`.

**Per-module folders (traditional Spring layout; binding from 2026-11-28):**
each module has `controller`, `service`, `repository`, `dto`, `exception`, `config`.
- Controllers live **only** in `*.controller`, services **only** in `*.service`,
  Spring Data repositories **only** in `*.repository`, request/response DTOs **only** in
  `*.dto` (Java records), module-local exceptions **only** in `*.exception`, Spring
  `@Configuration` classes **only** in `*.config`.
- Layer direction inside a module: `controller → service → repository`. `service` may
  also depend on `shared.*`. `repository` depends only on `shared.model` + Spring Data.
- Controllers return DTOs (records), never entities.

**Shared package (`lk.qrmenu.shared`):**
- `shared.model` — **ALL JPA entities for the whole backend live here** (single entity
  registry). `AuditLog`, `OutboxEvent`, `IdempotencyRecord` today; `FoodItem`, `Order`,
  `OrderItem`, `Review`, `DiningSession`, etc. as they are added. No module keeps its own
  entities; every module imports the entities it uses from `shared.model`.
- `shared.config`, `shared.exception`, `shared.ratelimit`, `shared.storage`,
  `shared.tenancy`, `shared.web`.
- `shared.controller` — cross-cutting controllers (e.g. `MediaController`).
- `shared.service` — cross-cutting services (e.g. `AuditService`, `OutboxWriter`,
  `OutboxRelay`, `IdempotencyService`, `PricingCalculator`).
- `shared.repository` — cross-cutting Spring Data repositories (outbox, idempotency,
  audit log).

**Cross-module rule:** a module reaches another module **only through its `service`
layer**. Never import another module's `controller`, `repository`, `dto` or
module-local `exception`. Cross-aggregate side effects use domain events through the
outbox, not direct writes. ArchUnit enforces this (rules owned by qa-engineer).

**No in-JVM locks for correctness, no sticky-session assumptions.** The monolith must
run as N instances with no code change (D-16, D-18). See ADR-0001.

## Non-negotiable rules (from SRS §13 and §16)
1. Every tenant-owned row has `restaurant_id`, and every query is tenant-scoped (D-22).
   **Never** authorize with a restaurant ID taken from the request body or path alone.
2. Prices, taxes and totals are computed **only on the backend**. Orders store full snapshots (SRS §8.3).
3. Order submission requires an `Idempotency-Key`. Same key → same order, never a duplicate.
4. Party model (D-05): a table can host several live parties (3A, 3B…). Party labels are unique per table among
   `ACTIVE|CLOSING` sessions, enforced **in the DB** + a table-row lock, never in Java.
4b. Ordering, dining sessions, cashier and reviews require an active **Ordering subscription** (D-13).
4c. Service charge and tax are separate, each switchable and adjustable per restaurant (D-08). Snapshot them on every order.
5. Persist first, then publish the event through the outbox. A missed WebSocket message never loses an order.
6. Order status changes go through one state machine (D-07). Each successful transition writes one history row.
7. QR tokens: ≥128-bit `SecureRandom`, URL-safe. They identify a table and grant nothing else.
8. Public endpoints still validate restaurant ↔ table ↔ dining session ↔ customer session ↔ order.
9. Uploads: check magic bytes, an allow-list (jpeg/png/webp), max 5 MB, re-encode, strip EXIF.
10. Sensitive admin and staff actions write `audit_log`. Moderation actions are always audited.
11. Never log tokens, passwords or full customer-session IDs.

## Conventions
- REST under `/api/**` (staff, JWT) and `/api/public/**` (customers, customer token + rate limit).
- Errors use RFC 9457 `ProblemDetail` with a stable `code` field (e.g. `ORDER_PRICE_CHANGED`).
- Money is `BigDecimal` in Java and `DECIMAL(12,2)` in the DB. Never `double`.
- Times are `Instant` in UTC. Restaurant-local time is used only in presentation and analytics (D-24).
- IDs: `BIGINT` PKs internally. Public-facing IDs (orders, sessions) are opaque (UUID/ULID).
- DTOs are Java records. Entities are never returned from controllers.
- Optimistic locking (`@Version`) on mutable aggregates (orders, food items, reviews).
- Every migration is forward-only and named `V{n}__{module}_{what}.sql`.

## Commands
```bash
docker compose -f infra/docker-compose.yml up -d   # MySQL, Redis, Keycloak, Mailpit (+ MinIO/Azurite profiles)
cd backend && ./mvnw verify                        # unit + integration tests (Testcontainers)
./mvnw test -Dtest='*Concurrency*'                 # concurrency suite only
./mvnw spring-boot:run -Dspring-boot.run.profiles=dev
```
(devops-engineer keeps these accurate. Update this section in their PR description.)

## Definition of done for any task
- Code compiles and `./mvnw verify` is green.
- The acceptance criteria in the feature file are covered by tests named after the requirement IDs
  (e.g. `OR12_duplicateSubmissionReturnsSameOrder`).
- OpenAPI is updated if the API changed, and migrations are added if the schema changed.
- No new `PENDING` decision was silently assumed. Unclear? Add it to decisions.md → "New questions" and stop.

## How agents work together
- The lead session (PM role) splits work into tasks. One agent per task, own files only.
- Order within a slice: db-engineer → backend-engineer ∥ qa-engineer (tests from the spec) →
  security-reviewer → fixes → **human review** → commit.
- Reviewers (security, QA review mode) report findings. They do not rewrite production code.
