# QR Menu SaaS — Architecture (Phase 0 Contract)

Status: Draft for human gate, Phase 0.
Owners: architect. Binding for every downstream agent.
Companions: `docs/decisions.md` (authoritative decisions), `docs/overview.md`, `docs/requirements.md`, `docs/features/*.md`, `docs/db/schema.md` (db-engineer), `docs/api/openapi.yaml` (architect, Wave 3), `docs/adr/*`.

This document is the single architecture contract. Every D-xx reference is from `docs/decisions.md` and is binding. Where this document seems to conflict with `docs/decisions.md`, `decisions.md` wins — report the conflict.

---

## 1. Overview

A multi-tenant SaaS: restaurants publish branded digital menus accessed via per-table QR codes; customers order without an account; cashiers manage orders in real time; a platform admin runs the whole SaaS (SRS §1, `docs/overview.md`).

### 1.1 Architecture style

**Modular monolith**, single deployable JAR, one logical MySQL database (SRS §10.1, D-03). No microservices in the MVP. Internal boundaries are enforced by package layout + ArchUnit tests; cross-module calls go through published application services only.

### 1.2 Stack

- **Java 21** and **Spring Boot 4.1.x** (Jakarta EE 11, Hibernate ORM 7, Jackson 3, modular starters). Follow Boot 4 docs/migration; Boot 3 examples are not authoritative. Jackson packages are `tools.jackson.*`; Testcontainers 2 artifact names (D-01).
- **MySQL 8.4 LTS** (InnoDB, `utf8mb4` / `utf8mb4_0900_ai_ci`), Flyway forward-only migrations, Spring Data JPA / Hibernate 7 (D-03).
- **Keycloak 18.0.2** (Quarkus distribution), OAuth2 resource server with Spring Security — no Keycloak adapter jar, no `keycloak-admin-client` jar (D-02). JWT RS256 signature verification with pinned issuer and JWKS.
- **Redis** for caching, rate limiting and WebSocket fan-out. Never source of truth (D-16, CLAUDE.md).
- **STOMP over WebSocket** at `/ws`. JWT (staff) or opaque customer-session token (customers) authenticated on CONNECT and authorized on SUBSCRIBE.
- **Pluggable storage** `StorageService` port with `LOCAL`, `S3`, `AZURE_BLOB` adapters (D-17). ZXing for QR image generation. springdoc-openapi (Boot 4 compatible version) for `/v3/api-docs`.
- Tests: JUnit 5, Testcontainers (MySQL, Redis, Keycloak, MinIO, Azurite), ArchUnit, Awaitility.

### 1.3 Deployment model

MVP = **one backend instance**, stateless-ready (no in-JVM locks for correctness, no sticky sessions). Horizontal scale requires only adding instances: WebSocket fan-out uses Redis pub/sub (D-16), the outbox relay uses `SELECT … FOR UPDATE SKIP LOCKED` (D-18), and tenant state is held in request-scoped `TenantContext`. One logical DB; read replicas optional post-MVP.

### 1.4 Non-functional budgets (SRS §9)

| Target | Budget |
|---|---|
| Public menu API | p95 < 500 ms under normal test load |
| Order submit API | p95 < 1 s (excl. third-party) |
| QR scan → usable menu on mobile | < 3 s wall clock |
| Order persistence | no loss after HTTP 2xx, even if notifications fail |
| Cross-tenant data access | zero (SRS §13, D-22) |

---

## 2. Module map

Base package `lk.qrmenu`. One package per module. Inside each module, folders are the traditional Spring layout: `controller`, `service`, `repository`, `dto`, `exception`, `config` (binding from 2026-11-28, see ADR-0001). Controllers never return entities; DTOs are Java records. Spring Data repositories live only in `*.repository` and are only invoked from `*.service` (or `shared.service`). **All JPA entities for the whole backend live in `lk.qrmenu.shared.model`** — no module keeps its own entities. Cross-module calls go through the other module's `service` layer (listed below) or through domain events on the outbox. ArchUnit will enforce these rules.

```mermaid
flowchart LR
  subgraph cross[shared / cross-cutting]
    shared[shared: errors, tenancy, security, audit, outbox, idempotency, pricing, problem-details]
  end

  auth[auth]
  tenant[tenant]
  restaurant[restaurant]
  menu[menu]
  table[table]
  dining[dining: dining + customer sessions]
  cart[cart]
  order[order]
  payment[payment]
  review[review]
  notification[notification]
  subscription[subscription]
  analytics[analytics]
  platformadmin[platformadmin]

  auth --> shared
  tenant --> shared
  restaurant --> shared
  restaurant --> tenant
  menu --> shared
  menu --> restaurant
  table --> shared
  table --> restaurant
  dining --> shared
  dining --> table
  dining --> restaurant
  dining --> subscription
  cart --> shared
  cart --> dining
  cart --> menu
  cart --> subscription
  order --> shared
  order --> cart
  order --> menu
  order --> dining
  order --> subscription
  order --> notification
  payment --> shared
  payment --> order
  payment --> dining
  review --> shared
  review --> order
  review --> menu
  review --> subscription
  notification --> shared
  notification --> subscription
  subscription --> shared
  subscription --> restaurant
  analytics --> shared
  analytics --> order
  analytics --> review
  platformadmin --> shared
  platformadmin --> restaurant
  platformadmin --> subscription
  platformadmin --> review
```

All arrows point from caller to dependency. There are no back-edges; in particular `menu` never depends on `order`. Cross-tenant orchestration (e.g. closing all open orders when a session closes) is done by **domain events via the outbox** (D-18), not by reaching into another module's data.

### 2.1 Module responsibilities and public application-service surface

Public services are the only API other modules may call. Each has a Java interface in the module's `application` package; the implementation is package-private.

#### 2.1.1 `shared`
Home for cross-cutting primitives and the single JPA entity registry. Sub-packages:

- `shared.model` — **ALL JPA entities for the whole backend**: `AuditLog`, `OutboxEvent`, `IdempotencyRecord` today; `FoodItem`, `Order`, `OrderItem`, `Review`, `DiningSession`, etc. as they are added. Hibernate scans this package only. `@TenantId` discriminator wiring (D-22) is declared here.
- `shared.tenancy` — `TenantContext` (ThreadLocal + propagation helpers), `TenantIdResolver` (Hibernate 7 `CurrentTenantIdentifierResolver`).
- `shared.config` — `SecurityConfig` (two filter chains, see §4), Jackson, JPA, Redis, OpenAPI config beans.
- `shared.web` — `JwtAuthenticationConverter`, `CustomerSessionAuthenticationFilter`, `RestaurantMembershipFilter`, `OrderingSubscriptionGuard` (D-13), global `@ControllerAdvice` for RFC 9457 errors.
- `shared.exception` — `ProblemDetailFactory` (RFC 9457 with `code`), `ApplicationException` base + stable error codes.
- `shared.service` — cross-cutting services: `OutboxWriter` (writes to `outbox_event` in current tx), `OutboxRelay` (@Scheduled, `FOR UPDATE SKIP LOCKED`, D-18), `IdempotencyService` (rule 3), `AuditService` (writes `audit_log`), `PricingCalculator` (D-08), `MoneyRounding` (HALF_UP, 2 dp), `NotificationPublisher` port (STOMP + Redis pub/sub implementation lives in `notification`).
- `shared.repository` — cross-cutting Spring Data repositories for the entities in `shared.model` that are used by multiple modules (`OutboxEventRepository`, `IdempotencyRecordRepository`, `AuditLogRepository`).
- `shared.storage` — `StorageService` port + LOCAL/S3/AZURE adapters (D-17), `ImageUploadValidator` (magic bytes, allow-list, 5 MB, re-encode, strip EXIF) (rule 9).
- `shared.ratelimit` — `RateLimitService` (Redis token bucket).
- `shared.controller` — cross-cutting controllers (e.g. `MediaController` serving signed `/media/{key}` URLs).

