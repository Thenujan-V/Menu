# QR Menu SaaS — QA Test Plan

**Status:** Phase 0 draft — pending human gate approval before Phase 1 begins.
**Owner:** qa-engineer.
**Last updated:** 2026-11-28.
**Companions:** `docs/qa/traceability.md`, `docs/features/*.md`, `docs/architecture.md`, `docs/decisions.md`.

---

## 1. Objectives and scope

### 1.1 Goal
Provide continuous, automated confidence that every acceptance criterion in every feature file is
met before a phase gate is approved. Tests are written from the OpenAPI contract and feature files,
not from the implementation — the implementation is assumed wrong until a test proves otherwise.

### 1.2 In scope
- Backend Java application (`backend/`) from Phase 1 onwards.
- All REST endpoints under `/api/**` (staff/admin, JWT) and `/api/public/**` (customers, opaque
  token).
- WebSocket STOMP endpoint `/ws` and notification delivery.
- Database invariants: uniqueness constraints, tenant isolation, outbox consistency, idempotency.
- Module-boundary and architectural rules (ArchUnit).
- Concurrency invariants called out in SRS §14.2 and §14.3.
- Security regressions for every Critical/High finding published in `docs/security/findings-*.md`.
- Non-functional performance targets from SRS §9 (Phase 5 and Phase 11).

### 1.3 Out of scope (until Phase 12+)
- Frontend / browser E2E tests. Frontend is not active until after Phase 11.
- Real payment-gateway processing (not in MVP scope).
- Mobile-native apps.
- Disaster-recovery drills (devops-engineer owns these; QA writes the assertions only).

---

## 2. Test suites

