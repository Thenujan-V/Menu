# QR Menu SaaS — Threat Model (Phase 0)

Status: Draft for human gate, Phase 0.
Owner: security-reviewer. Findings-only; no production code exists yet.
Companions: `docs/architecture.md`, `docs/decisions.md`, `docs/requirements.md`, all `docs/features/*.md`, `docs/adr/*`, `docs/db/schema.md`.

Where this document seems to conflict with `docs/decisions.md`, decisions.md wins — the conflict must be reported.

---

## 1. Scope & method

### 1.1 What is modelled
The multi-tenant QR Menu SaaS backend (modular monolith, Spring Boot 4.1, Java 21, MySQL 8.4, Redis, STOMP WebSocket, Keycloak 18.0.2, pluggable LOCAL/S3/Azure storage), as specified by SRS v1.0 + `docs/decisions.md` + `docs/architecture.md`.

### 1.2 Method
STRIDE (Spoofing, Tampering, Repudiation, Information Disclosure, Denial of Service, Elevation of Privilege) is applied **per trust boundary** (§4), then followed by focused per-threat subsections (§5) for threats that span several boundaries. Each row maps to:
- an existing or required control, cited to its binding source (SRS §13, a `D-xx` decision, a CLAUDE.md non-negotiable, or an architecture section),
- a test ID hand-off to QA (format `SEC-T-NN-xx`), to be folded into `docs/qa/test-plan.md`.

Severity scale: `Critical / High / Medium / Low` — Critical/High are release-blocking.

### 1.3 Assumptions
1. Keycloak 18.0.2 is the identity provider for **staff + platform admin only** (D-02, D-04). Customers never hold Keycloak tokens.
2. The MVP is **one backend instance** behind HTTPS termination (TLS at the reverse proxy; backend trusts `X-Forwarded-For` from that proxy only).
3. Keycloak admin console, Redis, MySQL and the storage provider are all on a private network. Only the backend and Keycloak's token/account/login endpoints are exposed.
4. All public URLs are HTTPS. Cookies are `Secure; HttpOnly; SameSite=Lax`.
5. The production realm has `qrmenu-test-cli` (direct-access-grant client) **disabled** (D-20).
6. ADR-0006's upgrade path to Keycloak 26.x is scheduled; while 18.0.2 is live, the mitigations in §5.T-09 are mandatory.

### 1.4 Out of scope (Phase 0)
- Frontend (customer menu, cashier dashboard, admin UI) — not yet built. XSS output-encoding requirements are captured here as expectations for the future frontend.
- Payment settlement / PSP integration (explicitly out of MVP, SRS §1.4).
- Infrastructure / network hardening (owned by devops-engineer, phase 1+).
- Native mobile apps.
- Supply-chain attacks on build artefacts (owned by devops CI pipeline, phase 1).
- Physical security of printed QR codes (operational control for the restaurant).

---

## 2. Assets & actors

### 2.1 Data assets
| ID | Asset | Sensitivity | Location |
|---|---|---|---|
| A-01 | Keycloak staff tokens (JWT) | High | Client memory, `Authorization` header |
| A-02 | Customer-session opaque tokens | High | Client cookie/header, hashed in `customer_session` |
| A-03 | QR tokens | Medium | Printed QR + `table_qr_code` (hashed in DB) |
| A-04 | Order rows (incl. pricing snapshot, order_number) | Medium | `orders`, `order_items`, `order_status_history` |
| A-05 | Price / tax / service-charge configuration | High for integrity | `restaurant.*_rate`, `restaurant.*_enabled` |
| A-06 | Review photos (uploaded images) | Medium | Storage adapter |
| A-07 | Audit log | High for integrity (SRS §13.6, SA-12) | `audit_log` |
| A-08 | Customer PII (minimised, D-04) | Low by design | `review.display_name`, `order.notes`, access logs |
| A-09 | Staff PII (name, email, phone) | Medium | `user` + Keycloak |
| A-10 | Subscription / billing status | Medium | `subscription` |
| A-11 | Platform-admin realm role / credentials | Critical | Keycloak realm role `PLATFORM_ADMIN` |
| A-12 | Keycloak service-account credentials (backend client secret) | Critical | Backend secret store / env |
| A-13 | Outbox events (tenant payload) | Medium | `outbox_event` |
| A-14 | Idempotency responses | Medium | `idempotency_key.response_body` |

### 2.2 Actors
| ID | Actor | Trust | Notes |
|---|---|---|---|
| AC-01 | Anonymous customer (legitimate, in-store) | Semi-trusted | Opaque customer-session, scoped to one dining session |
| AC-02 | Remote QR abuser | Hostile | Scans/leaked QR from outside the venue |
| AC-03 | Cashier | Authenticated staff | `RestaurantUser` role `CASHIER` |
| AC-04 | Kitchen staff | Authenticated staff | Read + PREPARING→READY only |
| AC-05 | Manager | Authenticated staff | Menu, tables, reports, force-close |
| AC-06 | Owner | Authenticated staff | Full tenant admin incl. staff mgmt |
| AC-07 | Platform admin | Realm role `PLATFORM_ADMIN` | Cross-tenant |
| AC-08 | Malicious tenant | Authenticated in their own tenant | Tries to reach other tenants |
| AC-09 | Rival restaurant / review bomber | Hostile outsider | Spam, enumeration |
| AC-10 | Keycloak (IdP) | Dependency | Trusted for token issuance |
| AC-11 | MySQL | Trusted internal | Primary store |
| AC-12 | Redis | Trusted internal, never source of truth (D-16) | Cache / rate-limit / pub-sub |
| AC-13 | Storage provider | Semi-trusted | Images only |
| AC-14 | SMTP | Semi-trusted | Via Keycloak |
| AC-15 | External unauthenticated attacker | Hostile | Direct API probe |
| AC-16 | Deactivated staff | Hostile (was-trusted) | Holds unexpired JWT |