No business module may read/write `audit_log` or `outbox_event` directly — they go through `AuditService` and `OutboxWriter`.

#### 2.1.2 `auth`
Thin orchestration over Keycloak. Owns `/api/auth/register` (D-20), `/api/me`, and staff management endpoints. Delegates login / logout / reset-password / verify-email to Keycloak flows (D-02, D-20). Wraps the Keycloak Admin REST API behind an `IdentityProviderClient` port (RestClient implementation) (D-02).

Public surface:
- `IdentityProviderClient` — `createUser`, `assignRealmRole`, `sendVerifyEmail`, `sendResetCredentials`, `disableUser`, `deleteUser`.
- `RegistrationOrchestrator` — compensating Keycloak-user ↔ `Restaurant` ↔ `RestaurantUser` creation (see §7.5).
- `StaffManagementService` — create/activate/deactivate staff (AU-06, AU-07).

Keycloak subject (`sub`) is stored in `RestaurantUser.keycloak_subject` and is the only trusted identity claim.

#### 2.1.3 `tenant`
`RestaurantUser` membership model and tenant resolution (D-15, D-22). Validates `X-Restaurant-Id` against membership on every staff request — body/path restaurant IDs are never authority.

Public surface:
- `MembershipService` — `assertMembership(userSub, restaurantId, requiredRoles)`, `listMyRestaurants(userSub)`.
- `TenantResolutionService` — resolves tenant for public endpoints from QR token / slug / customer session.

#### 2.1.4 `restaurant`
Restaurant aggregate: profile, branding, slug, slug history (D-06), opening hours + timezone (D-24), tax/service config (D-08), publication flag, `max_parties_per_table` (D-05).

Public surface:
- `RestaurantQueryService` — `findBySlug`, `findByPublicId`, `settingsSnapshot` (for order snapshotting).
- `RestaurantLifecycleService` — create/update/publish/unpublish, suspend (platformadmin only).

#### 2.1.5 `menu`
Categories, food items, images, ingredients, allergens, variants, add-ons. Immutable price-at-read view at `menu.publicView(...)`. Price lookups for order submission always re-read the current row — never cached.

Public surface:
- `MenuQueryService` — paginated public view, by-id lookup, featured/popular.
- `MenuAdminService` — CRUD, image upload (delegates to `StorageService`), availability flip, archive.
- `PriceLookupService` — `currentSellingLine(foodItemId, variantId, addOnIds)` used only inside `order` submission at tx time.

#### 2.1.6 `table`
`RestaurantTable` and `TableQRCode`. QR tokens: ≥128-bit `SecureRandom`, URL-safe, stored as hash (rule 7). Regeneration invalidates the old token (SRS §5.10).

Public surface:
- `TableAdminService` — create/update/activate, regenerate QR, download QR image (ZXing).
- `QrResolutionService` — `resolve(token)` returning restaurant id + table id, enforces active table + published restaurant + non-suspended tenant. Also holds `lockTableForPartyAssignment(tableId)` which does `SELECT … FOR UPDATE` on the table row (D-05).

#### 2.1.7 `dining`
`DiningSession` (party, D-05) and `CustomerSession`. Implements party creation / join / separate / close. Owns the party-label concurrency rule.

Public surface:
- `DiningSessionService` — `joinOrCreate(scanContext, intent)`, `closeSession(id, force, reason)`, `listOpenParties(tableId)`.
- `CustomerSessionService` — `issueToken(diningSessionId)`, `validate(opaqueToken)`, `revokeAllForSession(id)`.

#### 2.1.8 `cart`
Server-side cart per customer session (D-21). One cart per `CustomerSession`.

Public surface:
- `CartService` — add/update/remove/get. Pricing is computed on read using `PriceLookupService`, but these are **quotes**, never binding.

Ordering-subscription gated (D-13).

#### 2.1.9 `order`
Order aggregate with full snapshot (SRS §8.3, rule 2). Order state machine (D-07). Order number generator using locked `restaurant_order_counter` (D-14). Idempotency (rule 3). Writes `outbox_event` in same tx as order persist (rule 5).

Public surface:
- `OrderSubmissionService` — `submit(customerSession, cart, idempotencyKey)`.
- `OrderLifecycleService` — `accept`, `reject`, `transition`, `cancel` (single or whole-party, D-07).
- `OrderQueryService` — by id, by dining session, by restaurant with filters (CA-07, CA-08, OR-13).

Ordering-subscription gated (D-13). All transitions through one `OrderStateMachine` (CLAUDE.md non-negotiable 6), each success writes one `order_status_history` row.

#### 2.1.10 `payment`
`Payment` linked to the dining session with an optional list of covered orders (D-09). Bill summary generator.

Public surface:
- `PaymentRecordingService` — `record(sessionId, orderIds?, method, amount, receivedBy)`.
- `BillSummaryService` — `billFor(sessionId)`.

#### 2.1.11 `review`
Reviews linked to order items whose order is SERVED or COMPLETED (D-10). One review per order item (RV-05). Edit window 48h, review window 7d after eligibility (D-10). Moderation + reporting (RV-12, RV-13).

Public surface:
- `ReviewSubmissionService`, `ReviewEditService`, `ReviewQueryService`, `ReviewModerationService`.

Ordering-subscription gated (D-13).

#### 2.1.12 `notification`
Owns the `NotificationPublisher` port implementation: push to in-process STOMP broker **and** publish to Redis pub/sub channel so future instances receive the event (D-16). Also owns the `OutboxRelay` scheduled bean (D-18). Persistent `Notification` rows for history + missed-event recovery (NT-06, NT-07).

Public surface:
- `NotificationPublisher` — `publish(tenantId, topic, payload)` (called from other modules).
- `NotificationQueryService` — history, mark read, replay-since-timestamp for reconnect (NT-07).

Ordering-subscription gated (D-13).

#### 2.1.13 `subscription`
`SubscriptionPlan`, `Subscription` with separate **Menu** and **Ordering** add-ons (D-13), each with TRIAL/ACTIVE/EXPIRED/SUSPENDED state, start/end dates, history. Enforces `max_tables`, `max_food_items`, `max_staff`.

Public surface:
- `SubscriptionQueryService` — `hasActiveOrdering(restaurantId)`, `hasActiveMenu(restaurantId)`, `getLimits(restaurantId)`.
- `SubscriptionAdminService` — assign plan, trial, suspend, expire. Platform-admin only.
- `LimitEnforcementService` — called by menu/table/auth before create operations.

Used by `OrderingSubscriptionGuard` in `shared`.

#### 2.1.14 `analytics`
Read-only queries over `order`, `review`. Never writes business data (AN-01..AN-09). Daily aggregates computed in restaurant-local time (D-24).

Public surface:
- `RestaurantAnalyticsService`, `PlatformAnalyticsService`.

#### 2.1.15 `platformadmin`
Super-admin operations (SA-02..SA-12). Realm role `PLATFORM_ADMIN` required. Writes to `audit_log` on every sensitive action (SA-12).

Public surface:
- `RestaurantAdminService` — list, suspend, activate (SRS SA-02..SA-05).
- `PlanAdminService`, `ModerationService`, `AuditQueryService`.

### 2.2 Internal layering rule

Inside every module (traditional Spring layout, binding from 2026-11-28 per ADR-0001):