### 2.1 Unit tests
**Location:** `backend/src/test/java/**/unit/`
**Framework:** JUnit 5, Mockito (via Spring's mock support), AssertJ.
**Goals:**
- Domain objects and value objects: `OrderStateMachine`, `PricingCalculator`, `PartyLabelAllocator`,
  `IdempotencyService`, `ImageUploadValidator`, `RateLimitService`, slug validation logic.
- Application services in isolation (all dependencies mocked/stubbed).
- No Spring context, no network, no containers. Must finish in < 30 s total.

**Naming:** `{ClassName}Test`, methods named `{REQ_ID}_{behaviourCamelCase}` where a requirement
is targeted (e.g. `OR06_pricingCalculator_serviceChargeOnTaxOff_correctTotal`). Pure internal tests
that do not map to a single requirement ID use descriptive method names only.

### 2.2 Integration tests
**Location:** `backend/src/test/java/**/it/`
**Framework:** JUnit 5, Spring Boot Test (`@SpringBootTest`), Testcontainers 2 (MySQL 8.4,
Redis, Keycloak 18.0.2 via `testcontainers-keycloak` library), RestAssured or MockMvc.
**Container images pinned:**
- MySQL: `mysql:8.4`
- Redis: `redis:7`
- Keycloak: `quay.io/keycloak/keycloak:18.0.2`
- MinIO (S3-compatible): `minio/minio` (latest stable, `s3` profile)
- Azurite (Azure Blob): `mcr.microsoft.com/azure-storage/azurite` (latest stable, `azure` profile)

**Goals:**
- One test class per feature slice (e.g. `AuthTenancyIT`, `TableQrIT`, `OrderSubmissionIT`).
- One test method per acceptance criterion, named after the requirement ID.
- Idempotency: submit the same `Idempotency-Key` twice, expect identical responses, one DB row.
- Outbox relay: commit a business action, assert the outbox row exists and is eventually marked
  sent; simulate relay restart mid-batch and assert at-least-once with no duplicate business effect.
- Tenant isolation: for every new staff endpoint, Restaurant B's authenticated user must receive
  403 or 404 on Restaurant A's resource. Deactivated staff must receive 401/403.
- Subscription gating: every ordering/review endpoint returns `403 ORDERING_NOT_SUBSCRIBED` when
  the restaurant's Ordering subscription is inactive.
- Storage: the same contract test (`StorageContractIT`) runs against LOCAL (temp-dir), S3 (MinIO
  container), and AZURE_BLOB (Azurite container).

**DB state:** `@BeforeEach` truncates all tenant-owned tables (or the class uses a dedicated
Flyway-cleaned schema). Tests never depend on order of execution.

### 2.3 Concurrency tests
**Location:** `backend/src/test/java/**/concurrency/`
**Framework:** JUnit 5, `ExecutorService` + `CountDownLatch` (all workers start together),
Awaitility, RestAssured (against a running `@SpringBootTest` with Testcontainers).
**Tool:** `java.util.concurrent.CountDownLatch` for barrier synchronization; Awaitility for
eventual-consistency assertions on the outbox/notifications.

**Goals:** Prove DB invariants hold under simultaneous load. The N values to use:
- N = 2 — basic race condition proof.
- N = 10 — moderate contention.
- N = 100 — high contention (for QR scan and idempotency specifically).

**Key concurrency tests (examples; named after requirement IDs):**

| Test method name | Scenario | Assert |
|---|---|---|
| `QR10_twoSimultaneousScansJoinOneSession` | 2 simultaneous first-scans on a table with no party | Exactly one party A created, others see `CHOICE_REQUIRED`. |
| `QR11_hundredParallelScansNeverDuplicateLabel` | 100 simultaneous first-scans | Exactly one party A, no duplicate `party_label` in DB. |
| `QR12_fiftySimultaneousNewParty_capsAtMax` | 50 simultaneous `new-party` on a table capped at 4 | Exactly 3 new parties (B, C, D), rest get `409 TABLE_FULL`. |
| `OR12_twentyParallelSubmits_sameKey_exactlyOneOrder` | 20 parallel submits with the same `Idempotency-Key` | Exactly 1 order row, 20 identical 201 responses. |
| `OR12_duplicateSubmissionReturnsSameOrder` | Retry after simulated lost response | Same order public ID returned, no second order row. |
| `OR10_fiftyParallelSubmits_uniqueOrderNumbers` | 50 concurrent order submissions in one restaurant/day | All order numbers distinct; no gaps. |
| `CA01_fiveParallelAccepts_exactlyOneHistoryRow` | 5 parallel accept calls on one PENDING order | Status = ACCEPTED, exactly 1 `order_status_history` row. |
| `CA02_acceptAndRejectSimultaneous_oneWinsOneConflict` | Accept + reject in parallel | One transition wins; other gets `409 INVALID_TRANSITION`; consistent history. |
| `RV05_tenParallelDuplicateReviews_exactlyOneCreated` | 10 concurrent reviews for the same order item | Exactly 1 review, 9 get `409 REVIEW_ALREADY_EXISTS`. |
| `RV06_twentyConcurrentReviews_ratingAggregatesCorrect` | 20 simultaneous reviews on one food item | `rating_count = 20`, `rating_sum` matches sum of individual ratings. |
| `CA_orderCounter_noGaps_underLoad` | 50 concurrent submissions | `restaurant_order_counter` has no gaps; all numbers unique per restaurant per day. |

**Failure condition:** any test that finds a DB invariant violated (duplicate party label, duplicate
order, wrong aggregate) is treated as a **production bug**, not a flaky test. Never skip or retry
away a genuinely failing concurrency test.

### 2.4 Security regression tests
**Location:** `backend/src/test/java/**/security/`
**Framework:** JUnit 5, RestAssured, Spring Boot Test (with Testcontainers).
**Input:** Every T-ID from `docs/security/threat-model.md`. That document is authored by the
security-reviewer in Phase 0. Each Critical or High finding from any subsequent
`docs/security/findings-{phase}.md` gets its own test method added here.

**Test naming:** `{T_ID}_{shortBehaviourCamelCase}` (e.g. `T05_crossTenantOrderRead_returns404`).

**Standard security regression checks (always present regardless of threat model):**
- Cross-tenant read: authenticated staff of Restaurant B cannot retrieve any resource owned by
  Restaurant A by ID guessing, path manipulation or header tampering.
- Role escalation: CASHIER/KITCHEN cannot call MANAGER/OWNER endpoints; MANAGER cannot create
  OWNER-level staff.
- Customer token on staff endpoints: `X-Customer-Session` on `/api/**` returns 401.
- JWT algorithm confusion: a token signed with `alg: none` or HS256 is rejected.
- Deactivated staff: a request with a still-valid JWT but a disabled `restaurant_user` row is
  rejected within the cache TTL (at most 60 s, immediately on cache eviction).
- Ordering subscription gating: every gated endpoint returns `403 ORDERING_NOT_SUBSCRIBED` when
  the subscription is EXPIRED or SUSPENDED.
- Rate limit enforcement: the QR resolve, party creation, order submit and review submit endpoints
  return `429` with a `Retry-After` header after the configured limit.
- Image upload: a file exceeding 5 MB, an SVG, a polyglot (PNG bytes renamed .jpg), and a file
  with EXIF GPS data are all rejected or stripped correctly.
- Audit completeness: for every action listed in `docs/architecture.md §3.9`, the test asserts
  that an `audit_log` row is written with the correct `action`, `actor_type`, and `target_type`.
- WebSocket cross-tenant subscribe: a staff member of Restaurant B subscribing to Restaurant A's
  topic receives an ERROR frame and no messages.
- PLATFORM_ADMIN isolation: a PLATFORM_ADMIN token without `X-Restaurant-Id` cannot trigger
  `@TenantId`-scoped queries via any restaurant endpoint.

### 2.5 ArchUnit tests
**Location:** `backend/src/test/java/**/unit/arch/` (run as standard unit tests, no containers).
**Framework:** ArchUnit (Spring Boot 4 compatible version).

**Rules enforced:**
1. No class in `*.api` or `*.application` of module A imports any class from `*.domain` or
   `*.infrastructure` of a different module B.
2. No class outside a module's own `*.application` package directly instantiates or calls a
   Spring Data repository interface from that module.
3. No `@RestController` method has a return type that is or extends a JPA `@Entity`.
4. All JPA `@Repository` interfaces live exclusively under `*.infrastructure`.
5. Every JPA entity class annotated with a tenant-scoped table (i.e. the entity carries
   `restaurant_id`) must also be annotated with Hibernate `@TenantId` on that field.
6. No business module (`menu`, `order`, `dining`, `review`, etc.) imports from another business
   module's `infrastructure` or `domain` package directly (cross-module calls go only through
   public `application` service interfaces).
