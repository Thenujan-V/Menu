# Decisions & Open Questions

The product owner (you) owns this file. Agents **read** it and must not
change a decision on their own. If an agent finds a new gap, it adds it under
"New questions raised by agents" at the bottom and stops for your answer.

Status values:
- `PENDING`: needs your answer. **Blocking** ones must be answered before the listed phase starts.
- `DEFAULT`: a recommended default is adopted unless you change it.
- `DECIDED`: final.

---

## A. Conflicts between the chosen stack and the SRS

### D-01 Spring Boot version (DECIDED: Spring Boot 4.1.x + Java 21)
Use the latest 4.1.x patch. Boot 4 brings Jakarta EE 11, Hibernate ORM 7, Jackson 3 and
modular starters. Agents must follow the Boot 4 docs/migration guide, **not** Boot 3 examples
(e.g. Jackson 3 packages `tools.jackson.*`, renamed starters, Testcontainers 2 artifacts).

### D-02 Keycloak version (DECIDED: Keycloak 18.0.2, by product-owner choice)
Known trade-off: 18.0.2 is from 2022 and no longer receives security fixes. Mitigations (binding):
- Image pinned to `quay.io/keycloak/keycloak:18.0.2` (Quarkus distribution). There is no `/auth`
  context path, so the issuer is `http://<host>/realms/qrmenu`.
- The backend validates tokens with `spring-boot-starter-oauth2-resource-server` (JWT, RS256 pinned).
  **No** Keycloak adapter library.
- **Don't** use the `keycloak-admin-client` jar. Its 18.x line is built on javax/RESTEasy and
  clashes with Boot 4 (Jakarta). Call the Keycloak Admin REST API directly with Spring `RestClient`
  behind `IdentityProviderClient`, authenticated with the backend's client-credentials token.
- Keycloak is never exposed except its login/account endpoints. The admin console isn't public.
  Brute-force detection is on and the service account has least privilege.
- Organizations (26.x+) isn't available, so tenancy stays in the app DB (`RestaurantUser`). That was already the design.
- `docs/adr/` gets an ADR "Keycloak 18 → 26 upgrade path", so the upgrade is a planned task, not a rewrite.

### D-03 Database: MySQL instead of PostgreSQL (DECIDED: MySQL 8.4 LTS + Spring Data JPA / Hibernate 7)
The SRS is written for PostgreSQL. Adaptations the DB engineer must apply:
| SRS (PostgreSQL) | MySQL 8.4 equivalent |
|---|---|
| Partial unique index `UNIQUE(table_id) WHERE status='ACTIVE'` | Replaced by the party model (D-05): STORED generated column `live_table_id = CASE WHEN status IN ('ACTIVE','CLOSING') THEN table_id END` + `UNIQUE(live_table_id, party_label)` (MySQL unique indexes allow many NULLs, so closed parties never clash) |
| Sequences for order numbers | Per-restaurant counter row locked with `SELECT … FOR UPDATE` (see D-14) |
| `SELECT … FOR UPDATE` table-row lock | Same in InnoDB. Isolation stays REPEATABLE READ; lock explicitly |
| "Orders are saved in PostgreSQL first" | Read as "saved in MySQL first" |
Other rules: InnoDB, `utf8mb4` / `utf8mb4_0900_ai_ci`, `DECIMAL(12,2)` for money,
`DATETIME(6)` stored in UTC, Flyway migrations.

Note: the SRS's partial index covers only `ACTIVE`. A party in `CLOSING` still
holds its label, so the uniqueness rule covers both statuses.

### D-04 "JWT authentication" vs anonymous customers (DECIDED: Keycloak JWT for staff only)
Keycloak issues JWTs for **staff and admins only**. Customers never register
(SRS §2.4), so they can't have Keycloak tokens.
- **Default:** customers get an **opaque customer-session token**: 256-bit random,
  stored **hashed** in the DB, sent as header `X-Customer-Session`, and also set as an
  `HttpOnly; Secure; SameSite=Lax` cookie. It's revocable, tied to one dining
  session, and needs no key management.