---

## 3. Trust boundaries

```mermaid
flowchart LR
  subgraph untrusted[Public Internet]
    cust[Customer browser]
    attacker[Attacker]
    staffBrowser[Staff/Admin browser]
  end

  subgraph edge[Edge / Reverse Proxy - TLS]
    rp[Reverse proxy / TLS term]
  end

  subgraph app[Trusted Private Network]
    be[Backend monolith - Spring Boot 4.1]
    kcLogin[Keycloak login endpoints<br/>/realms/qrmenu/* public]
    kcAdmin[Keycloak admin console<br/>firewalled, non-public]
  end

  subgraph data[Data plane - private]
    mysql[(MySQL 8.4)]
    redis[(Redis)]
    storage[(LOCAL/S3/AzureBlob)]
    smtp[(SMTP)]
  end

  cust -- /api/public/** + /ws + Cookie qr_cs --> rp
  staffBrowser -- /api/** + /ws + Bearer JWT --> rp
  attacker -. probes .-> rp
  rp --> be

  staffBrowser -- OIDC Auth Code + PKCE --> kcLogin
  be -- JWKS + Admin REST --> kcLogin
  be <--> mysql
  be <--> redis
  be -- put/get/signed URL --> storage
  kcLogin -- mail --> smtp
```

Numbered trust boundaries used in the STRIDE tables:

- **TB-1**: Customer → Backend public API (`/api/public/**`), WebSocket (customer scope).
- **TB-2**: Staff → Backend admin API (`/api/**`), WebSocket (staff scope).
- **TB-3**: Staff ↔ Keycloak (hosted login / password reset / verify-email).
- **TB-4**: Backend ↔ Keycloak (JWKS + Admin REST).
- **TB-5**: Backend ↔ MySQL.
- **TB-6**: Backend ↔ Redis.
- **TB-7**: Backend ↔ Storage adapter.
- **TB-8**: Keycloak ↔ SMTP.
- **TB-9**: In-process module-to-module boundary (ArchUnit).

---

## 4. STRIDE per trust boundary

Legend: **L**ikelihood / **I**mpact each `L/M/H`. Residual risk is after controls. Tests are IDs to be folded into `docs/qa/test-plan.md`.

### 4.1 TB-1: Customer → Public API / WebSocket

| STRIDE | Threat | Scenario | L/I | Control (source) | Residual | Test |
|---|---|---|---|---|---|---|
| S | Impersonate another customer session | Attacker steals/guesses `X-Customer-Session` and replays | M/H | 256-bit `SecureRandom`, SHA-256 hashed at rest, constant-time compare, `HttpOnly;Secure;SameSite=Lax` cookie `qr_cs`, mismatch → 401 (D-04, arch §3.2) | Low | SEC-T-01-01, SEC-T-04-01, SEC-T-04-02 |
| S | Brute-force QR token | Guess 128-bit token at `/public/qr/{token}/resolve` | L/M | ≥128-bit SecureRandom, hashed, 60/min/IP rate limit, monitor 404 rate (arch §4.1, rule 7) | Low | SEC-T-03-01, SEC-T-03-02 |
| S | Cross-tenant spoof via body/path restaurantId | Body carries another restaurant's ID | L/H | `TenantResolutionService` resolves from QR/customer session/slug only; body never authority (SRS §13.2, D-15, D-22) | Low | SEC-T-01-02 |
| T | Price tampering on submit | Client sends lower `expectedTotal` | L/H | `PricingCalculator` server-side, snapshot persisted, 409 `ORDER_PRICE_CHANGED` (rule 2, D-08, arch §3.7) | Low | SEC-T-05-01 |
| T | Mass assignment of price/role/sessionId in DTO | Attacker adds extra JSON fields | L/H | DTO records with strict fields; price always re-read in-tx (arch §2.1.5) | Low | SEC-T-05-02 |
| T | Modify someone else's cart via `cartItemId` | Sequential or guessable cart IDs | L/M | Public IDs opaque ULID/UUID; every cart-item fetch scoped to `customer_session_id` (IDOR check) | Low | SEC-T-01-05 |
| R | Deny ordering | Customer disputes submission | L/M | Order holds `customer_session_id`, `created_at`, IP in access log; outbox event persisted (rule 5) | Low | SEC-T-11-01 |
| I | IDOR on order IDs | Enumerate orders at same table/party | L/H | Opaque IDs + authorisation check against caller's dining_session (D-05 privacy) | Low | SEC-T-01-03, SEC-T-01-04 |
| I | IDOR on review IDs | Edit/delete another customer's review | L/M | Opaque IDs + authorisation: edit scoped to original `customer_session_id` + 48 h (D-10, RV-05) | Low | SEC-T-01-06 |
| I | XSS via stored dish name / review text / display_name | `<script>` appears in cashier dashboard | M/H | Backend never renders HTML; `Content-Type: application/json`; length + control-char validation; CSP at proxy; **frontend MUST output-encode** (flagged §6) | Medium (frontend) | SEC-T-07-01 |
| I | Reflected/stored HTML in `ProblemDetail` | Error response echoes attacker input | L/M | `ProblemDetail` uses `application/problem+json`; echoed params encoded via Jackson | Low | SEC-T-07-02 |
| D | Order/cart/review spam | Flood public endpoints | H/M | Redis token buckets (arch §4.1); party cap D-05; cashier verification | Medium | SEC-T-02-01, SEC-T-10-01 |
| D | Party-creation flood (remote QR abuse) | Attacker creates many parties on one table | H/M | `max_parties_per_table` cap; 10/min/IP + 5/min/table rate limit; staff close empties | Medium | SEC-T-02-01, SEC-T-02-02 |
| D | WebSocket connection flood | Thousands of STOMP connects | M/M | Rate limit on `/ws` CONNECT; idle 60 s; heartbeat 10/10 (arch §4.4); proxy conn limits | Medium | SEC-T-08-02 |
| E | Customer → staff escalation | Crafted `Authorization` header on `/api/public/**` | L/H | Two separate Spring Security chains; `/api/**` requires valid JWT; path routing in `SecurityConfig` (arch §4) | Low | SEC-T-02-03 |
| E | Bypass Ordering subscription gate | Call ordering endpoint while expired | M/M | `OrderingSubscriptionGuard` → 403 `ORDERING_NOT_SUBSCRIBED` (D-13) | Low | SEC-T-13-01, SEC-T-13-02 |