7. No `double` or `float` field is declared on any entity or DTO that holds a monetary value
   (field name contains `price`, `total`, `subtotal`, `tax`, `charge`, `amount`, `rate`).
8. All DTO classes used as `@RestController` request/response bodies are Java `record` types.

---

## 3. Environments and fixtures

### 3.1 Testcontainers compose
Integration and concurrency tests use Testcontainers 2. A shared `@Container` base class
(`AbstractIntegrationTest`) starts:
- MySQL 8.4 — Flyway runs all migrations on first start; truncated (not dropped) between test
  classes to avoid re-migration overhead.
- Redis 7 — flushed with `FLUSHALL` before each test class.
- Keycloak 18.0.2 — realm `qrmenu` imported from
  `backend/src/test/resources/keycloak/qrmenu-test-realm.json` (devops-engineer provides this
  export with the `qrmenu-test-cli` direct-access-grant client enabled). Keycloak is started once
  per JVM (shared across test classes via a `static` container).

### 3.2 Keycloak realm fixture
The test realm export must include:
- Realm `qrmenu` with the issuer matching the Testcontainers-assigned port.
- Client `qrmenu-backend` (confidential, service-account `manage-users`).
- Client `qrmenu-test-cli` (direct-access grants enabled, password grant allowed for test users).
- Pre-seeded test user `testowner@qrmenu.test` with role `PLATFORM_ADMIN` (for admin tests) and a
  verified email.