- Alternative: an app-signed short-lived JWT. It's harder to revoke when a session closes, so not recommended.

### D-20 SRS auth endpoints vs Keycloak (DEFAULT)
SRS §11 lists `/api/auth/login`, `logout`, `verify-email`, `forgot-password` and
`reset-password`. With Keycloak, these are **Keycloak's own flows** (hosted login
page, Authorization Code + PKCE, VERIFY_EMAIL and reset-credentials). The backend
must **not** proxy passwords (the password grant is deprecated in OAuth 2.1).
- **Default backend auth API:** `POST /api/auth/register` (creates the Keycloak user
  through the Admin API + Restaurant + owner membership), `GET /api/me`, and staff
  management endpoints. Everything else goes to Keycloak.
- Keycloak needs SMTP configured (dev: Mailpit in docker-compose).
- For backend-only testing, the **dev/test realm** enables direct-access grants on a
  test client only. It is never enabled in prod.

---

## B. Product ambiguities in the SRS

### D-05 Table sharing: parties (DECIDED, replaces SRS "one session per table")
One physical table has **one QR**, and it can host **several live parties** at once (3A, 3B, 3C).
Each party is one `DiningSession` with a `party_label` (A, B, C…).
- **First scan** at a table with no live party → party **A** is created automatically, no question asked.
- **Any later scan** while one or more parties are live → the app asks:
  *"Join an existing party"* (shows labels and member count only, e.g. "3A · 2 people") or
  *"Start a separate party"* → creates the next free label (3B).
- A device already in a live party (valid customer token) skips the question and resumes (refresh case).
- Labels: the lowest free letter among live parties. A label is reusable after its party is CLOSED/EXPIRED.
- Max live parties per table: `restaurant.max_parties_per_table` (default 4) → after that, `409 TABLE_FULL`.
- Each party has its own orders, bill and payment. The cashier sees the table as 3A / 3B / 3C.
- Party closes when the cashier records payment and closes it (staff action only, D-23).
- DB guarantee: `UNIQUE(live_table_id, party_label)` + `SELECT … FOR UPDATE` on the table row while
  choosing a label. Two simultaneous "first scans" → one gets A, the other gets the join/separate question.
- Privacy: customers in the same party see only **their own** orders. The party's combined bill is staff-only.
- Abuse: remote QR scans can create parties. Protections: cashier verification of every order,
  party cap, per-IP rate limit on party creation, and staff can close empty parties.

### D-06 QR URL contains the slug (DEFAULT)
The SRS URL is `/r/{slug}/t/{token}`, and RE-09 lets owners change the slug. Changing
the slug would break every printed QR.
- **Default:** the QR encodes `/t/{token}` only (the token identifies restaurant and
  table). The public menu URL `/restaurant/{slug}` stays separate. Old slugs go in
  `restaurant_slug_history` and redirect.

### D-07 Order state machine & cancellation (DECIDED)
Cancellation is a **staff action using the table/party number**. The customer tells staff and the
cashier finds the orders by table + party (e.g. "3B"). Customers have **no** cancel button in the app.
- `PENDING → ACCEPTED → PREPARING → READY → SERVED → COMPLETED`
- `PENDING → REJECTED` (cashier+, reason required)
- `PENDING|ACCEPTED|PREPARING → CANCELLED` (cashier+, reason required, audited).
  Cancel one order, or **all open orders of a party** in one action.
- READY/SERVED orders can't be cancelled (food is made). Handle those as a bill adjustment later (out of MVP).
- Forward skips allowed (e.g. ACCEPTED → SERVED). Never backwards.

### D-08 Tax & service charge (DECIDED)
- Two **separate** charges, each **10% by default**: service charge and tax.
- Each restaurant (OWNER/MANAGER) can **change the rate** and **turn each one on or off independently**
  (`service_charge_enabled`, `service_charge_rate`, `tax_enabled`, `tax_rate`, `tax_label`). A disabled
  charge does not appear on the quote, order, bill or receipt.
