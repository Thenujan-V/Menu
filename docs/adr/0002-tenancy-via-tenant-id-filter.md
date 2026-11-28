# ADR-0002: Tenant isolation via Hibernate `@TenantId` discriminator + `TenantContext`

Status: Accepted
Date: 2026-11-28
Related decisions: D-22, D-15, D-03
Related docs: `docs/architecture.md` §3.1, §4, SRS §13, CLAUDE.md non-negotiable #1

## Context

SRS §13 and CLAUDE.md rule #1 require that no query ever returns another restaurant's rows. The decision in D-22 is to use a discriminator column (`restaurant_id`) on every tenant-owned table, and to fit it onto Hibernate 6/7's `@TenantId` feature. D-15 allows one user to belong to several restaurants; the active tenant must come from a header that is itself validated against membership on every request — never trusted on its own (SRS §13.2).

Alternatives considered:
- **Schema per tenant**: strongest isolation, impossible operational cost for a small team (N migrations, N connections), and no benefit over a correctly-enforced discriminator for our data volume.
- **Database per tenant**: same problems, worse.
- **Row-level security (MySQL has none analogous to PostgreSQL)**: not available in MySQL 8.4.
- **Hand-written `WHERE restaurant_id = ?` in every repository**: works, but any missed clause is a leak. Not safe enough.

## Decision

- Every tenant-owned entity has `restaurant_id BIGINT NOT NULL` and declares it with Hibernate 7's `@TenantId` annotation. Hibernate silently appends the clause to every query on that entity.
- A request-scoped `TenantContext` holds the current tenant id. `CurrentTenantIdentifierResolver` reads it.
- `TenantContext` is populated by one of two filters in the security chain:
  - Staff chain: `RestaurantMembershipFilter` reads `X-Restaurant-Id`, validates it against `RestaurantUser` (D-15), and sets the context. Mismatch → `403 TENANT_MISMATCH`.
  - Public chain: `TenantResolutionFilter` resolves from QR token / customer-session / slug (in that order) and sets the context.
- Platform-admin requests set `TenantContext` to a `PLATFORM` sentinel that suppresses the `@TenantId` filter for the small set of cross-tenant queries; every endpoint that uses this is explicitly tested.
- Dictionary tables with no tenant (`subscription_plan`, `ingredient`, `allergen`, `user`, `platform_audit`, `outbox_event`) are whitelisted and documented in `docs/db/schema.md`.
- An ArchUnit rule ensures no service method runs a repository call without having `TenantContext` set; an integration test harness runs each repository with empty context and asserts it fails.

## Consequences

Positive:
- A developer cannot forget the tenant clause — Hibernate adds it. The only way to leak is to intentionally disable the filter, which requires a visible code smell (grep-able).
- Supports D-15 cleanly: the user can have several memberships; which one is active is a per-request decision validated by the filter.

Negative:
- Entities that are legitimately global need explicit whitelisting; forgetting one causes a runtime error on the first query. Acceptable, and listed in the schema doc.
- The `PLATFORM` sentinel is a surface area for mistakes. Mitigated by concentrating all platform-admin controllers under `/api/platform/**` and covering them with integration tests that assert cross-tenant visibility only on those endpoints.