### 4.2 TB-2: Staff → Admin API / WebSocket

| STRIDE | Threat | Scenario | L/I | Control | Residual | Test |
|---|---|---|---|---|---|---|
| S | JWT forgery | Attacker crafts JWT, forges `alg:none` or `alg:HS256` with public key | L/H | `JwtDecoder` pins RS256; issuer + audience + exp validated; JWKS from Keycloak only (arch §3.3) | Low | SEC-T-02-04 |
| S | Deactivated staff with still-valid token | Fired cashier uses cached token until exp | M/H | `RestaurantMembershipFilter` checks `RestaurantUser.status=ACTIVE` on every request; deactivation revokes (plus staff logout triggers Keycloak session invalidation via admin REST) | Low | SEC-T-02-05 |
| S | Spoof `X-Restaurant-Id` for a tenant the staff doesn't belong to | Staff of tenant A sends `X-Restaurant-Id: B` | M/H | Membership filter verifies DB row, 403 `TENANT_MISMATCH` (D-15, SRS §13.2) | Low | SEC-T-01-07 |
| T | Modify order totals through admin endpoint | Cashier edits price | L/H | Totals snapshotted on order; admin edits forbidden on finalized rows; `@Version` optimistic lock (arch §3.7, §9) | Low | SEC-T-05-03 |
| T | Tamper audit log | Attacker (incl. owner) modifies audit rows to hide actions | L/H | `audit_log` is append-only; no UPDATE/DELETE endpoints; DB role grants `INSERT,SELECT` only (rule 10) | Medium — depends on DB grants | SEC-T-11-02 |
| R | Deny having cancelled an order / closed a session | Manager denies force-close | L/M | `audit_log` row with actor sub, reason, metadata (D-23, D-07, SA-12) | Low | SEC-T-17-01, SEC-T-11-03 |
| I | Cross-tenant read via SQL injection on native query | Native query with concatenated restaurantId | L/H | No native queries with concatenation (use JPQL/params); Hibernate `@TenantId` filter; ArchUnit rule enforced (D-22, arch §3.1) | Low | SEC-T-07-03 |
| I | Read other tenant's orders by passing another tenant's internal BIGINT | Attacker guesses sequential order PK | L/M | Public IDs are opaque; Hibernate `@TenantId` discriminator rejects reads outside `TenantContext` | Low | SEC-T-01-08 |
| I | PLATFORM_ADMIN endpoint reachable by regular staff | `/api/platform/**` accessed with OWNER token | L/Critical | Realm role `PLATFORM_ADMIN` required; `@PreAuthorize("hasRole('PLATFORM_ADMIN')")`; filter chain scoped (arch §4.2) | Low | SEC-T-02-06 |
| D | Report / analytics heavy queries | Manager runs unbounded report | M/M | Pagination + max page size; per-subject rate limit on `/api/**` (arch §4.2); DB query timeouts | Medium | SEC-T-02-07 |
| D | Upload flood (5 MB images) | Staff uploads many large images | L/M | 5 MB max, content-length pre-check, rate limit on `/api/menu/**` uploads, re-encode fails fast on bad input (rule 9) | Medium | SEC-T-07-04 |
| E | Horizontal role escalation across tenants | Cashier in tenant A uses token to admin-act in tenant B | L/H | Role comes from `RestaurantUser` row of (sub, restaurantId), not JWT; path-scoped RBAC (D-15, arch §3.3) | Low | SEC-T-02-08 |
| E | Vertical escalation CASHIER → OWNER | Staff self-promotes via API | L/H | Staff mgmt endpoints require OWNER; validated server-side; audited (SRS AU-06/07) | Low | SEC-T-02-09 |
| E | WebSocket cross-tenant SUBSCRIBE | Staff of A subscribes to `/topic/r/B/cashier` | M/H | SUBSCRIBE interceptor calls `MembershipService.assertMembership` per destination (arch §4.4, D-16) | Low | SEC-T-08-01 |