- Brute-force detection off in the test realm (to avoid lockouts during concurrency tests).

### 3.3 Seeded database fixtures
A Flyway test-only migration `V9999__test_seed.sql` (never applied outside the `test` profile)
seeds:
- Two restaurants: `restaurant_a` (ACTIVE, PUBLISHED, Ordering subscription ACTIVE) and
  `restaurant_b` (ACTIVE, PUBLISHED, Ordering subscription ACTIVE).
- One staff user per restaurant (OWNER + CASHIER for each).
- One menu category and three food items per restaurant (mix of available/unavailable).
- One restaurant table per restaurant with one active QR code.
- Platform configuration defaults (`registration.requiresApproval=false`,
  `review.autoHideThreshold=3`).

### 3.4 Deterministic clocks
Any test that depends on "today's date" (order numbers, review window, analytics midnight
boundary) injects a `java.time.Clock` fixed to a known instant (e.g. `2026-01-15T10:00:00Z`,
which is `2026-01-15` in `Asia/Colombo` and still `2026-01-15` UTC). Tests that need a date
boundary cross inject two instants bracketing the boundary.

---

## 4. Test naming convention

Every test method that covers a requirement ID must be named:

```
{REQ_ID}_{behaviourCamelCase}
```

Examples:
- `OR12_duplicateSubmissionReturnsSameOrder`
- `QR11_hundredParallelScansNeverDuplicateLabel`
- `AU07_deactivatedCashierRejectedWithinCacheTtl`
- `RV05_duplicateReviewSameOrderItem_returns409`
- `CA01_fiveParallelAccepts_exactlyOneHistoryRow`

When a single test method covers multiple requirement IDs, use the primary ID and list the others
in a `@DisplayName` annotation.

Tests marked `@Tag("pending")` cover an endpoint not yet implemented. They must compile but are
expected to fail until the implementation lands. The phase verdict includes a count of `pending`
tests and they do not count toward PASS.

---

## 5. Coverage expectations and phase gates

### 5.1 Per-phase gate rule
A phase gate is PASS only when:
1. Every acceptance criterion listed in the feature file(s) for that phase has at least one
   passing test named after its requirement ID or AC label.
2. Every concurrency AC (those prefixed with `§14` in the feature file) has a test in the
   `concurrency` suite.
3. Every new staff endpoint has a cross-tenant isolation test (Restaurant B → Restaurant A's
   resource returns 403/404).
4. Zero tests are `FAILING`. Tests are `@Tag("pending")` only if the endpoint does not yet exist
   and the test was written speculatively against the OpenAPI contract.
5. The ArchUnit suite is green.
6. The security-reviewer has issued PASS for that phase (or PASS-WITH-NOTES with all notes
   resolved).

### 5.2 Per-phase coverage targets