- Calculation (prices are tax-exclusive), each computed on the **subtotal**, independently:
  `service = enabled ? round(subtotal × sc_rate) : 0`, `tax = enabled ? round(subtotal × tax_rate) : 0`,
  `total = subtotal + service + tax`. HALF_UP, 2 dp, order level.
  (If tax must apply on top of the service charge, it's a one-line change in `PricingCalculator`.
  Raise it as a new decision before Phase 6.)
- Every enabled flag, rate and amount is **snapshotted on the order**. Changing settings never changes existing orders.
- Changing these settings is audited.

### D-09 Payment recording level (DEFAULT)
The SRS records payment per order (CA-12) but also describes a consolidated table bill (§5.6).
- **Default:** the `Payment` row is linked to the **dining session**, with an optional list of
  order IDs it covers. The bill summary is generated per session. No split payments in the MVP.

### D-10 Reviews by anonymous customers (DECIDED: after food is served or after payment)
- Who can review: the customer session that submitted the order, for each item on an order whose
  status is **SERVED or COMPLETED** (served = got the food; completed = paid).
  Never PENDING/ACCEPTED/PREPARING/READY/REJECTED/CANCELLED.
- **Default review window:** 7 days after the item became eligible. The token stays valid for
  reviews only after the party closes.
- Reviewer display name: optional free text (default "Guest").
- Publication: **Default** auto-publish, with report → moderation. Alternative: restaurant
  pre-approval. That alternative conflicts with "owners cannot silently delete negative
  reviews", so if chosen, the owner may only **hide pending a platform decision**.
- Editing: **Default** one edit within 48h of posting.

### D-11 Registration approval (SA-05) (DEFAULT)
**Default:** a global config flag `registration.requiresApproval=false`. When it's true, new
restaurants stay in `PENDING_APPROVAL` after email verification.

### D-12 Kitchen staff role (DEFAULT)
**Default:** included. It's cheap: read accepted orders and move PREPARING → READY only.

### D-13 Ordering is a separate subscription (DECIDED)
- Each restaurant has a **Menu subscription** (base: digital menu, QR, food management) and an optional
  **Ordering subscription** (add-on: cart, ordering, cashier dashboard, notifications, reviews).
  Each has its own plan, status (TRIAL/ACTIVE/EXPIRED/SUSPENDED), dates and history.
- Without an active Ordering subscription, a QR scan opens the **menu in browse-only mode**: no party
  question, no cart, no orders. All ordering, cashier and dining-session endpoints → `403 ORDERING_NOT_SUBSCRIBED`.
- **Menu-only restaurants have no reviews (DECIDED):** reviews need orders. The public menu hides rating/review
  sections, and review endpoints return `403 ORDERING_NOT_SUBSCRIBED`. Reviews collected while ordering was active
  stay stored and become visible again if ordering is re-subscribed (default: hidden while not subscribed).
- Limits enforced: `max_tables`, `max_food_items`, `max_staff`. New restaurants get a 30-day trial of both.
- If Ordering expires during service: live parties can finish (no new orders, staff can still manage
  existing orders and payments) and the restaurant is notified.

### D-14 Order number format (DEFAULT)
**Default:** human-friendly per-restaurant daily counter, `A-0427-015`
(restaurant prefix, MMDD, daily counter), plus an internal ULID/UUID primary key. The counter
comes from the locked row `restaurant_order_counter(restaurant_id, date, value)`.

### D-15 One user in several restaurants (DEFAULT)
**Default:** allowed. `RestaurantUser` membership is many-to-many. The active restaurant is
selected with the header `X-Restaurant-Id`, which is **validated against membership on every
request**. It's never trusted on its own (SRS §13.2).

### D-16 WebSocket scaling (DEFAULT)
The Spring STOMP simple broker is in-memory and single-instance.
- **Default MVP:** one backend instance. Behind a `NotificationPublisher` interface,
  fan out through **Redis pub/sub** so a second instance can be added later without changing
  callers. Orders never depend on delivery (SRS §6.5).