### 4.3 TB-3: Staff ↔ Keycloak

| STRIDE | Threat | Scenario | L/I | Control | Residual | Test |
|---|---|---|---|---|---|---|
| S | Phishing / hostile login page | Attacker hosts fake Keycloak | M/M | Hosted on known HTTPS domain; staff training (operational); never embedded in iframe (`X-Frame-Options: DENY`) | Medium | SEC-T-09-02 |
| T | Tamper with redirect URI | OAuth open-redirect to attacker site | L/H | Keycloak client has an allow-list of redirect URIs; PKCE required (arch §5) | Low | SEC-T-09-03 |
| R | Account repudiation | Staff denies logging in | L/M | Keycloak login audit logs (in Keycloak); mirrored to `audit_log` on sensitive backend actions | Low | — |
| I | Password reset token leak via email | Email in transit | L/M | TLS SMTP; short-lived reset tokens (Keycloak default) | Low | — |
| D | Login brute force | Password spray against staff accounts | M/H | Keycloak brute-force detection ON (D-02); rate limits at reverse proxy | Low | SEC-T-09-04 |
| E | Password grant abuse in prod | Prod realm accidentally enables direct-access grants | L/Critical | `qrmenu-test-cli` disabled in prod; realm export reviewed; checked in CI (phase 1) (D-20) | Low | SEC-T-09-05 |

### 4.4 TB-4: Backend ↔ Keycloak (JWKS + Admin REST)

| STRIDE | Threat | Scenario | L/I | Control | Residual | Test |
|---|---|---|---|---|---|---|
| S | Backend talks to a spoofed Keycloak | DNS poisoning | L/H | HTTPS + pinned issuer URL; private network only (assumption 3) | Low | — |
| T | Admin REST request replay / tampering | Attacker intercepts and replays `createUser` | L/H | Service-to-service over HTTPS; service-account client secret stored in env/secret store (never in repo) (arch §3.3) | Low | SEC-T-12-01 |
| R | No audit of IdP admin operations | Who created which user? | L/M | `audit_log` write on `RegistrationOrchestrator.register` and staff create/deactivate (arch §3.9) | Low | SEC-T-11-04 |
| I | Backend leaks service account secret in logs/stack trace | Exception dumps header | M/H | Secret only in env; log scrubber for `Authorization`; secrets never serialised (rule 11) | Low | SEC-T-12-02 |
| D | Keycloak unavailable blocks registration | Backend hangs on Admin REST | M/M | Timeouts + circuit breaker on `IdentityProviderClient`; 503 `UPSTREAM_UNAVAILABLE` | Low | SEC-T-12-03 |
| E | Over-privileged service account | Service account has `realm-admin` → attacker who gets the secret can do anything | L/Critical | Least privilege: only `realm-management.manage-users` on the realm (D-02, arch §5) | Low | SEC-T-09-06 |

### 4.5 TB-5: Backend ↔ MySQL

| STRIDE | Threat | Scenario | L/I | Control | Residual | Test |
|---|---|---|---|---|---|---|
| S | Backend talks to rogue DB | DNS/host swap | L/H | Private network; DSN in env; TLS to DB in prod | Low | — |
| T | SQL injection via native query | `nativeQuery=true` with string concat | L/H | Parameterised JPQL + Hibernate; **banned pattern lint** on `createNativeQuery` string concat; reviewed in `security-reviewer` findings per slice | Low | SEC-T-07-03 |
| T | Cross-tenant row mutation via missing `restaurant_id` filter | Developer forgets WHERE clause | L/H | `@TenantId` discriminator auto-filter (D-22); ArchUnit + integration test each repo with empty context throws (arch §3.1) | Low | SEC-T-01-09 |
| R | Audit log mutation | Attacker UPDATEs `audit_log` | L/H | DB grant: app role has `INSERT, SELECT` only on `audit_log`; no UPDATE/DELETE | Low (if grants enforced) | SEC-T-11-02 |
| I | DB dump leak | Backup unencrypted | L/Critical | Encrypted backups (operational, devops phase 11); PII minimised by design (D-04) | Medium | SEC-T-11-05 |
| D | Lock contention / deadlock on party allocation | Many concurrent scans same table | M/M | Row lock bounded, unique index fallback; `503 PARTY_LABEL_RACE` + Retry-After (D-05, arch §8.2); concurrency test suite | Low | SEC-T-02-02 |
| E | App user with DDL privileges | Attacker drops tables | L/Critical | App DB user: DML only, no DDL; Flyway uses separate migration user | Low | SEC-T-12-04 |

### 4.6 TB-6: Backend ↔ Redis