- `controller` — `@RestController` classes and request/response validation. Returns DTOs only.
- `service` — Spring services; owns `@Transactional` boundaries, orchestration, cross-module calls, outbox publishing, business rules (state machines, allocation algorithms, etc.).
- `repository` — Spring Data repositories. Called only from `service` (same module) or from `shared.service`.
- `dto` — Java records for request/response payloads. The only module-local type other modules may import (together with `service` interfaces).
- `exception` — module-local exceptions (mapped to `ProblemDetail` by `shared.web` `@ControllerAdvice`).
- `config` — module-local `@Configuration` beans.

**All JPA entities live in `lk.qrmenu.shared.model`** — a module never defines its own `@Entity`. **Entities never leave controllers.** **DTOs are Java records** (CLAUDE.md). Optimistic `@Version` on mutable aggregates (orders, food items, reviews) is declared on the entity in `shared.model`.

Internal layer direction: `controller → service → repository`. `service` may also depend on `shared.*`. `repository` depends only on `shared.model` + Spring Data.

Cross-module rule: a module reaches another module only through its `service` layer (and `dto` types exposed by that service). It must never import another module's `controller`, `repository` or module-local `exception`.

ArchUnit rules (enforced in Phase 1):
1. Classes in `*.controller` of module A must not import from any package of module B other than `B.service` and `B.dto`.
2. No class outside `*.service` (and outside `shared.service`) calls Spring Data repositories.
3. No controller returns a `@Entity` (anything under `lk.qrmenu.shared.model`).
4. All repository calls occur inside `@Transactional` methods.
5. No `@Entity` class exists outside `lk.qrmenu.shared.model`.
6. No class outside `shared.service` / `shared.repository` writes to `AuditLog` or `OutboxEvent` directly — they go through `AuditService` / `OutboxWriter`.

---

## 3. Cross-cutting concerns

### 3.1 Tenancy (D-22, D-15)

Home: `lk.qrmenu.shared.tenancy`.

- Every tenant-owned row carries `restaurant_id BIGINT NOT NULL`. Hibernate 7 `@TenantId` discriminator maps that column; Hibernate automatically adds `restaurant_id = ?` to every query on `@TenantId` entities. (D-22)
- `TenantContext` is a request-scoped holder. `CurrentTenantIdentifierResolver` reads it.
- Population:
  - **Staff (`/api/**`):** JWT subject + `X-Restaurant-Id` header. `RestaurantMembershipFilter` runs after JWT auth: validates that the authenticated subject has an active `RestaurantUser` row for the requested restaurant with a role that grants the requested operation (D-15, SRS §13.2). On success it sets `TenantContext`. On miss → `403 TENANT_MISMATCH`.
  - **Public (`/api/public/**`):** `TenantResolutionService.resolveForPublic(request)` sets `TenantContext` from, in order: resolved QR token → customer session → slug path parameter. The resolver always returns a validated restaurant; never trusts a body field.
- WebSocket: tenant is resolved on CONNECT and re-checked on every SUBSCRIBE (see §4.4).
- ArchUnit + integration test: every repository call through the service layer must have `TenantContext` set; a test harness runs each repository method with `TenantContext` empty and asserts it throws `TenantMissingException`.
- Rows that are legitimately tenant-less (`subscription_plan`, `ingredient` dictionary, `allergen` dictionary, `user`, `platform_audit`, `outbox_event`) are explicitly whitelisted and documented in `docs/db/schema.md`.

### 3.2 Customer-session opaque token (D-04)

Home: `lk.qrmenu.dining.application` + `lk.qrmenu.shared.security`.

- 256-bit value from `SecureRandom`, URL-safe base64. Stored **hashed** (`SHA-256`) in `customer_session.token_hash` with a secondary opaque public id (ULID) that is safe to log.
- Transport: both an `X-Customer-Session` header (for mobile web JS fetch) and an `HttpOnly; Secure; SameSite=Lax` cookie `qr_cs` (for refresh / recovery after disconnect). Either is acceptable; the header wins if both are present and differ (rejected with `401`).
- Validity: tied to a single `CustomerSession` row, which is tied to one `DiningSession`. Revoked on session CLOSE/EXPIRE except for the review window (D-10).
- Never logged in full. Logs carry only the first 8 chars of the hash prefix.
- See ADR-0003.

### 3.3 OAuth2 resource server + Keycloak (D-02, D-20)

Home: `lk.qrmenu.shared.security` + `lk.qrmenu.auth`.

- `spring-boot-starter-oauth2-resource-server` JWT mode. RS256 pinned (no `none`, no HS*). Issuer pinned to `http://<keycloak-host>/realms/qrmenu` (note: no `/auth` prefix on Keycloak 18 Quarkus).
- JWKS cached in-memory; rotation supported but infrequent (the 18.0.2 realm keys are stable).
- Converter maps:
  - Realm role `PLATFORM_ADMIN` → Spring authority `ROLE_PLATFORM_ADMIN`.
  - Restaurant roles (`OWNER`, `MANAGER`, `CASHIER`, `KITCHEN`) are **not** in the JWT. They are resolved from `RestaurantUser` after `X-Restaurant-Id` is validated (D-15). This lets us model one Keycloak user with different roles in different restaurants.
- No Keycloak adapter jar; no `keycloak-admin-client` jar (D-02). The Admin REST API is called behind `IdentityProviderClient` using Spring `RestClient`, authenticated by the backend's own confidential client credentials. The service account holds only `manage-users` on the realm.
- Keycloak endpoints that are allowed public: `/realms/qrmenu/protocol/openid-connect/*`, `/realms/qrmenu/login-actions/*`, `/realms/qrmenu/account/*` (if used). Admin console is firewalled.
- SMTP configured on Keycloak (Mailpit in dev) for verify-email and reset-credentials (D-20).
- Dev-only realm enables direct-access grants on a dedicated `test-cli` client; production disables it (D-20).
- **Keycloak 18 EOL mitigation:** backend never couples to Keycloak internals; only JWT + Admin REST. Brute-force detection on, admin console not public, service account least-privileged. Staged upgrade to Keycloak 26.x is documented in ADR-0006.

### 3.4 Transactional outbox + relay (D-18)

Home: `lk.qrmenu.shared.outbox` (publisher) + `lk.qrmenu.notification.infrastructure` (relay).

- Table `outbox_event(id, aggregate_type, aggregate_id, event_type, payload_json, tenant_id, created_at, available_at, sent_at, attempts)`.
- `OutboxEventPublisher.publish(...)` inserts a row in the current transaction (JPA, no separate datasource). Business code calls this and returns. No notifications are sent inline.
- `OutboxRelay` is a `@Scheduled` bean (fixed-delay 500 ms). It runs in its own transaction and executes:
  ```sql
  SELECT id, ... FROM outbox_event
  WHERE sent_at IS NULL AND available_at <= NOW(6)
  ORDER BY id
  LIMIT 200
  FOR UPDATE SKIP LOCKED
  ```
  (MySQL 8+). It then dispatches to `NotificationPublisher`, updates `sent_at` on success or increments `attempts` with exponential backoff on failure (`available_at = NOW + backoff`).
- No Kafka in the MVP (D-18). The outbox is the single buffer.
- Guarantees: the HTTP 2xx on `POST /orders` means the order AND the outbox row are both committed. If the relay is down, the order still exists and will appear via the "pending orders" REST endpoint on reconnect (NT-07).
- See ADR-0004.

### 3.5 WebSocket + Redis pub/sub fan-out (D-16)

Home: `lk.qrmenu.notification`.