| Phase | Feature files | Key focus |
|---|---|---|
| 1 | 01-foundation | ArchUnit suite green; storage contract on all 3 adapters; outbox at-least-once; image validator |
| 2 | 02-auth-tenancy | AU-01..AU-09, SA-01; deactivated-staff test; cross-tenant header test; Keycloak compensation |
| 3 | 03-restaurant-profile, 04-menu-management | RE-01..RE-10, ME-01..ME-19; audit on tax change; image validation; cache eviction |
| 4 | 05-tables-qr, 06-dining-customer-sessions | QR-01..QR-12; concurrency suite: QR10, QR11, QR12 (2/10/100) |
| 5 | 07-public-menu | CU-01..CU-15; cache correctness; p95 < 500 ms load test |
| 6 | 08-cart-ordering | OR-01..OR-15; idempotency suite; concurrency OR-12; p95 < 1 s load test |
| 7 | 09-cashier-orders-payments | CA-01..CA-14; concurrency CA01, CA02; bill snapshot correctness |
| 8 | 10-notifications | NT-01..NT-07; WebSocket cross-tenant subscribe; reconnect recovery; relay restart |
| 9 | 11-reviews-moderation | RV-01..RV-13; concurrency RV05, RV06; moderation audit |
| 10 | 12-analytics, 13-platform-admin-subscriptions | AN-01..AN-09, SA-02..SA-12; subscription gating; expiry job idempotency |
| 11 | All | Full security regression; all load tests; failure-recovery suite |

---

## 6. Non-functional checks

These are performance goals from SRS §9. They are described here and executed in Phase 5 and
Phase 11 (as part of the hardening phase). They are not part of the standard `./mvnw verify`
run; they are invoked explicitly by the QA engineer.

| Target | Threshold | Tool | Phase |
|---|---|---|---|
| Public menu API (`GET /api/public/restaurants/{slug}/menu`) | p95 < 500 ms | k6 or Gatling script in `docs/qa/load/` | Phase 5 and Phase 11 |
| Order submit API (`POST /api/public/orders`) | p95 < 1 s | k6 or Gatling | Phase 6 and Phase 11 |
| QR scan → usable menu (resolve + menu fetch) | p95 < 3 s end-to-end | k6 script simulating mobile | Phase 11 |
| Analytics date-range query (1 year / 50 k orders) | < 1 s | Dedicated DB integration test | Phase 10 |

**Test parameters for local load tests:**
- Concurrency: 50 virtual users (menu), 50 virtual users (order submit).
- Dataset: 200 food items, 10 categories, 10 tables, 4 live parties.
- Backend: single instance, Testcontainers MySQL + Redis (not a production host), so the threshold
  is a minimum bar — production on proper hardware must do better.

The load test scripts live in `docs/qa/load/` and are version-controlled. They are referenced in
the Phase 5, 6 and 11 verdict reports.

---

## 7. Reporting

### 7.1 Slice verdict
After running `./mvnw verify` at the end of a phase, the QA engineer writes
`docs/qa/verdict-phase-{N}.md` containing:
- Date and git commit hash.
- `./mvnw verify` exit code and total test counts (passed / failed / pending / skipped).
- For any `FAILING` test: the full test method name, the failure message, a root-cause guess, and
  the owning agent (backend-engineer or db-engineer depending on whether it is a code or schema
  issue).
- Verdict: **PASS** (zero failing, all ACs covered) or **BLOCKED** (one or more ACs not covered or
  failing).
- Updated `traceability.md` with statuses set to `COVERED`, `PARTIAL`, or `FAILING`.

### 7.2 Security regression note
If the security-reviewer publishes `docs/security/findings-{N}.md` with any Critical or High
findings, the QA engineer adds regression tests to the `security/` suite within the same phase and
includes a note in the verdict referencing the finding IDs.

### 7.3 Traceability maintenance
`docs/qa/traceability.md` is the single source of truth for requirement → test name → status
mapping. It is updated by the QA engineer at the end of each phase. No human or other agent should
edit the `Test(s)` or `Status` columns — only the QA engineer updates those.

---

## 8. Phase 0 exit criteria

This test plan is itself the Phase 0 QA deliverable. The phase 0 gate requires:

1. `docs/qa/test-plan.md` (this file) is approved by the human (the product owner).
2. `docs/qa/traceability.md` lists every requirement ID extracted from all feature files
   (`AU-01..AU-09`, `SA-01..SA-12`, `RE-01..RE-10`, `ME-01..ME-19`, `QR-01..QR-12`,
   `CU-01..CU-15`, `OR-01..OR-15`, `CA-01..CA-14`, `NT-01..NT-07`, `RV-01..RV-13`,
   `AN-01..AN-09`) with `Status = NOT_IMPLEMENTED` and empty `Test(s)` columns.