### D-17 File storage (DECIDED: pluggable LOCAL / S3 / AZURE_BLOB)
You choose the provider per environment by config. No code change is needed to switch.
- `StorageService` port with three adapters, selected by `app.storage.provider = LOCAL | S3 | AZURE_BLOB`
  (`@ConditionalOnProperty`):
  - **LOCAL:** files under `app.storage.local.root` (a Docker volume). Served by the backend at `/media/{key}`
    with long cache headers. Path-traversal-safe (keys are generated, never user input).
  - **S3:** AWS SDK v2 (also works with MinIO and other S3-compatible services).
  - **AZURE_BLOB:** Azure Storage Blob SDK (container per environment).
- Default for dev: LOCAL. Integration tests cover all three: LOCAL (temp dir), S3 (MinIO Testcontainer),
  Azure (Azurite Testcontainer).
- Keys are generated: `{restaurantPublicId}/{kind}/{ulid}.{ext}`. The DB stores the key + provider, never a full
  URL. Public URLs are built at read time (`app.storage.public-base-url` or CDN), so switching provider or CDN
  only needs a data migration, not a code change.
- Upload always goes through the backend (validate, re-encode, strip EXIF, make thumb/full sizes).
  Moderation views use short-lived signed URLs (S3 pre-signed / Azure SAS). LOCAL uses a signed, expiring `/media` link.
- Deleting is async (outbox event) so a failed delete never breaks the business transaction.

### D-18 Transactional outbox (DEFAULT)
**Default:** an `outbox_event` table written in the same transaction as the business
change. A `@Scheduled` relay polls with `SELECT … FOR UPDATE SKIP LOCKED` (MySQL 8+),
publishes, and marks rows sent. No Kafka in the MVP.

### D-19 Hosting (PENDING, before Phase 11)
AWS, Azure or a VPS? This doesn't block backend development; the Docker images are portable.

### D-21 Cart storage (DEFAULT)
**Default:** server-side carts (the SRS has Cart/CartItem entities and `/api/public/cart` APIs).
The frontend mirrors the cart in localStorage only to survive disconnects (§5.11).

### D-22 Tenant isolation mechanism (DEFAULT)
**Default:** every tenant table has `restaurant_id NOT NULL`. A Hibernate 6
`@TenantId` (discriminator) filter is fed by a `TenantContext`, which is set from the
validated membership (staff) or from the resolved QR/slug/customer-session (public).
ArchUnit and integration tests prove that no repository is called without a tenant.

### D-23 Order / session closing rules (DEFAULT)
- New orders are rejected when the dining session is `CLOSING`, `CLOSED` or `EXPIRED`.
- Closing a session with unpaid or non-terminal orders needs an explicit
  `force=true` + reason (manager+), recorded in the audit log.
- `EXPIRED` is set only by an explicit staff "start new session" action on an old
  session. **No automatic timeout in the MVP** (SRS §5.8).

### D-24 Opening hours & "today" (DEFAULT)
Each restaurant has an IANA timezone (default `Asia/Colombo`). "Today" in
analytics and order numbers uses restaurant-local time. All stored times are UTC.
Ordering outside opening hours is **rejected** unless `allow_orders_when_closed=true`.

---

## New questions raised by agents
<!-- Agents append here: ID, phase, question, options, their recommendation -->

- **Q-A01 (architect, Phase 0, 2026-11-28, audit trail of owner override, not a question):** The product owner has overridden the module-internal layering previously described in ADR-0001 (`api / application / domain / infrastructure` with per-module entities). The binding convention from 2026-11-28 is a traditional Spring layout per module (`controller / service / repository / dto / exception / config`) with a single JPA entity registry at `lk.qrmenu.shared.model`. Cross-module access is service-to-service only. See the revised **ADR-0001** (previous content preserved under "Previous decision") and the updated CLAUDE.md "Backend structure" + `docs/architecture.md` §2 / §2.1.1 / §2.2. No answer required; recorded here so the override has an audit trail.