- STOMP over WebSocket at `/ws` (SockJS fallback optional). Spring's simple in-memory broker is used for the current instance; cross-instance fan-out goes through **Redis pub/sub** behind the `NotificationPublisher` port.
- Topics (tenant-prefixed always):
  - `/topic/r/{restaurantId}/cashier` — new/updated orders for the cashier dashboard (NT-01, NT-05).
  - `/topic/r/{restaurantId}/kitchen` — accepted orders for kitchen (KITCHEN role).
  - `/topic/r/{restaurantId}/session/{diningSessionPublicId}` — customer-visible order status updates (NT-02, NT-03, NT-04).
  - `/topic/r/{restaurantId}/moderation` — review-report events for platformadmin and restaurant moderators.
- **Fan-out model:** `NotificationPublisher.publish` writes to the local broker AND publishes to Redis channel `qrmenu.events`. A `RedisMessageListener` on every instance receives messages, filters out its own (origin id) and forwards to its local broker. This keeps a single-instance deployment zero-cost while the design is already N-instance ready. (D-16)
- Reliability: WebSocket delivery is best-effort. The persisted `Notification` row and the REST endpoints (`GET /api/notifications?since=...`, `GET /api/orders?updatedSince=...`) are the source of truth for missed-event recovery (NT-07, SRS §6.5, rule 5).
- CONNECT / SUBSCRIBE auth: see §4.4.

### 3.6 Pluggable storage (D-17)

Home: `lk.qrmenu.shared.storage`.

- Port: `StorageService { StorageKey put(InputStream, kind, contentType, tenant); SignedUrl signedGet(key, Duration); void delete(key); }`.
- Three adapters wired via `@ConditionalOnProperty("app.storage.provider", havingValue=...)`:
  - **LOCAL:** writes under `app.storage.local.root` (a Docker volume), served at `/media/{key}` by the backend with signed, expiring URLs (HMAC-signed `token`+`exp` query params). Path-traversal-safe (keys are server-generated ULIDs, never user input).
  - **S3:** AWS SDK v2 (works with MinIO).
  - **AZURE_BLOB:** Azure Storage Blob SDK (one container per environment).
- Keys: `{restaurantPublicId}/{kind}/{ulid}.{ext}`. DB stores `(provider, key)`, not full URLs. Public URLs built at read time from `app.storage.public-base-url` or the CDN domain. Provider or CDN switch is a config + lazy data migration, not code.
- Uploads always go through the backend: `ImageUploadValidator` enforces magic bytes, allow-list (`jpeg`/`png`/`webp`), max 5 MB, re-encodes with ImageIO, strips EXIF, generates thumb + full sizes (rule 9).
- Deletion goes through an outbox event (`MEDIA_DELETE_REQUESTED`) so a failed delete never breaks the business transaction.
- See ADR-0005.

### 3.7 `PricingCalculator` (D-08)

Home: `lk.qrmenu.shared.pricing` (pure, stateless) + consumed by `order` at submit time.

- Inputs: ordered lines with unit price + add-on prices (looked up fresh from `menu` within the same tx) and the restaurant's current `service_charge_enabled/rate` and `tax_enabled/rate/label`.
- Rules (D-08): prices are **tax-exclusive**. Both charges computed on the subtotal, independently. `HALF_UP`, 2 dp, `BigDecimal` only — no `double` anywhere (CLAUDE.md).
  ```
  subtotal = Σ line.unit_price × qty + Σ addon.unit_price × qty
  service  = service_enabled ? round(subtotal × service_rate) : 0
  tax      = tax_enabled     ? round(subtotal × tax_rate)     : 0
  total    = subtotal + service + tax
  ```
- Output: a `PricingSnapshot` record which the order persists in full (enabled flags, rates, label, computed amounts) (D-08, rule 2, SRS §8.3). Changing settings never changes historical orders.
- Any attempt to compute totals on the frontend is a defect; the backend recomputes on submit and returns `409 ORDER_PRICE_CHANGED` with the new quote if the client's expected total differs (SRS §6.3).
- Note: D-08 flags "tax on service" as a potential future rule change — one-line change here, raise as a new decision before Phase 6.

### 3.8 Idempotency (rule 3)

Home: `lk.qrmenu.shared.idempotency`.

- Table `idempotency_key(key, scope, request_hash, response_status, response_body, order_id, created_at, expires_at)` (TTL 24 h).
- Scopes: `ORDER_SUBMIT`, `ORDER_ACCEPT`, `ORDER_STATUS` (SRS §6.7).
- Order submission requires an `Idempotency-Key` header. `IdempotencyService.withKey(scope, key, requestHash, supplier)`:
  - If row exists and `request_hash` matches → return stored response.
  - If row exists and `request_hash` differs → `409 IDEMPOTENCY_KEY_REUSED`.
  - Else `INSERT` row (unique on `(scope, key)`) and run the supplier; on success persist response.
- Two concurrent submissions with the same key: one wins the `INSERT`, the other gets a duplicate-key error and reads back the winner's response.
- Clients may safely retry; the response, including the order public id, is stable.

### 3.9 Audit log

Home: `lk.qrmenu.shared.audit`.

- Table `audit_log(id, tenant_id NULLABLE, actor_sub, actor_type, action, target_type, target_id, metadata_json, at, ip)`.
- Mandatory writes: staff creation/deactivation, role change, menu publish/unpublish, tax/service config change (D-08), subscription change, moderation decisions (SRS SA-12, RV-13), force-close dining session (D-23), order cancel with reason (D-07), QR regenerate, platform admin actions.
- Never log tokens, passwords, or full customer session ids (CLAUDE.md rule 11).

### 3.10 Error model — RFC 9457 `ProblemDetail`

Home: `lk.qrmenu.shared.errors`.

Every API returns `application/problem+json` with the standard RFC 9457 fields plus a stable string `code` for machine clients. A sampling of the catalog (full list lives in `openapi.yaml`):

| HTTP | `code` | Meaning |
|---|---|---|
| 400 | `VALIDATION_FAILED` | Bean-validation failure, details in `errors` array |
| 401 | `AUTH_REQUIRED` | Missing/invalid JWT or customer session |
| 403 | `TENANT_MISMATCH` | Staff doesn't belong to the requested restaurant |
| 403 | `ORDERING_NOT_SUBSCRIBED` | Ordering add-on inactive (D-13) |
| 403 | `MENU_NOT_SUBSCRIBED` | Menu subscription inactive |
| 403 | `ROLE_INSUFFICIENT` | RBAC denies the operation |
| 404 | `RESOURCE_NOT_FOUND` | Resource missing in tenant scope |
| 409 | `TABLE_FULL` | `max_parties_per_table` reached (D-05) |
| 409 | `PARTY_LABEL_RACE` | Concurrent label allocation retry (internal, caller sees 503 Retry-After) |
| 409 | `ORDER_PRICE_CHANGED` | Snapshot differs from client quote (SRS §6.3) |
| 409 | `ORDER_ITEM_UNAVAILABLE` | Food marked unavailable at submit (SRS §6.2) |
| 409 | `DINING_SESSION_CLOSED` | Session is CLOSING/CLOSED/EXPIRED (D-23) |
| 409 | `INVALID_STATE_TRANSITION` | Order state machine refusal (D-07) |
| 409 | `IDEMPOTENCY_KEY_REUSED` | Same key, different payload |
| 409 | `REVIEW_WINDOW_EXPIRED` | After 7 days (D-10) |
| 409 | `REVIEW_ALREADY_EXISTS` | One per order item (RV-05) |
| 410 | `QR_TOKEN_REVOKED` | Old token after regeneration (SRS §5.10) |
| 413 | `IMAGE_TOO_LARGE` | > 5 MB (rule 9) |
| 415 | `IMAGE_FORMAT_UNSUPPORTED` | Magic-byte check failed |
| 422 | `RESTAURANT_NOT_PUBLISHED` | Public menu or ordering blocked |
| 423 | `RESTAURANT_SUSPENDED` | Platform admin suspended tenant |
| 429 | `RATE_LIMIT_EXCEEDED` | Public endpoint throttle |
| 503 | `UPSTREAM_UNAVAILABLE` | Keycloak/Redis/storage transient failure |

