# ADR-0001: Modular monolith with enforced module boundaries

Status: Accepted
Date: 2026-11-28
Related decisions: D-01, D-03, D-15, D-22
Related docs: `docs/architecture.md` §1.1, §2, SRS §10.1, CLAUDE.md "Backend structure"

## Context

The product is a multi-tenant SaaS with distinct domain areas (auth, menu, tables, dining, cart, order, payment, review, notification, subscription, analytics, platform admin). SRS §10.1 explicitly recommends a modular monolith and advises against microservices for the MVP. The team is small; one logical database (D-03) simplifies cross-aggregate consistency (orders + outbox + idempotency all share a transaction).

At the same time we want the module boundaries to be real so that (a) cross-tenant bugs can't sneak in through a shortcut import of another module's repository, and (b) if a module ever needs to be extracted into a service post-MVP, the surgery is small.

## Decision

- Single Spring Boot 4.1 deployable (`backend/`), single logical MySQL 8.4 database.
- Java base package `lk.qrmenu`. One sub-package per module: `shared, auth, tenant, restaurant, menu, table, dining, cart, order, payment, review, notification, subscription, analytics, platformadmin`.
- Each module has strict internal layers: `api → application → domain → infrastructure`. Entities never leave controllers. DTOs are Java records.
- Cross-module calls go through **public application-service interfaces only**. No other module may import classes from another module's `domain` or `infrastructure` packages.
- Cross-module side effects that cross aggregate boundaries use domain events via the transactional outbox (ADR-0004), not direct writes.
- Enforcement: ArchUnit tests in `backend/src/test/java/architecture/` (owned by qa-engineer) fail the build on violation. Rules listed in `docs/architecture.md` §2.2.
- No in-JVM locks for correctness; no sticky-session assumptions. The monolith must run as N instances with no code change (D-16, D-18).

## Consequences

Positive:
- One transaction can cover order + outbox + idempotency + audit, which eliminates the classic distributed-transaction problem for the MVP's most important workflow.
- New developers see a clear map (the module list) and an enforced rule set.
- Extracting a module later (e.g. `analytics` for heavy reporting) is a scoped refactor, not a rewrite, because every call site already goes through an interface.

Negative:
- ArchUnit rules add maintenance (every new package needs the matching rule). Acceptable: the rules are few and the check runs in seconds.
- Shared DB schema means a careless migration can break any module. Mitigated by migration review and Flyway forward-only discipline.

Neutral:
- Horizontal scale is possible from day one (stateless + Redis fan-out + outbox with SKIP LOCKED), but we deploy a single instance for MVP (SRS §9, cost).