3. The traceability table also includes rows for the eleven SRS non-negotiable rules from
   `CLAUDE.md §"Non-negotiable rules"`.
4. No test code has been written yet. This is a planning document only.

---

## 9. Phase 3 test scenarios — Restaurant profile & branding

**Feature file:** `docs/features/03-restaurant-profile.md`
**Test classes:** `RestaurantProfileIT`, `RestaurantProfileSecurityTest`
**All tests are `@Tag("pending")` until Phase 3 endpoints are implemented.**

### 9.1 Role enforcement (AC1, RE-02)
- CASHIER calling `PUT /api/restaurants/me` returns `403 ROLE_INSUFFICIENT`.
- KITCHEN calling `PUT /api/restaurants/me` returns `403 ROLE_INSUFFICIENT`.
- OWNER and MANAGER calling `PUT /api/restaurants/me` succeeds with `200`.
- Each successful `PUT` writes an `audit_log` row with `actor_user_id` populated and
  changed fields in `metadata`.

### 9.2 Image validation for logo and cover (AC2, RE-03/04)
- `POST /api/restaurants/me/logo` with non-image bytes returns `422`.
- `POST /api/restaurants/me/logo` with file > 5 MB returns `422`.
- `POST /api/restaurants/me/logo` with a valid JPEG returns `200` with `logoUrl`.
- `POST /api/restaurants/me/cover` when a previous cover exists: an `outbox_event` row
  with `event_type = STORAGE_OBJECT_DELETE` and the old key in payload is emitted within
  the same DB transaction; the new URL is served immediately.

### 9.3 Slug validation and redirect (AC3, RE-09)
- Slug with < 3 chars returns `422 SLUG_INVALID`.
- Slug with > 60 chars returns `422 SLUG_INVALID`.
- Slug with uppercase letters returns `422 SLUG_INVALID`.
- Slug with non-`[a-z0-9-]` chars returns `422 SLUG_INVALID`.
- Slug matching another restaurant's current slug returns `409 SLUG_IN_USE`.
- Reserved slugs (`admin`, `api`, `www`) return `422 SLUG_RESERVED`.
- After rename, old slug appears in `restaurant_slug_history`; calling the slug-resolver
  endpoint returns a 301 redirect or redirect DTO pointing to the new slug.
- Retired slug cannot be claimed by another restaurant (409 from history UNIQUE).

### 9.4 Publish requirements (AC4, RE-10)
- `POST /api/restaurants/me/publish` without logo returns `422 PUBLISH_REQUIREMENTS_NOT_MET`
  with `missing: ["logo"]`.
- `POST /api/restaurants/me/publish` without opening hours returns `422 PUBLISH_REQUIREMENTS_NOT_MET`
  with `missing: ["openingHours"]`.
- Unpublished restaurant slug → public API returns non-200 (deferred to Phase 5 when
  `GET /api/public/restaurants/{slug}/menu` is wired).

### 9.5 Opening hours validation (AC5, RE-05)
- Overlapping ranges on the same day return `422`.
- `closes_at < opens_at` without `crossesMidnight=true` returns `422`.
- `closed=true` with non-midnight time ranges returns `422`.
- Valid multi-range day (e.g. 11:00–14:00 and 18:00–22:00) is accepted and persisted.
- Cross-midnight range with `crossesMidnight=true` is accepted.

### 9.6 Service charge / tax toggle (AC7, RE-08)
- Disabling service charge via `PUT /api/restaurants/me` sets `service_charge_enabled=0`
  in DB; `tax_enabled` and `tax_rate` are unchanged.
- The toggle writes an `audit_log` row (D-08).
- Snapshot invariance for prior orders is a Phase 6 assertion (orders not yet persistable).

