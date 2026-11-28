# ADR-0001: Modular monolith with enforced module boundaries

Status: Accepted (revised 2026-11-28, supersedes the previous layering decision)
Date: 2026-11-28
Related decisions: D-01, D-03, D-15, D-22
Related docs: `docs/architecture.md` §1.1, §2, SRS §10.1, CLAUDE.md "Backend structure"

## Context

The product is a multi-tenant SaaS with distinct domain areas (auth, menu, tables, dining, cart, order, payment, review, notification, subscription, analytics, platform admin). SRS §10.1 explicitly recommends a modular monolith and advises against microservices for the MVP. The team is small; one logical database (D-03) keeps cross-aggregate consistency simple (orders + outbox + idempotency all share a transaction).

We still want module boundaries to be real so cross-tenant bugs can't sneak in through a shortcut import, and so extracting a module later is a scoped refactor.

The original ADR (see "Previous decision" below) prescribed a per-module `api / application / domain / infrastructure` layering with entities owned by each module. The product owner has revised this: the team prefers a traditional Spring layout (`controller / service / repository / dto`) that matches what most Spring developers already know, and prefers a single location for JPA entities so the ORM configuration, auditing and tenant discriminator wiring are all in one place.

## Decision

- Single Spring Boot 4.1 deployable (`backend/`), single logical MySQL 8.4 database.
- Java base package `lk.qrmenu`. One sub-package per module: `auth, tenant, restaurant, menu, table, dining, cart, order, payment, review, notification, subscription, analytics, platformadmin`, plus `shared`.
- **Per-module folders:** every module uses `controller`, `service`, `repository`, `dto`, `exception`, `config`.
  - Controllers only in `*.controller` (return DTOs, never entities).
  - Services only in `*.service` (hold `@Transactional` boundaries, orchestration, cross-module calls, outbox publishing).
  - Spring Data repositories only in `*.repository`.
  - Request/response DTOs only in `*.dto` (Java records).
  - Module-local exceptions only in `*.exception`.
  - Spring `@Configuration` beans only in `*.config`.
- **Single entity registry:** **ALL JPA entities for the whole backend live in `lk.qrmenu.shared.model`** — `AuditLog`, `OutboxEvent`, `IdempotencyRecord` now; `FoodItem`, `Order`, `OrderItem`, `Review`, `DiningSession`, etc. as they are added. Modules import entities from `shared.model`. No module keeps its own entities.
- **Shared also hosts:** `shared.config`, `shared.exception`, `shared.ratelimit`, `shared.storage`, `shared.tenancy`, `shared.web`, `shared.controller` (cross-cutting controllers such as `MediaController`), `shared.service` (cross-cutting services such as `AuditService`, `OutboxWriter`, `OutboxRelay`, `IdempotencyService`, `PricingCalculator`), `shared.repository` (cross-cutting Spring Data repositories for outbox, idempotency, audit log).
- **Cross-module access is service-to-service only.** A module reaches another module only through its `service` layer; it must never import another module's `controller`, `repository`, `dto` or module-local `exception`. Cross-aggregate side effects use domain events through the transactional outbox (ADR-0004), not direct writes.
- **Internal layer direction:** `controller → service → repository`. `service` may also depend on `shared.*`. `repository` depends only on `shared.model` + Spring Data.
- **Enforcement:** ArchUnit tests in `backend/src/test/java/architecture/` (owned by qa-engineer) fail the build on violation. Rules (updated):
  1. Classes in `*.controller` of module A must not import from any package of module B other than `B.service` and `B.dto`.
  2. Classes outside `*.service` (and outside `shared.service`) must not call Spring Data repositories.
  3. No controller returns a `@Entity` (anything under `lk.qrmenu.shared.model`).
  4. All repository calls occur inside `@Transactional` methods.
  5. No `@Entity` class exists outside `lk.qrmenu.shared.model`.
  6. No class outside `lk.qrmenu.shared.service` / `shared.repository` writes to `audit_log` or `outbox_event` entities directly — they go through `AuditService` / `OutboxWriter`.
- No in-JVM locks for correctness; no sticky-session assumptions. The monolith must run as N instances with no code change (D-16, D-18).

## Consequences

Positive:
- Layout matches standard Spring tutorials; new developers find their way quickly.
- A single `shared.model` means `@TenantId`, `@EntityListeners` (auditing), optimistic locking and Flyway/Hibernate wiring are reviewed in one place.
- One transaction still covers order + outbox + idempotency + audit — the DB and the transactional-boundary story are unchanged.
- Cross-module coupling is still narrow: only `service` + `dto` are importable across modules.

Negative:
- `shared.model` grows large over time and needs internal sub-packaging discipline (by aggregate) to stay readable.
- Entities are physically separated from the module that "owns" them. Business rules that previously lived on the entity move into the owning module's `service` layer. Reviewers must watch for anemic-domain drift.
- ArchUnit rules changed; the qa-engineer must update the rule set in lockstep with this ADR.

Neutral:
- Horizontal scale is still possible from day one (stateless + Redis fan-out + outbox with SKIP LOCKED). MVP still deploys a single instance (SRS §9, cost).
- The module list and the dependency graph in `docs/architecture.md` §2 are unchanged; only the inside of each module changes.

---

## Previous decision

> **Superseded 2026-11-28 by owner decision.** Kept for history. Do not follow this
> layering for new code — see the "Decision" section above.

### Context (original)

The product is a multi-tenant SaaS with distinct domain areas (auth, menu, tables, dining, cart, order, payment, review, notification, subscription, analytics, platform admin). SRS §10.1 explicitly recommends a modular monolith and advises against microservices for the MVP. The team is small; one logical database (D-03) simplifies cross-aggregate consistency (orders + outbox + idempotency all share a transaction).

At the same time we want the module boundaries to be real so that (a) cross-tenant bugs can't sneak in through a shortcut import of another module's repository, and (b) if a module ever needs to be extracted into a service post-MVP, the surgery is small.

### Decision (original)

- Single Spring Boot 4.1 deployable (`backend/`), single logical MySQL 8.4 database.
- Java base package `lk.qrmenu`. One sub-package per module: `shared, auth, tenant, restaurant, menu, table, dining, cart, order, payment, review, notification, subscription, analytics, platformadmin`.
- Each module has strict internal layers: `api → application → domain → infrastructure`. Entities never leave controllers. DTOs are Java records.
- Cross-module calls go through **public application-service interfaces only**. No other module may import classes from another module's `domain` or `infrastructure` packages.
- Cross-module side effects that cross aggregate boundaries use domain events via the transactional outbox (ADR-0004), not direct writes.
- Enforcement: ArchUnit tests in `backend/src/test/java/architecture/` (owned by qa-engineer) fail the build on violation.
- No in-JVM locks for correctness; no sticky-session assumptions. The monolith must run as N instances with no code change (D-16, D-18).

### Consequences (original)

Positive:
- One transaction can cover order + outbox + idempotency + audit, which eliminates the classic distributed-transaction problem for the MVP's most important workflow.
- New developers see a clear map (the module list) and an enforced rule set.
- Extracting a module later (e.g. `analytics` for heavy reporting) is a scoped refactor, not a rewrite, because every call site already goes through an interface.

Negative:
- ArchUnit rules add maintenance (every new package needs the matching rule). Acceptable: the rules are few and the check runs in seconds.
- Shared DB schema means a careless migration can break any module. Mitigated by migration review and Flyway forward-only discipline.

Neutral:
- Horizontal scale is possible from day one (stateless + Redis fan-out + outbox with SKIP LOCKED), but we deploy a single instance for MVP (SRS §9, cost).