| STRIDE | Threat | Scenario | L/I | Control | Residual | Test |
|---|---|---|---|---|---|---|
| S | Rogue Redis | Attacker on network | L/H | Private network; `requirepass` + TLS in prod | Low | — |
| T | Cache poisoning: public menu | Attacker writes malicious payload to `r:{id}:menu:v*` | L/M | Keys always written by backend only, tenant-prefixed; invalidation via `afterCommit`; readers re-populate; never trust Redis as source of truth (D-16, arch §6) | Low | SEC-T-15-01 |
| T | Rate-limit bypass by writing bucket key | Reset `rl:*` | L/M | Redis ACL restricts network; backend-only access (assumption 3) | Low | — |
| R | Pub/sub ghost events | Replay WebSocket events | L/L | Events are notifications only (best-effort); DB is source of truth (NT-07, rule 5) | Low | — |
| I | Rate-limit keys contain tokens | Key = `rl:order:{customer_session_token}` | M/M | Keys use hashed session id prefix only, never raw token (rule 11) | Low | SEC-T-12-05 |
| D | Redis down → rate limits fail open | No limit if cache is unreachable | M/M | Fail-closed on rate limit for public write endpoints (return 503); fail-open on cache reads | Medium | SEC-T-02-10 |
| E | Session store in Redis bypassable | Not applicable — sessions live in MySQL (D-04, D-16) | — | Redis never source of truth | — | — |

### 4.7 TB-7: Backend ↔ Storage

| STRIDE | Threat | Scenario | L/I | Control | Residual | Test |
|---|---|---|---|---|---|---|
| S | Attacker serves file from another tenant's path | Guess key | L/M | Keys = ULID under `{restaurantPublicId}/{kind}/{ulid}.{ext}` (D-17); public reads via signed short-TTL URLs; LOCAL via HMAC-signed `/media/{key}` | Low | SEC-T-16-01 |
| T | Path traversal in storage key | Key contains `../` | L/H | Keys generated server-side, never user input; validator rejects separators (D-17, arch §3.6) | Low | SEC-T-16-02 |
| T | Malicious upload (polyglot, SVG, oversized, EXIF exploit) | Image contains JS or shell | M/H | Magic-byte check (`jpeg`/`png`/`webp` only, **no SVG**); size ≤ 5 MB; re-encode via ImageIO; strip EXIF (rule 9, D-17) | Low | SEC-T-07-05 |
| T | Direct PUT bypass (presigned URL leaked) | Attacker uploads via presigned URL meant for read | L/M | Writes always via backend; signed URLs are GET-only with TTL | Low | SEC-T-16-03 |
| R | Image upload not audited for moderation surface | — | L/L | Moderation events written to `audit_log` (RV-13, arch §3.9) | Low | — |
| I | Signed URL replayed after revocation | Deleted review's photo still accessible | L/M | Short TTL (minutes); object actually deleted via async outbox event; signatures bound to key+exp | Low | SEC-T-16-04 |
| D | Upload-bomb (zip-of-death-style re-encode OOM) | Decompression-bomb PNG | L/M | Decode via ImageIO with a pixel-dimension cap; memory-bounded re-encode; reject if dimensions > limit | Medium | SEC-T-07-06 |
| E | LOCAL adapter serves arbitrary files | Path traversal on `/media/{key}` | L/H | Keys validated against allow-list of chars; served from `app.storage.local.root` only; normalised path check (D-17) | Low | SEC-T-16-02 |

### 4.8 TB-8: Keycloak ↔ SMTP

| STRIDE | Threat | Scenario | L/I | Control | Residual | Test |
|---|---|---|---|---|---|---|
| S | Spoofed SMTP server | Keycloak sends creds to attacker | L/M | TLS+auth on SMTP; private network in prod | Low | — |
| I | Password reset tokens in logs | Keycloak logs raw link | L/M | Keycloak default log config does not log tokens; review in phase 1 config | Medium | SEC-T-12-06 |
| D | Mail flood via account enumeration | Attacker triggers many "forgot password" | M/L | Keycloak brute-force detection (D-02); rate-limit at proxy | Medium | SEC-T-09-04 |

### 4.9 TB-9: In-process module-to-module

| STRIDE | Threat | Scenario | L/I | Control | Residual | Test |
|---|---|---|---|---|---|---|
| T | Module reads another module's repository directly | Ordering reads `menu` tables bypassing `PriceLookupService` | L/M | ArchUnit rules: repositories internal; cross-module via application-service only (arch §2.2) | Low | SEC-T-09-07 (ArchUnit) |
| E | Direct `audit_log` or `outbox_event` writes bypass helpers | Any module inserts rows | L/M | ArchUnit: only `shared.audit` / `shared.outbox` may write those tables (arch §3.4, §3.9) | Low | SEC-T-11-06 |

---

## 5. Focused threats (T-01 … T-17)

### T-01 Cross-tenant access via spoofed `X-Restaurant-Id` (D-15, D-22)
- **Scenario**: Authenticated OWNER of tenant A sends `X-Restaurant-Id: B` with calls to `/api/menu`, `/api/orders`, `/api/platform/**`.
- **Control**: `RestaurantMembershipFilter` validates the (`sub`, `restaurantId`) membership row and its role against the endpoint's required roles. `TenantContext` is set from the validated value only. Hibernate `@TenantId` discriminator enforces at every query. Public endpoints never read `restaurantId` from the body.
- **Test (QA)**: `SEC-T-01-07` cross-tenant 403; `SEC-T-01-08` ID-enumeration through valid membership; `SEC-T-01-09` repository without `TenantContext` throws.