### 3.11a API documentation — Swagger UI (springdoc-openapi)

Home: `lk.qrmenu.shared.openapi`.

- The authoritative API contract is the hand-written `docs/api/openapi.yaml`. At runtime the backend also exposes a live, generated contract via **springdoc-openapi** (Boot 4 compatible version) so humans can try endpoints during development and QA.
- Endpoints (served by the backend, same origin as `/api`):
  - `GET /v3/api-docs` — generated OpenAPI 3.1 JSON.
  - `GET /v3/api-docs.yaml` — generated OpenAPI 3.1 YAML.
  - `GET /swagger-ui.html` → redirect to `GET /swagger-ui/index.html` — interactive Swagger UI.
- Two logical groupings (configured via `springdoc.group-configs`) so the UI isn't one giant list:
  - `staff` — everything under `/api/**` (secured with `keycloakJwt` + `X-Restaurant-Id`).
  - `public` — everything under `/api/public/**` (secured with `customerSession`).
- Security schemes mirror `openapi.yaml` exactly: `keycloakJwt` (HTTP bearer, JWT) and `customerSession` (apiKey header `X-Customer-Session`). The "Authorize" button in Swagger UI lets testers paste a Keycloak access token (dev realm `direct_access_grant` client) or a customer-session token obtained from `POST /api/public/qr/{token}/scan`.
- **Environment gating:**
  - `dev`, `test`: Swagger UI enabled (`springdoc.swagger-ui.enabled=true`, `springdoc.api-docs.enabled=true`).
  - `prod`: **disabled by default** (`springdoc.swagger-ui.enabled=false`, `springdoc.api-docs.enabled=false`). If turned on in prod for debugging, the path `/swagger-ui/**` and `/v3/api-docs/**` must sit behind the staff auth filter chain + admin IP allow-list, never public.
- Security filter chain exemption (dev/test only): `/swagger-ui/**`, `/v3/api-docs/**`, `/swagger-resources/**` and `/webjars/**` are permitted without auth so the UI assets load; individual endpoint calls still carry the auth header the user supplies via "Authorize".
- **Drift check:** a CI step compares the springdoc-generated `/v3/api-docs` against `docs/api/openapi.yaml` (operations, parameters, security). Any drift fails the build — the hand-written file is the contract; controllers must match it.
- No sensitive data in annotations: examples use placeholder values only, never real tokens, prices or tenant IDs (CLAUDE.md rule 11).

### 3.11 Subscription gating (D-13)

Home: `lk.qrmenu.shared.security.OrderingSubscriptionGuard` + `lk.qrmenu.shared.security.MenuSubscriptionGuard`.

- `OrderingSubscriptionGuard` is a `HandlerInterceptor` (or Spring Security pre-authorization) applied to all endpoints under: cart (`/api/public/cart/**`), order (`/api/public/orders`, `/api/orders/**`), cashier, dining-session join/close, review submit/report/moderate, and notification topics on WebSocket.
- Decision: `subscriptionQueryService.hasActiveOrdering(tenantId)` — `TRIAL` and `ACTIVE` pass, `EXPIRED` and `SUSPENDED` fail with `403 ORDERING_NOT_SUBSCRIBED`.
- Already-live parties when Ordering expires mid-service: the guard allows the staff endpoints `GET /api/orders` and status transitions for existing orders, but rejects new-order submission (D-13).
- Menu-only mode (Ordering inactive): `GET /api/public/restaurants/{slug}` works; QR scan opens a browse-only menu (no party question, no cart). Review endpoints return `403 ORDERING_NOT_SUBSCRIBED`; already-stored reviews are hidden on the public menu (D-13).
- `MenuSubscriptionGuard` applies to menu management writes and public menu reads: inactive Menu subscription → `403 MENU_NOT_SUBSCRIBED` on the public menu.

---

## 4. Security architecture

Two **separate** Spring Security filter chains.

### 4.1 Filter chain A: `/api/public/**` (customers)

Order: CORS → rate limit (Redis bucket, per-IP + per-restaurant for QR scan) → `CustomerSessionAuthenticationFilter` (optional: token not required for pure menu reads) → `TenantResolutionFilter` → `OrderingSubscriptionGuard` (where applicable) → controller.

- **No JWT.** Customers never hit Keycloak.
- `CustomerSessionAuthenticationFilter` extracts header `X-Customer-Session` or cookie `qr_cs`, hashes it, looks up the `customer_session` row, binds the resulting `CustomerSessionAuthentication` to `SecurityContextHolder`.
- Rate limits (Redis, documented in §6):
  - QR resolve: 60/min per IP.
  - Party creation: 10/min per IP + 5/min per table.
  - Order submit: 30/min per customer session, 300/min per restaurant.
  - Review submit: 10/day per customer session.