### 9.7 Cross-tenant security (AC6, D-22)
- Restaurant B's owner using `X-Restaurant-Id: <A's public ID>` is rejected with `403
  TENANT_MISMATCH` on every mutation endpoint (`GET/PUT /api/restaurants/me`,
  `PUT /api/restaurants/me/opening-hours`, `PUT /api/restaurants/me/slug`,
  `POST /api/restaurants/me/publish`).
- Error response body must not contain Restaurant A's name or internal ID.
- CASHIER using Restaurant B's `X-Restaurant-Id` returns `403 TENANT_MISMATCH` (no
  membership in B).
- Unauthenticated requests return `401`.

### 9.8 DB-level constraint regression (from docs/db/handoff-phase-03.md §6)
These tests exercise MySQL CHECK constraints directly via JDBC (no HTTP layer):
- `service_charge_rate > 100` violates CHECK.
- `published=1` with `published_at=NULL` violates CHECK.
- `logo_storage_provider NOT NULL` with `logo_storage_key=NULL` violates CHECK.
- `restaurant_opening_hours.day_of_week = 0` or `= 8` violates CHECK.
- `max_parties_per_table = 0` violates CHECK.
- `restaurant_slug_history` UNIQUE(slug) prevents two restaurants claiming the same old slug.

### 9.9 Deferred assertions
- **RE-10 public API 404**: The assertion that `GET /api/public/restaurants/{slug}/menu` returns
  `404` for an unpublished restaurant is deferred to Phase 5 when the public menu endpoint
  exists. Tracked in traceability as `NOT_IMPLEMENTED` for RE-10 (public-API part).
- **RE-08 order snapshot invariance**: Asserting that existing persisted `OrderSnapshot`
  rows are not mutated when service-charge settings change is deferred to Phase 6
  (orders not persistable in Phase 3). Tracked under `NNR-04c` and `OR-11`.
- **RE-01 / RE-06 / RE-07**: Full CRUD test for `GET /api/restaurants/me` including
  all profile fields (currency, language) will be added when backend-engineer completes
  the GET endpoint. Tracked as `NOT_IMPLEMENTED`.

---

## Appendix A — Test directory structure (target, Phase 1+)

```
backend/src/test/java/lk/qrmenu/
  unit/
    arch/
      ArchUnitModuleBoundaryTest.java
      ArchUnitLayeringTest.java
      ArchUnitEntityDtoTest.java
    shared/
      PricingCalculatorTest.java
      IdempotencyServiceTest.java
      ImageUploadValidatorTest.java
      OrderStateMachineTest.java
      PartyLabelAllocatorTest.java
    ... (one package per module)
  it/
    foundation/
      StorageContractIT.java          -- runs against LOCAL, S3, AZURE_BLOB adapters
      OutboxRelayIT.java
      RateLimitIT.java
    auth/
      AuthTenancyIT.java
    restaurant/
      RestaurantProfileIT.java
    menu/
      MenuManagementIT.java
    table/
      TableQrIT.java
    dining/
      DiningSessionIT.java
    cart/
      CartOrderingIT.java
    cashier/
      CashierOrderIT.java
    notification/
      NotificationWebSocketIT.java
    review/
      ReviewModerationIT.java
    analytics/
      AnalyticsIT.java
    platformadmin/
      PlatformAdminIT.java
  concurrency/
    DiningSessionConcurrencyTest.java  -- QR10, QR11, QR12
    OrderConcurrencyTest.java          -- OR10, OR12
    CashierConcurrencyTest.java        -- CA01, CA02
    ReviewConcurrencyTest.java         -- RV05, RV06
  security/
    CrossTenantSecurityTest.java
    AuthSecurityTest.java
    WebSocketSecurityTest.java
    ImageUploadSecurityTest.java
    AuditCompletenessTest.java
    SubscriptionGatingSecurityTest.java
```