### T-02 Party-creation flooding (remote QR abuse, D-05)
- **Scenario**: QR photo leaks (social media). Attacker scripts 1000 parties.
- **Control**: `max_parties_per_table` cap (default 4), 10/min/IP + 5/min/table Redis rate limit, cashier verifies every order, staff can close empty parties. Repeated miss patterns trigger alerting.
- **Test**: `SEC-T-02-01` rate-limit returns 429; `SEC-T-02-02` 409 TABLE_FULL at cap under concurrency.

### T-03 QR token brute-force
- **Scenario**: Attacker iterates URL-safe strings against `/public/qr/{token}/resolve`.
- **Control**: ≥128-bit SecureRandom, hashed at rest, 60/min/IP limit, monitor 404 ratio alert.
- **Test**: `SEC-T-03-01` entropy & length; `SEC-T-03-02` 404 timing constant; `SEC-T-03-03` rate limit kicks in.

### T-04 Customer-session hijack
- **Scenario**: Attacker on same network sniffs cookie, or gets it from a shared device.
- **Control**: 256-bit SecureRandom; stored SHA-256 hash; constant-time compare; `HttpOnly;Secure;SameSite=Lax`; one dining session per token; revoked on session CLOSE/EXPIRE (except review window D-10); rotated on party close.
- **Test**: `SEC-T-04-01` cookie flags; `SEC-T-04-02` revocation immediate; `SEC-T-04-03` constant-time compare under timing probe.

### T-05 Order-submit price tampering
- **Scenario**: Client sends `expectedTotal` lower than server view.
- **Control**: `PricingCalculator` recomputes using fresh `food_item` prices; snapshot persisted; 409 `ORDER_PRICE_CHANGED`.
- **Test**: `SEC-T-05-01` lower total rejected; `SEC-T-05-02` mass-assignment of `unit_price` ignored; `SEC-T-05-03` staff cannot mutate totals after submit.