- CSRF: disabled for `/api/public/**` (cookie is `SameSite=Lax`, state-changing requests also require the `X-Customer-Session` header which attackers can't read cross-origin).

### 4.2 Filter chain B: `/api/**` (staff + platform admin)

Order: CORS → rate limit (per-subject burst) → `BearerTokenAuthenticationFilter` (JWT) → `RestaurantMembershipFilter` (reads `X-Restaurant-Id`) → `TenantResolutionFilter` → `OrderingSubscriptionGuard` where applicable → `@PreAuthorize` method security → controller.

- JWT validated against Keycloak JWKS, RS256 pinned, issuer pinned (§3.3).
- `X-Restaurant-Id` validated against `RestaurantUser` membership (D-15). Role is derived from that row, not from the JWT.
- `PLATFORM_ADMIN` endpoints under `/api/platform/**` require the realm role and **ignore** `X-Restaurant-Id` (the admin acts across tenants; their tenant context is the platform scope and `TenantContext` is left in "platform" mode that disables the `@TenantId` filter — tested explicitly).
- CSRF: disabled (bearer token auth, no cookies).

### 4.3 Tenant resolution (D-15, D-22)

Summary of the decision matrix:

| Chain | Signal | Result |
|---|---|---|
| A | QR token (`POST /public/qr/{token}/resolve`) | tenant = restaurant owning that table |
| A | Customer session cookie/header | tenant = the session's restaurant |
| A | Slug on `/public/restaurants/{slug}` | tenant = restaurant with that slug (or 404 after slug-history redirect, D-06) |
| B | JWT + `X-Restaurant-Id` | tenant = restaurant_id after membership check (D-15) |
| B | `PLATFORM_ADMIN` + no `X-Restaurant-Id` | tenant = `PLATFORM` sentinel, `@TenantId` filter off |

Any mismatch between a path-resource's tenant and `TenantContext` → `403 TENANT_MISMATCH`.

### 4.4 WebSocket CONNECT / SUBSCRIBE auth

- Endpoint: `/ws`, STOMP.
- **CONNECT:** required `Authorization: Bearer <jwt>` (staff) or `X-Customer-Session: <token>` (customer). A `StompChannelInterceptor` on the inbound channel validates on `StompCommand.CONNECT` and attaches a `Principal` (either the Keycloak sub or the customer-session public id). Rejection → CONNECT error frame.
- **SUBSCRIBE:** another interceptor parses the destination (`/topic/r/{restaurantId}/...`) and asserts:
  - Staff principal → `MembershipService.assertMembership(sub, restaurantId, ROLES_FOR(destination))`. Example: `/topic/r/{id}/kitchen` requires one of `KITCHEN|MANAGER|OWNER|CASHIER`.
  - Customer principal → the customer-session must belong to a `DiningSession` under that restaurant, and the destination must be that session's `/session/{diningSessionPublicId}`. All other paths → reject.
  - Ordering-subscription check applies: if inactive, `/cashier`, `/kitchen`, `/session/*` all refuse (D-13).
- Heartbeats: 10s/10s. Idle disconnect after 60s.
- Reconnect: client supplies `last-event-id` header on CONNECT; after CONNECT success, server replays missed `Notification` rows via `GET /api/notifications?since=...` (REST, not STOMP) — the WebSocket is only a push channel, not a store (NT-07, rule 5).

---

## 5. Keycloak design

Realm: `qrmenu`.

Clients:
1. **`qrmenu-backend`** (confidential, service accounts enabled) — the backend's own identity for Admin REST calls. Service-account roles: only `realm-management.manage-users`.
2. **`qrmenu-web`** (public, PKCE, Standard Flow) — reserved for future staff/admin SPA. Authorization Code + PKCE, no password grant (OAuth 2.1).
3. **`qrmenu-test-cli`** (dev only, direct access grants on) — used by integration tests and local backend testing. Disabled in production realm (D-20).

Realm roles: `PLATFORM_ADMIN`. **No restaurant roles in Keycloak.** `OWNER / MANAGER / CASHIER / KITCHEN` live in the app DB on `RestaurantUser` (D-15). Rationale: a single person can be `OWNER` in one restaurant and `CASHIER` in another; roles depend on the active tenant, which is an app-level concept.

Users: one Keycloak user per staff/admin person. The backend never stores passwords. `User` in the app DB has `keycloak_subject UUID NOT NULL UNIQUE` plus denormalized email/name for listings (refreshed on every login).

Flows:
- Registration: `POST /api/auth/register` (D-20) → backend creates Keycloak user with `emailVerified=false`, triggers `VERIFY_EMAIL` action, creates `Restaurant` + owner `RestaurantUser` in the same transaction, compensates on failure (see §7.5).
- Login/logout: Keycloak-hosted pages (`/realms/qrmenu/protocol/openid-connect/auth`).
- Email verify, password reset: Keycloak-hosted flows. Backend never proxies passwords (D-20).
- `GET /api/me` returns the JWT user + memberships (+ roles per membership).

Keycloak 18 mitigations: image pinned, admin console not exposed, brute-force detection on, service-account least privilege, upgrade path in ADR-0006.

---

## 6. Caching plan

Home: `lk.qrmenu.shared.cache` (abstracted) + Redis via Spring Data Redis.

**What goes in Redis:**
| Purpose | Key | TTL | Invalidation |
|---|---|---|---|
| Public menu snapshot for a restaurant | `r:{restaurantId}:menu:v{version}` | 5 min | After-commit event bumps `menu:version` on any menu write; old key naturally expires |
| Restaurant settings (slug, timezone, tax config, publish flag, limits) | `r:{restaurantId}:settings` | 10 min | After-commit event on restaurant/subscription write |
| Slug → restaurantId resolution (incl. slug history) | `slug:{slug}` | 10 min | After-commit event on slug change |
| QR token → tableId+restaurantId | `qr:{tokenHashPrefix}` | 60 min | Evict on QR regenerate |
| Rate-limit buckets | `rl:{bucket}:{identity}` | sliding | TTL-driven |
| WebSocket pub/sub channel | `qrmenu.events` (channel, not key) | n/a | n/a |

**Keys are always tenant-prefixed** (`r:{restaurantId}:...`) except QR tokens (they are themselves tenant-scoped by lookup) and rate limits (per-IP or per-session).

Invalidation uses `TransactionSynchronization.afterCommit` to emit a Redis event so single and multi-instance behave the same (never evict before commit — a reader could re-populate stale data).

**What must never be cached:**
- The price/availability used at order submission time. `PriceLookupService.currentSellingLine` always re-reads the `food_item` row inside the submit transaction (SRS §6.2, §6.3, rule 2).
- `DiningSession` status, membership counts, open-party labels. Always live.
- Order rows and their status (CA-01 wants fresh data).
- Any `audit_log` or `outbox_event`.
- Customer-session validity. Always checked against the DB (revocation must be immediate).

---

## 7. Sequence diagrams

### 7.1 QR scan → join or create party (D-05)

```mermaid
sequenceDiagram
  autonumber
  participant Dev as Customer device
  participant API as Backend /api/public
  participant Table as table.QrResolutionService
  participant Dining as dining.DiningSessionService
  participant DB as MySQL

  Dev->>API: POST /public/qr/{token}/resolve
  API->>Table: resolve(token)
  Table->>DB: SELECT table, restaurant (active, published)
  DB-->>Table: ok
  Table-->>API: {restaurantId, tableId, openParties:[{label,size},...]}
  API-->>Dev: 200 + prompt data

  alt no open parties
    Dev->>API: POST /public/dining-sessions/join {tableToken, intent:CREATE}
  else parties exist
    Dev->>API: POST /public/dining-sessions/join {tableToken, intent:JOIN, partyLabel:"A"}  (or SEPARATE)
  end

  API->>Dining: joinOrCreate(scanContext, intent)
  Dining->>DB: BEGIN
  Dining->>DB: SELECT ... FROM restaurant_table WHERE id=? FOR UPDATE
  Dining->>DB: SELECT labels of ACTIVE/CLOSING parties at this table
  alt intent CREATE or SEPARATE
    Dining->>Dining: nextFreeLabel(existing) or 409 TABLE_FULL
    Dining->>DB: INSERT dining_session(label=X, status=ACTIVE)
  else intent JOIN
    Dining->>DB: SELECT dining_session WHERE table=? AND label=? AND status ACTIVE
  end
  Dining->>DB: INSERT customer_session(token_hash, dining_session_id)
  Dining->>DB: COMMIT
  Dining-->>API: {sessionPublicId, partyLabel, customerSessionToken}
  API-->>Dev: 200 Set-Cookie qr_cs=... ; body with token header value
```

Guarantees:
- Row lock on `restaurant_table` serializes label allocation at a given table across instances.
- `UNIQUE(live_table_id, party_label)` on `dining_session` is the DB-level fallback. If a race ever slips through (it cannot with the row lock), the DB rejects and the service retries once; after one failure → `503 PARTY_LABEL_RACE` with `Retry-After: 1`.

### 7.2 Order submission — idempotency + price validation + outbox (rules 2, 3, 5)

```mermaid
sequenceDiagram
  autonumber
  participant Dev as Customer device
  participant API as /api/public/orders
  participant Idem as IdempotencyService
  participant Sub as SubscriptionGuard
  participant Order as OrderSubmissionService
  participant Menu as PriceLookupService
  participant Pricing as PricingCalculator
  participant Out as OutboxEventPublisher
  participant DB as MySQL

  Dev->>API: POST /public/orders  (X-Customer-Session, Idempotency-Key, body)
  API->>Sub: hasActiveOrdering(tenant)?
  Sub-->>API: ok (else 403 ORDERING_NOT_SUBSCRIBED)
  API->>Idem: withKey(ORDER_SUBMIT, key, hash, supplier)

  Note over Idem: if (key, hash) exists -> return stored response<br/>if (key, differentHash) -> 409 IDEMPOTENCY_KEY_REUSED

  Idem->>Order: submit(customerSession, cart)
  Order->>DB: BEGIN
  Order->>DB: SELECT dining_session, customer_session (FOR SHARE)
  Order->>Menu: currentSellingLine(each item) — reads food_item NOW, not cache
  Menu-->>Order: current prices + availability
  alt any unavailable
    Order->>DB: ROLLBACK
    Order-->>Idem: 409 ORDER_ITEM_UNAVAILABLE
  end
  Order->>Pricing: compute(subtotal, tax, service) snapshot
  alt client expectedTotal != snapshot.total
    Order->>DB: ROLLBACK
    Order-->>Idem: 409 ORDER_PRICE_CHANGED (returns new quote)
  end
  Order->>DB: SELECT ... FROM restaurant_order_counter FOR UPDATE; UPDATE; order_number = "A-MMDD-NNN"
  Order->>DB: INSERT order + order_items + addons (full snapshot)
  Order->>DB: INSERT order_status_history(PENDING)
  Order->>Out: publish(ORDER_CREATED, tenant, payload)
  Out->>DB: INSERT outbox_event (same tx)
  Order->>DB: COMMIT
  Order-->>Idem: 201 Created {orderPublicId, number, total, ...}
  Idem->>DB: persist response under (scope, key)
  Idem-->>API: 201
  API-->>Dev: 201

  Note over Out: OutboxRelay (@Scheduled) picks the row<br/>SELECT ... FOR UPDATE SKIP LOCKED<br/>and pushes to NotificationPublisher -> STOMP + Redis pub/sub
```

### 7.3 Cashier accept → status → customer notification (D-07)

```mermaid
sequenceDiagram
  autonumber
  participant Cashier as Cashier UI
  participant API as /api/orders/{id}/accept
  participant Life as OrderLifecycleService
  participant SM as OrderStateMachine
  participant Out as OutboxEventPublisher
  participant Relay as OutboxRelay
  participant NP as NotificationPublisher
  participant Redis as Redis pub/sub
  participant WS as STOMP broker
  participant Customer as Customer device

  Cashier->>API: POST /orders/{id}/accept (JWT, X-Restaurant-Id, Idempotency-Key)
  API->>Life: accept(orderId, actor)
  Life->>SM: transition(order, ACCEPT)
  SM-->>Life: ok PENDING -> ACCEPTED
  Life->>DB: UPDATE order SET status=ACCEPTED, @Version++; INSERT order_status_history
  Life->>Out: publish(ORDER_STATUS_CHANGED, tenant, payload)
  Life->>DB: COMMIT
  Life-->>API: 200
  API-->>Cashier: 200

  Relay->>DB: SELECT ... FOR UPDATE SKIP LOCKED
  Relay->>NP: dispatch
  NP->>WS: /topic/r/{id}/cashier
  NP->>WS: /topic/r/{id}/kitchen
  NP->>WS: /topic/r/{id}/session/{diningSessionPublicId}
  NP->>Redis: PUBLISH qrmenu.events (for other instances)
  WS-->>Customer: ORDER_STATUS_CHANGED {ACCEPTED}
```

Idempotency on accept uses the same `IdempotencyService` scope `ORDER_ACCEPT`. Repeated accept is a no-op success (SRS §6.7).

### 7.4 WebSocket reconnect + missed-event recovery (NT-07, rule 5)

```mermaid
sequenceDiagram
  autonumber
  participant Client as Cashier dashboard
  participant WS as /ws (STOMP)
  participant REST as /api/orders + /api/notifications
  participant DB as MySQL

  Note over Client: last known event ts = T
  Client-xWS: connection drops
  Client->>WS: CONNECT with Authorization: Bearer ...
  WS-->>Client: CONNECTED

  Client->>WS: SUBSCRIBE /topic/r/{id}/cashier
  WS-->>Client: ack

  par replay missed events (source of truth is DB)
    Client->>REST: GET /api/orders?updatedSince=T
    REST->>DB: SELECT orders WHERE tenant=? AND updated_at > T
    DB-->>REST: list
    REST-->>Client: 200 orders (dedupe by id)
  and
    Client->>REST: GET /api/notifications?since=T
    REST->>DB: SELECT notifications WHERE tenant=? AND created_at > T AND recipient=cashier-role
    DB-->>REST: list
    REST-->>Client: 200 items (mark read as appropriate)
  end

  Note over Client,WS: new events now arrive over STOMP
```

Guarantee: a missed WebSocket frame can never cause a missed order — the REST sync runs on every (re)connect and the orders table is the single source of truth (SRS §6.5).

### 7.5 Restaurant registration (Keycloak + DB) with compensation

```mermaid
sequenceDiagram
  autonumber
  participant Owner as Owner (browser)
  participant API as POST /api/auth/register
  participant Orch as RegistrationOrchestrator
  participant KC as Keycloak Admin REST (via IdentityProviderClient)
  participant DB as MySQL

  Owner->>API: {ownerName, email, password, phone, restaurantName, address}
  API->>Orch: register(request)
  Orch->>KC: POST /admin/realms/qrmenu/users (emailVerified=false)
  alt Keycloak create fails
    Orch-->>API: 409 EMAIL_ALREADY_REGISTERED (or 503 UPSTREAM_UNAVAILABLE)
    API-->>Owner: error
  end
  KC-->>Orch: created, sub=UUID

  Orch->>DB: BEGIN
  Orch->>DB: INSERT user(keycloak_subject=sub, email, name)
  Orch->>DB: INSERT restaurant(name, slug, timezone, defaults)
  Orch->>DB: INSERT restaurant_user(user_id, restaurant_id, role=OWNER, status=ACTIVE)
  Orch->>DB: INSERT subscription(restaurant_id, plan=starter, status=TRIAL, 30d) x2  (Menu + Ordering)
  alt DB fails
    Orch->>DB: ROLLBACK
    Orch->>KC: DELETE /users/{sub}   (best-effort compensation)
    Orch-->>API: 500 REGISTRATION_FAILED
  end
  Orch->>DB: COMMIT

  Orch->>KC: PUT /users/{sub}/execute-actions-email  (VERIFY_EMAIL)
  Orch-->>API: 201 {restaurantPublicId, status=PENDING_EMAIL_VERIFICATION}
  API-->>Owner: 201

  Note over Orch,KC: If compensation DELETE fails, an audit_log row is written<br/>with action REGISTRATION_ORPHAN_KC_USER and the orphan<br/>is swept by an admin job. Email is unique in Keycloak, so a retry<br/>would otherwise collide.
```

The DB transaction is the primary commit. Keycloak is the secondary step; failure there before the DB tx → nothing persisted. Failure between DB commit and `execute-actions-email` → the user exists and can reset their password; a retry endpoint resends the verify email.

---

## 8. Party model + table-row lock concurrency story (D-05, D-03)

### 8.1 Rules (binding)

- One `RestaurantTable` has one QR token at a time (regenerate replaces it).
- A table can host multiple **live** parties (A, B, C …) up to `restaurant.max_parties_per_table` (default 4).
- First scan with no live party → party **A** auto-created, no question.
- Later scans with at least one live party → prompt the user to join (list labels + member count) or start a separate party.
- A device already in a live party (valid cookie/header) resumes — no prompt (refresh case).
- Labels are the lowest free letter among live parties. Reusable after CLOSED/EXPIRED.
- At the DB layer: `restaurant_table` row lock during allocation + the uniqueness constraint `UNIQUE(live_table_id, party_label)` on `dining_session` where `live_table_id` is a generated column equal to `table_id` only while status ∈ {`ACTIVE`, `CLOSING`}, else NULL (D-03). MySQL unique indexes allow multiple NULLs, so closed parties never collide (D-03).

### 8.2 Allocation algorithm (inside the join/create transaction)

1. `SELECT id, max_parties_per_table FROM restaurant WHERE id=? FOR SHARE` (fetches the cap).
2. `SELECT id FROM restaurant_table WHERE id=? FOR UPDATE` — serializes label allocation at this table.
3. `SELECT party_label FROM dining_session WHERE table_id=? AND status IN ('ACTIVE','CLOSING')`.
4. If `count >= max_parties_per_table` → `409 TABLE_FULL`.
5. Compute `nextFree = min { 'A','B',… } \ existingLabels` (bounded by cap).
6. `INSERT dining_session(... , status=ACTIVE, party_label=nextFree)`. The unique index is the final guarantee.
7. Issue a new customer-session token tied to this dining session.
8. COMMIT.

Rationale: no in-JVM lock, no advisory lock, no Redis lock — works on 1 or N instances identically. Correctness is guaranteed by (1) the row lock and (2) the unique index.

### 8.3 Closure (D-23)

- Session closes only through an authorized staff action (`cashier+`). No automatic timeout in MVP.
- Closing while non-terminal / unpaid orders exist requires `force=true` + reason (manager+), audited (D-23).
- Live sessions when Ordering subscription expires can finish; new-order submission is blocked (D-13).

---

## 9. Order state machine (D-07)

Implemented in `lk.qrmenu.order.domain.OrderStateMachine`. Referenced here; full state table lives in the feature file `08-cart-ordering.md` / `09-cashier-orders-payments.md` and in the openapi contract.

States: `PENDING → ACCEPTED → PREPARING → READY → SERVED → COMPLETED`, plus `REJECTED` (from PENDING, cashier+, reason required), `CANCELLED` (from PENDING/ACCEPTED/PREPARING, cashier+, reason required, optionally whole party).

Rules:
- Forward skips allowed (e.g. ACCEPTED → SERVED). Never backwards.
- READY/SERVED can't be cancelled (D-07).
- Customers have no cancel button; cancellation is a staff action using the party number (D-07).
- Every successful transition writes one `order_status_history` row inside the same tx (CLAUDE.md non-negotiable 6) and publishes `ORDER_STATUS_CHANGED` on the outbox.
- Optimistic lock `@Version` on `order` catches two cashiers trying to transition the same order.

---

## 10. Standards

### 10.1 Money
`BigDecimal` only, `DECIMAL(12,2)` in MySQL, `HALF_UP`, 2 dp (D-08, CLAUDE.md). Jackson `BigDecimal` serialized as JSON number via `tools.jackson` config, never quoted — the OpenAPI schema uses `type: number, format: decimal, multipleOf: 0.01`.

### 10.2 Time
`Instant` in UTC in the domain; `DATETIME(6)` in MySQL. Restaurant-local time (from `restaurant.timezone`, default `Asia/Colombo`) is used only in presentation and analytics "today" bucketing (D-24). Ordering outside opening hours is rejected unless `restaurant.allow_orders_when_closed=true` (D-24).

### 10.3 IDs
Internal PKs: `BIGINT AUTO_INCREMENT`. External/public IDs: ULID or UUID v7 stored as `CHAR(26)` or `BINARY(16)`; always opaque, never sequential-guessable. Order numbers for humans: `A-MMDD-NNN` from `restaurant_order_counter` (D-14).

---

## 11. C4 diagrams

### 11.1 Context

```mermaid
flowchart LR
  customer([Customer<br/>no account])
  staff([Restaurant staff<br/>owner/manager/cashier/kitchen])
  padmin([Platform admin])

  subgraph platform[QR Menu SaaS]
    backend[[Backend monolith<br/>Spring Boot 4.1]]
  end

  kc[(Keycloak 18.0.2<br/>OIDC)]
  redis[(Redis<br/>cache + pubsub + rate limit)]
  mysql[(MySQL 8.4)]
  storage[(Object storage<br/>LOCAL / S3 / Azure Blob)]
  smtp[(SMTP<br/>Mailpit dev / provider prod)]

  customer -- QR scan + HTTPS + WS --> backend
  staff -- HTTPS + WS --> backend
  padmin -- HTTPS --> backend
  staff -- login via OIDC --> kc
  padmin -- login via OIDC --> kc

  backend -- JWT verify (JWKS) + Admin REST --> kc
  backend --> redis
  backend --> mysql
  backend -- put/get media --> storage
  kc -- email --> smtp
```

### 11.2 Container (backend components)

```mermaid
flowchart TB
  subgraph backend[Backend monolith - lk.qrmenu]
    direction TB
    subgraph shared[shared<br/>cross-cutting]
      sec[Security<br/>filter chains]
      tenancy[Tenancy<br/>TenantContext + @TenantId]
      outbox[Outbox publisher + relay]
      idem[Idempotency]
      audit[Audit logger]
      pricing[PricingCalculator]
      storage_port[StorageService port]
      notif_port[NotificationPublisher port]
      errors[ProblemDetail]
    end

    auth[auth]
    tenant[tenant]
    restaurant[restaurant]
    menu[menu]
    table[table]
    dining[dining]
    cart[cart]
    order[order]
    payment[payment]
    review[review]
    notification[notification<br/>STOMP + Redis pubsub]
    subscription[subscription]
    analytics[analytics]
    platformadmin[platformadmin]
  end

  mysql[(MySQL)]
  redis[(Redis)]
  kc[(Keycloak)]
  storage[(LOCAL/S3/Azure)]

  auth -- Admin REST --> kc
  sec -- JWKS --> kc
  tenancy --> mysql
  outbox --> mysql
  notification --> redis
  storage_port --> storage
  menu --> mysql
  order --> mysql
  dining --> mysql
```

---

## 12. Traceability to decisions

| D-xx | Where honoured |
|---|---|
| D-01 Spring Boot 4.1 | §1.2 |
| D-02 Keycloak 18.0.2 | §3.3, §5, ADR-0006 |
| D-03 MySQL mapping | §1.2, §8.1, §10.1 |
| D-04 Opaque customer token | §3.2, §4.1, ADR-0003 |
| D-05 Party model | §2.1.7, §7.1, §8, ADR-0007 |
| D-06 QR URL / slug history | §3.6 cache, §4.3, `restaurant_slug_history` |
| D-07 Order state machine | §7.3, §9 |
| D-08 Tax & service independent | §3.7, §3.10 |
| D-09 Payment per session | §2.1.10 |
| D-10 Review eligibility | §2.1.11 |
| D-11 Registration approval flag | §7.5 |
| D-12 Kitchen role | §4.4, §2.1.12 |
| D-13 Ordering subscription gating | §3.11, §4, §2.1.13 |
| D-14 Order number counter | §7.2 |
| D-15 User in several restaurants | §3.1, §4.2 |
| D-16 WebSocket fan-out via Redis | §3.5, ADR-0004 |
| D-17 Pluggable storage | §3.6, ADR-0005 |
| D-18 Transactional outbox | §3.4, §7.2, §7.3, ADR-0004 |
| D-19 Hosting | Deferred pre-Phase 11 (no architectural impact now) |
| D-20 Auth endpoints vs Keycloak | §3.3, §5 |
| D-21 Server-side cart | §2.1.8 |
| D-22 Tenant isolation via @TenantId | §3.1, ADR-0002 |
| D-23 Session closing rules | §8.3 |
| D-24 Timezone and opening hours | §10.2 |

---

## 13. Out of scope for Phase 0

- Final OpenAPI YAML — Wave 3 deliverable in Phase 0, this document pins the contract shape.
- DB schema DDL — owned by db-engineer in `docs/db/schema.md`.
- Threat model — owned by security-reviewer in `docs/security/threat-model.md`.
- Deployment infra (`infra/`, compose files, CI) — devops-engineer, Phase 1.