### T-06 Idempotency replay / conflict
- **Scenario**: Client reuses `Idempotency-Key` with different body (or attacker replays victim's key).
- **Control**: `idempotency_key` table: `(scope, key)` unique, `request_hash` matched. Same key+hash → stored response; same key, different hash → `409 IDEMPOTENCY_KEY_REUSED`. Scope prefix prevents cross-endpoint replay. Keys scoped per customer session via `request_hash`.
- **Test**: `SEC-T-06-01` same key + same hash → same order id; `SEC-T-06-02` same key + different hash → 409; `SEC-T-06-03` concurrent submits one wins.

### T-07 Upload abuse
- **Scenario**: Staff/review uploads polyglot GIF/PHP, SVG with script, EXIF JS, oversized bomb.
- **Control**: Magic bytes + allow-list (jpeg/png/webp; **no SVG**); size ≤ 5 MB; re-encode via ImageIO; EXIF stripped; thumb+full generated; keys ULID; served with `Content-Type` from re-encode, `X-Content-Type-Options: nosniff`; storage adapter never serves executable types.
- **Test**: `SEC-T-07-01` stored XSS vector in review text; `SEC-T-07-02` ProblemDetail encoding; `SEC-T-07-03` SQL injection probes negative; `SEC-T-07-04` oversized rejected; `SEC-T-07-05` SVG rejected; `SEC-T-07-06` decompression bomb rejected.

### T-08 WebSocket cross-tenant subscribe
- **Scenario**: Staff of tenant A opens `/topic/r/B/cashier`; customer of party 3A opens `/topic/r/.../session/3B`.
- **Control**: STOMP SUBSCRIBE interceptor parses destination, calls `MembershipService.assertMembership` or verifies customer-session's dining session; CONNECT requires JWT or customer token.
- **Test**: `SEC-T-08-01` cross-tenant SUBSCRIBE rejected; `SEC-T-08-02` CONNECT rate limit; `SEC-T-08-03` customer cannot subscribe to another party.

### T-09 Keycloak 18.0.2 EOL exposure (D-02)
- **Scenario**: Known CVE in 18.0.2 exploitable via exposed admin console or token endpoint.
- **Control**: Image pinned; admin console firewalled (not public); brute-force detection on; service account scoped to `manage-users`; RS256 pinned; no password grant in prod; upgrade plan ADR-0006. See companion doc `docs/security/keycloak-18-risk.md` (produced per-slice).
- **Test**: `SEC-T-09-01` admin console unreachable from public; `SEC-T-09-02` iframe-blocked login; `SEC-T-09-03` redirect allow-list enforced; `SEC-T-09-04` brute-force detection triggers; `SEC-T-09-05` password grant disabled in prod realm; `SEC-T-09-06` service-account roles restricted.

### T-10 Review abuse
- **Scenario**: Review bombing (fake reviews from non-eligible sessions), rating manipulation, spam reports to hide competitor reviews.
- **Control**: Review submission requires `customer_session_id` to own an order containing the item with status SERVED/COMPLETED (D-10, RV-05); one review per order item; edit window 48 h; review window 7 d; rate limit 10/day/customer-session; moderation flow audited (RV-12/13).
- **Test**: `SEC-T-10-01` eligibility enforced; `SEC-T-10-02` duplicate rejected; `SEC-T-10-03` edit outside 48 h rejected; `SEC-T-10-04` moderation audited.

### T-11 Audit log integrity
- **Scenario**: Owner edits `audit_log` to hide a force-close.
- **Control**: `audit_log` append-only by convention + DB grants (INSERT/SELECT only for app user); `AuditLogger` is the single writer; ArchUnit forbids other writers.
- **Test**: `SEC-T-11-01` order placement recorded; `SEC-T-11-02` UPDATE on `audit_log` rejected by DB grants; `SEC-T-11-03` force-close recorded with actor+reason; `SEC-T-11-04` IdP admin ops audited; `SEC-T-11-05` backup encryption verified; `SEC-T-11-06` ArchUnit catches bypass writes.

### T-12 Log hygiene (rule 11)
- **Scenario**: Full customer-session token or JWT appears in an error stack trace / access log.
- **Control**: Logback pattern masks `Authorization`, `X-Customer-Session`, `Set-Cookie`; customer-session logged as 8-char hash prefix only; passwords never flow through backend (D-20).
- **Test**: `SEC-T-12-01` request logging strips secret headers; `SEC-T-12-02` exception serialiser strips; `SEC-T-12-05` Redis keys hold hash prefix only; `SEC-T-12-06` SMTP mail log review.

### T-13 Subscription bypass (D-13)
- **Scenario**: Restaurant with EXPIRED Ordering subscription calls `/api/public/orders` or `/api/public/reviews`.
- **Control**: `OrderingSubscriptionGuard` → 403 `ORDERING_NOT_SUBSCRIBED`; applied at REST and on WebSocket SUBSCRIBE; TRIAL/ACTIVE pass; EXPIRED/SUSPENDED fail.
- **Test**: `SEC-T-13-01` expired tenant blocked on submit; `SEC-T-13-02` WS subscribe to `/cashier` blocked when expired; `SEC-T-13-03` staff can still manage existing orders during grace.

### T-14 Outbox relay poisoning / replay (D-18)
- **Scenario**: Attacker with DB access (insider) inserts spoofed `outbox_event` rows; or a crashed relay re-publishes.
- **Control**: `outbox_event` is tenant-scoped; the relay uses `FOR UPDATE SKIP LOCKED`; `sent_at` + `attempts` prevent reprocessing; events carry `tenant_id` checked against subscriber tenant on SUBSCRIBE; WS delivery is best-effort, DB is source of truth so replay is safe-but-capped.
- **Test**: `SEC-T-14-01` sent events not re-dispatched; `SEC-T-14-02` tenant mismatch on event drops; `SEC-T-14-03` max-attempts dead-letters.

### T-15 Public menu cache poisoning
- **Scenario**: Attacker tricks system into caching another tenant's menu under victim's key.
- **Control**: Cache keys are backend-generated and tenant-prefixed (`r:{restaurantId}:menu:v{version}`); invalidation via `afterCommit`; readers never trust Redis (D-16); price at order time always re-read from DB (arch §6).
- **Test**: `SEC-T-15-01` tenant A write does not evict/poison tenant B; `SEC-T-15-02` post-commit invalidation works; `SEC-T-15-03` menu edit visible within TTL budget.

### T-16 Storage adapter path traversal (D-17)
- **Scenario**: Attacker uploads with filename `../../etc/passwd.jpg`; or crafts key for LOCAL `/media/...`.
- **Control**: Keys fully generated server-side (`ULID`); any user-supplied segment rejected; `Path.normalize()` + prefix check on LOCAL; S3/Azure use SDK — no shell path semantics; signed URLs bound to generated key.
- **Test**: `SEC-T-16-01` user key ignored; `SEC-T-16-02` LOCAL `/media/../etc/passwd` → 400/404; `SEC-T-16-03` signed URL only GET; `SEC-T-16-04` expired signed URL rejected.

### T-17 Force-close session abuse (D-23)
- **Scenario**: A cashier force-closes an active party to steal cash / hide orders.
- **Control**: `force=true` requires **manager+** role, a reason is required, audited (actor, target session, reason, timestamp); non-forced close rejected with open non-terminal orders.
- **Test**: `SEC-T-17-01` cashier cannot force-close; `SEC-T-17-02` reason required; `SEC-T-17-03` audit row present with all metadata.

---

## 6. Required security regression tests (hand-off to QA)

QA folds these into `docs/qa/test-plan.md` and the traceability matrix.

Tenant isolation (T-01)
- SEC-T-01-01 customer session only accesses own cart/order
- SEC-T-01-02 public endpoint ignores body `restaurantId`
- SEC-T-01-03 IDOR on order public id across parties at same table
- SEC-T-01-04 IDOR on order public id across tenants
- SEC-T-01-05 IDOR on cart item id across sessions
- SEC-T-01-06 IDOR on review id across customer sessions
- SEC-T-01-07 staff `X-Restaurant-Id` mismatch → 403 TENANT_MISMATCH
- SEC-T-01-08 BIGINT PK probing with valid membership of another tenant rejected
- SEC-T-01-09 repository call with empty TenantContext throws

Rate limit / abuse (T-02, T-10)
- SEC-T-02-01 party creation 10/min/IP enforced
- SEC-T-02-02 party cap + concurrent scans never over-allocate
- SEC-T-02-03 customer chain rejects `Authorization` bearer
- SEC-T-02-04 JWT alg=none / HS256 rejected
- SEC-T-02-05 deactivated staff blocked despite valid JWT
- SEC-T-02-06 PLATFORM_ADMIN endpoint requires realm role
- SEC-T-02-07 report pagination enforced
- SEC-T-02-08 cross-tenant role not transferred
- SEC-T-02-09 vertical escalation CASHIER→OWNER rejected
- SEC-T-02-10 rate-limit fails closed on Redis outage for write endpoints

QR brute force (T-03)
- SEC-T-03-01 token length/entropy proof
- SEC-T-03-02 404 timing constant
- SEC-T-03-03 60/min/IP enforced

Customer session (T-04)
- SEC-T-04-01 cookie flags present
- SEC-T-04-02 session CLOSE revokes token immediately
- SEC-T-04-03 constant-time compare

Pricing (T-05)
- SEC-T-05-01 server recomputes; low expectedTotal rejected
- SEC-T-05-02 extra DTO fields ignored
- SEC-T-05-03 staff endpoint cannot mutate totals

Idempotency (T-06)
- SEC-T-06-01 same key+hash → same order
- SEC-T-06-02 same key, different hash → 409
- SEC-T-06-03 concurrent duplicates one wins

Input/Output (T-07)
- SEC-T-07-01 stored XSS payload stored raw, served JSON (contract for frontend encoding)
- SEC-T-07-02 ProblemDetail encodes params
- SEC-T-07-03 SQLi probes on all native queries negative
- SEC-T-07-04 upload size cap
- SEC-T-07-05 SVG upload rejected
- SEC-T-07-06 decompression bomb rejected

WebSocket (T-08)
- SEC-T-08-01 cross-tenant SUBSCRIBE rejected
- SEC-T-08-02 CONNECT rate limit
- SEC-T-08-03 customer session cannot subscribe to another party

Keycloak (T-09)
- SEC-T-09-01 admin console not reachable from public
- SEC-T-09-02 iframe blocking
- SEC-T-09-03 redirect URI allow-list
- SEC-T-09-04 brute-force lock after N attempts
- SEC-T-09-05 password grant disabled in prod realm
- SEC-T-09-06 service-account roles minimal
- SEC-T-09-07 ArchUnit: no cross-module repository access

Reviews (T-10)
- SEC-T-10-01 only SERVED/COMPLETED items reviewable
- SEC-T-10-02 one review per order item
- SEC-T-10-03 edit outside 48 h rejected
- SEC-T-10-04 moderation action audited

Audit (T-11)
- SEC-T-11-01 order placement recorded in access log
- SEC-T-11-02 UPDATE on audit_log blocked by DB grants
- SEC-T-11-03 force-close audit row complete
- SEC-T-11-04 IdP admin ops audited
- SEC-T-11-05 backup encrypted
- SEC-T-11-06 ArchUnit forbids audit bypass

Secrets / logging (T-12)
- SEC-T-12-01 Authorization header masked in logs
- SEC-T-12-02 exception payload scrubbed
- SEC-T-12-03 Keycloak timeout → 503
- SEC-T-12-04 Flyway user separate from app user
- SEC-T-12-05 rate-limit keys hash prefix only
- SEC-T-12-06 SMTP log review

Subscription gate (T-13)
- SEC-T-13-01 expired Ordering blocks submit
- SEC-T-13-02 expired Ordering blocks WS cashier subscribe
- SEC-T-13-03 mid-service grace period semantics

Outbox (T-14)
- SEC-T-14-01 no re-dispatch
- SEC-T-14-02 tenant mismatch drops event
- SEC-T-14-03 dead-letter after max attempts

Cache (T-15)
- SEC-T-15-01 tenant isolation of cache keys
- SEC-T-15-02 afterCommit invalidation
- SEC-T-15-03 TTL budget respected

Storage (T-16)
- SEC-T-16-01 user-key ignored
- SEC-T-16-02 path traversal blocked
- SEC-T-16-03 signed URL GET-only
- SEC-T-16-04 expired signed URL rejected

Force-close (T-17)
- SEC-T-17-01 cashier cannot force
- SEC-T-17-02 reason required
- SEC-T-17-03 audit row metadata complete

ArchUnit / enforcement (TB-9)
- SEC-T-09-07 no repository called outside owning module
- SEC-T-11-06 only shared.audit writes audit_log
- SEC-T-14-04 only shared.outbox writes outbox_event

---

## 7. Phase 0 verdict

**Verdict: PASS.**

Rationale:
- Every non-negotiable control from CLAUDE.md (§Non-negotiable rules 1–11) is anchored to an existing D-xx decision or an explicit architecture section with a test ID assigned.
- No binding decision is in conflict with a threat requiring code to fix at Phase 0; where additional enforcement is required (e.g. DB grants for `audit_log`, rate-limit fail-closed, frontend output encoding), it is a Phase 1+ obligation captured in SEC-T-xx tests and in `docs/security/findings-<phase>.md` per slice.
- Keycloak 18.0.2 EOL is an accepted risk (D-02) with concrete mitigations and an upgrade ADR; the per-slice `keycloak-18-risk.md` is scheduled to accompany findings in the auth slice (phase 2).
- No new blocking questions were identified; no append to `docs/decisions.md` → "New questions raised by agents".

Phase 0 is therefore not blocked by security. Each subsequent slice must still pass its own `findings-<phase>.md` gate.
