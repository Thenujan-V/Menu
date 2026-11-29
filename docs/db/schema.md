# QR Menu SaaS — Database Schema (Phase 0 Contract)

Status: Draft for human gate, Phase 0.
Owner: db-engineer.
Scope: full logical schema for every entity in SRS §8.1 plus the cross-cutting tables defined by the architect (`outbox_event`, `idempotency_key`, `audit_log`, `restaurant_slug_history`, `customer_session`, `restaurant_order_counter`).
Binding: this is the contract backend-engineer and qa-engineer code against. DDL is a sketch — Flyway migrations are produced per phase, forward-only, and `V{n}__{module}_{description}.sql`.

Companions: `docs/decisions.md` (authoritative), `docs/architecture.md`, `docs/requirements.md` §8, `docs/adr/*`.

Where this document seems to contradict `docs/decisions.md`, `decisions.md` wins — report the conflict.

---

## 1. Conventions

### 1.1 Engine & encoding
- MySQL **8.4 LTS**, **InnoDB** on every table, `ROW_FORMAT=DYNAMIC`.
- `DEFAULT CHARSET=utf8mb4`, `DEFAULT COLLATE=utf8mb4_0900_ai_ci` (D-03).
- One logical schema `qrmenu` (one DB, modular monolith). Flyway manages migrations.
- Forward-only Flyway migrations, named `V{n}__{module}_{description}.sql`. Never edit an applied file.

### 1.2 Primary keys & public identifiers
- Surrogate PK: `id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY`.
- Opaque public identifiers on externally referenced aggregates:
  - `public_id CHAR(26) NOT NULL UNIQUE` (**ULID**, Crockford-base32) on `restaurant`, `dining_session`, `customer_session` public view, `order`.
  - Alternative shape `BINARY(16)` for UUIDv7 is permitted where sort-by-time is useful (`outbox_event`, `audit_log`) — stored as binary to save space; application wraps with helpers.
- Internal rows use BIGINT PKs only. External URLs / JSON responses never leak sequential BIGINTs.

### 1.3 Types
- Money: `DECIMAL(12,2) NOT NULL` — never `DOUBLE`, never `FLOAT` (D-08, CLAUDE.md).
- Percent rates: `DECIMAL(5,2) NOT NULL` (0.00–100.00). Stored as percent, not fraction.
- Time: `DATETIME(6) NOT NULL` in UTC (D-24). Server session: `SET time_zone = '+00:00'`.
- Booleans: `TINYINT(1) NOT NULL` with explicit `DEFAULT 0` / `DEFAULT 1`.
- Enums: `VARCHAR(32)` with a `CHECK` (or no check if `@Enumerated(STRING)` enforces it). We prefer `VARCHAR` over native `ENUM` because MySQL `ENUM` changes require DDL — new values via migrations instead.
- JSON blobs (audit metadata, outbox payload): `JSON NOT NULL` where supported.
- Text: `VARCHAR(n)` sized per field (names ≤ 255; descriptions `TEXT`); plain text stored raw, encoded at render (D-10 notes).

### 1.4 Audit columns
Every mutable aggregate has:
```
created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6)
version    INT NOT NULL DEFAULT 0     -- @Version (JPA optimistic lock)
```
Append-only tables (`order_status_history`, `audit_log`, `outbox_event`, `notification`, `subscription_history`, `review_moderation_action`, `review_report`) carry only `created_at` and no `version`.

### 1.5 Tenant rule (D-22)
Every tenant-owned row has `restaurant_id BIGINT UNSIGNED NOT NULL` with a foreign key to `restaurant(id)` and an index starting with `restaurant_id`. Composite tenant indexes always lead with `(restaurant_id, …)`.

Hibernate 7 `@TenantId` discriminator binds that column to the request-scoped `TenantContext`. Every tenant-scoped query automatically includes `WHERE restaurant_id = ?`.

**Explicitly tenant-less tables** (whitelisted, documented, never rely on `@TenantId`):
- `app_user`, `subscription_plan`, `allergen` (global dictionary), `platform_config`, `outbox_event` (has nullable `restaurant_id` denormalised for filtering), `audit_log` (has nullable `restaurant_id`), `restaurant_slug_history` (joined to restaurant on resolve), `flyway_schema_history`.

### 1.6 Soft delete & archival
- Mutable catalog entities (`menu_category`, `food_item`, `food_variant`, `food_addon`, `allergen`) use `archived_at DATETIME(6) NULL` and are **never hard-deleted** if referenced by orders or reviews (SRS §7.8, §8.3).
- Status-driven entities (`restaurant`, `restaurant_user`, `restaurant_table`, `dining_session`, `subscription`) use a `status` column.
- Hard delete only on `cart_item`, pre-submit `cart`, and expired `idempotency_key` rows (sweeper).

### 1.7 Naming
- Tables: `snake_case` plural (`food_items`, `order_items`). Single-row-per-concept entities keep plural too for consistency.
- Columns: `snake_case`.
- Foreign keys: `fk_{table}_{column}`; unique keys: `uk_{table}_{columns}`; indexes: `ix_{table}_{columns}`.
- Flyway files: `V{n}__{module}_{what}.sql`.

### 1.8 Character data safety
- Store review text, descriptions, special instructions, etc. as **raw UTF-8**. HTML escaping happens at render time (D-10, RV-02).
- Emails `VARCHAR(255)` with `utf8mb4_0900_ai_ci` (case-insensitive compare).

---

## 2. Module map

Modules mirror `docs/architecture.md` §2. Each module owns the tables listed below. Cross-module FKs are allowed only where the architecture arrow exists; the DB enforces them.

| Module | Owns (tables) |
|---|---|
| `shared` | `outbox_event`, `idempotency_key`, `audit_log`, `platform_config` |
| `auth` | `app_user` |
| `tenant` | `restaurant_user` |
| `restaurant` | `restaurant`, `restaurant_slug_history`, `restaurant_opening_hour` |
| `menu` | `menu_category`, `food_item`, `food_variant`, `food_addon`, `food_item_image`, `allergen`, `food_item_allergen`, `food_item_ingredient` |
| `table` | `restaurant_table`, `table_qr_code` |
| `dining` | `dining_session`, `customer_session` |
| `cart` | `cart`, `cart_item`, `cart_item_addon` |
| `order` | `order`, `order_item`, `order_item_addon`, `order_status_history`, `restaurant_order_counter` |
| `payment` | `payment`, `payment_order` |
| `review` | `review`, `review_photo`, `review_report`, `review_moderation_action` |
| `notification` | `notification` |
| `subscription` | `subscription_plan`, `subscription`, `subscription_history` |
| `analytics` | (reads only; no owned tables in MVP — all aggregates computed in queries, D-24) |
| `platformadmin` | (writes to `audit_log`, reads broadly; no owned tables) |

Analytics in the MVP is query-only; if post-MVP introduces materialised aggregates, they will live in a new module-prefixed set (`analytics_*`) and be rebuildable from source-of-truth tables.

---

## 3. Cross-module ER overview

```mermaid
erDiagram
  app_user ||--o{ restaurant_user : "staff membership"
  restaurant ||--o{ restaurant_user : "has staff"
  restaurant ||--o{ restaurant_slug_history : "past slugs"
  restaurant ||--o{ restaurant_opening_hour : "hours"
  restaurant ||--o{ menu_category : ""
  restaurant ||--o{ food_item : ""
  restaurant ||--o{ restaurant_table : ""
  restaurant ||--o{ subscription : ""
  restaurant ||--o{ restaurant_order_counter : ""

  menu_category ||--o{ food_item : ""
  food_item ||--o{ food_variant : ""
  food_item ||--o{ food_addon : ""
  food_item ||--o{ food_item_image : ""
  food_item ||--o{ food_item_allergen : ""
  food_item ||--o{ food_item_ingredient : ""
  allergen ||--o{ food_item_allergen : ""

  restaurant_table ||--o{ table_qr_code : ""
  restaurant_table ||--o{ dining_session : ""
  dining_session ||--o{ customer_session : ""
  customer_session ||--|| cart : ""
  cart ||--o{ cart_item : ""
  cart_item ||--o{ cart_item_addon : ""

  dining_session ||--o{ order : ""
  customer_session ||--o{ order : "submitted by"
  order ||--o{ order_item : ""
  order_item ||--o{ order_item_addon : ""
  order ||--o{ order_status_history : ""
  order ||--o{ payment_order : ""
  payment ||--o{ payment_order : ""
  dining_session ||--o{ payment : ""

  order_item ||--o| review : "one per item"
  review ||--o{ review_photo : ""
  review ||--o{ review_report : ""
  review ||--o{ review_moderation_action : ""

  subscription_plan ||--o{ subscription : ""
  subscription ||--o{ subscription_history : ""

  restaurant ||--o{ audit_log : "tenant-scoped (nullable for platform)"
  restaurant ||--o{ outbox_event : "tenant-scoped (nullable for platform)"
  restaurant ||--o{ notification : ""
  restaurant ||--o{ idempotency_key : ""
```

Entities not drawn here (`platform_config`) are tenant-less.

---

## 4. `shared` module

### 4.1 `outbox_event` (D-18)
Purpose: a single row per domain event, written in the same transaction as the business change; relayed by a `@Scheduled` poller.

```sql
CREATE TABLE outbox_event (
  id              BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  public_id       BINARY(16)      NOT NULL,                 -- UUIDv7 for external correlation
  restaurant_id   BIGINT UNSIGNED NULL,                      -- tenant-less for platform events
  aggregate_type  VARCHAR(64)     NOT NULL,                  -- ORDER, DINING_SESSION, REVIEW, ...
  aggregate_id    BIGINT UNSIGNED NOT NULL,
  event_type      VARCHAR(80)     NOT NULL,                  -- ORDER_CREATED, ORDER_STATUS_CHANGED, ...
  payload         JSON            NOT NULL,
  status          VARCHAR(16)     NOT NULL DEFAULT 'NEW',    -- NEW | SENT | FAILED
  attempts        INT             NOT NULL DEFAULT 0,
  available_at    DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  sent_at         DATETIME(6)     NULL,
  last_error      VARCHAR(500)    NULL,
  created_at      DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  PRIMARY KEY (id),
  UNIQUE KEY uk_outbox_public_id (public_id),
  KEY ix_outbox_relay (status, available_at, id),           -- feeds the poller
  KEY ix_outbox_aggregate (aggregate_type, aggregate_id),
  CONSTRAINT fk_outbox_restaurant FOREIGN KEY (restaurant_id) REFERENCES restaurant(id)
) ENGINE=InnoDB ROW_FORMAT=DYNAMIC;
```

Why:
- `status NEW` + `available_at <= NOW` + `ORDER BY id` is the relay query (`FOR UPDATE SKIP LOCKED`, D-18). The index `(status, available_at, id)` matches it exactly, so idle rows don't scan.
- `restaurant_id` denormalised (though owned by `shared`) so analytics and tenant-scoped replays stay cheap. It's nullable because platform-level events exist.
- No `version` — append-only; status flips via dedicated UPDATE in the relay transaction.

### 4.2 `idempotency_key`
Purpose: deduplicate mutating public requests (`ORDER_SUBMIT`, `ORDER_ACCEPT`, `ORDER_STATUS`). Rule 3.

```sql
CREATE TABLE idempotency_key (
  id              BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  restaurant_id   BIGINT UNSIGNED NOT NULL,
  scope           VARCHAR(40)     NOT NULL,                  -- ORDER_SUBMIT, ORDER_ACCEPT, ...
  key_value       VARCHAR(128)    NOT NULL,                  -- client-supplied, printable
  request_hash    CHAR(64)        NOT NULL,                  -- SHA-256 of canonicalised body
  response_status SMALLINT        NULL,
  response_body   JSON            NULL,
  order_id        BIGINT UNSIGNED NULL,                      -- nullable until the order exists
  created_at      DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  expires_at      DATETIME(6)     NOT NULL,                  -- TTL 24h
  PRIMARY KEY (id),
  UNIQUE KEY uk_idem_scope_key (restaurant_id, scope, key_value),
  KEY ix_idem_expires (expires_at),
  CONSTRAINT fk_idem_restaurant FOREIGN KEY (restaurant_id) REFERENCES restaurant(id),
  CONSTRAINT fk_idem_order      FOREIGN KEY (order_id)      REFERENCES `order`(id)
) ENGINE=InnoDB ROW_FORMAT=DYNAMIC;
```

Why:
- `UNIQUE(restaurant_id, scope, key_value)` serialises duplicate submissions at the DB level, matching the `IdempotencyService.withKey` contract in architecture §3.8.
- Same key with a different `request_hash` → `409 IDEMPOTENCY_KEY_REUSED`; same hash → return stored response.
- `ix_idem_expires` drives the sweeper.

### 4.3 `audit_log` (rule 10, SA-12)
Purpose: append-only trail of sensitive actions.

```sql
CREATE TABLE audit_log (
  id            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  public_id     BINARY(16)      NOT NULL,                     -- UUIDv7
  actor_type    VARCHAR(24)     NOT NULL,                     -- PLATFORM_ADMIN, STAFF, SYSTEM, CUSTOMER
  actor_user_id BIGINT UNSIGNED NULL,                         -- app_user.id when applicable
  actor_label   VARCHAR(255)    NULL,                         -- denormalised email/name for later display
  restaurant_id BIGINT UNSIGNED NULL,                         -- null for platform-scope actions
  action        VARCHAR(80)     NOT NULL,                     -- MENU_PUBLISHED, ORDER_CANCELLED, ...
  target_type   VARCHAR(48)     NOT NULL,                     -- ORDER, REVIEW, RESTAURANT, ...
  target_id     BIGINT UNSIGNED NULL,
  metadata      JSON            NULL,                         -- before/after, reason, flags
  ip            VARBINARY(16)   NULL,                         -- IPv4/6 packed
  created_at    DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  PRIMARY KEY (id),
  UNIQUE KEY uk_audit_public_id (public_id),
  KEY ix_audit_restaurant_time (restaurant_id, created_at),
  KEY ix_audit_action_time (action, created_at),
  KEY ix_audit_target (target_type, target_id),
  CONSTRAINT fk_audit_restaurant FOREIGN KEY (restaurant_id) REFERENCES restaurant(id),
  CONSTRAINT fk_audit_user       FOREIGN KEY (actor_user_id) REFERENCES app_user(id)
) ENGINE=InnoDB ROW_FORMAT=DYNAMIC;
```

Why:
- No `version` and no `updated_at` — append-only; rule 10.
- Tenant-aware but nullable `restaurant_id` for platform actions (D-11, SA-12).
- Tokens, passwords and full customer-session IDs are never written here (CLAUDE.md rule 11).

### 4.4 `platform_config`
Purpose: typed key/value global switches (e.g. `registration.requiresApproval`, review auto-hide threshold).

```sql
CREATE TABLE platform_config (
  config_key    VARCHAR(100) NOT NULL,
  value_type    VARCHAR(16)  NOT NULL,       -- STRING, INT, BOOL, DECIMAL, JSON
  string_value  VARCHAR(500) NULL,
  int_value     BIGINT       NULL,
  bool_value    TINYINT(1)   NULL,
  decimal_value DECIMAL(18,6) NULL,
  json_value    JSON         NULL,
  description   VARCHAR(500) NOT NULL,
  updated_at    DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  version       INT          NOT NULL DEFAULT 0,
  PRIMARY KEY (config_key)
) ENGINE=InnoDB ROW_FORMAT=DYNAMIC;
```

Why:
- Typed columns + discriminator avoid parsing strings at read time. Writes audited through `audit_log`.

---

## 5. `auth` module

```mermaid
erDiagram
  app_user ||--o{ restaurant_user : ""
  app_user {
    bigint id PK
    binary keycloak_subject
    varchar email
    varchar display_name
    tinyint platform_admin
    varchar status
  }
```

### 5.1 `app_user`
Purpose: the local projection of a Keycloak user. We never store passwords (D-02).

```sql
CREATE TABLE app_user (
  id                BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  keycloak_subject  BINARY(16)      NOT NULL,                    -- Keycloak sub (UUID)
  email             VARCHAR(255)    NOT NULL,
  display_name      VARCHAR(120)    NOT NULL,
  phone             VARCHAR(32)     NULL,
  platform_admin    TINYINT(1)      NOT NULL DEFAULT 0,          -- mirrors realm role; refreshed on login
  status            VARCHAR(16)     NOT NULL DEFAULT 'ACTIVE',   -- ACTIVE | DISABLED
  last_login_at     DATETIME(6)     NULL,
  created_at        DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  updated_at        DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  version           INT             NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_app_user_subject (keycloak_subject),
  UNIQUE KEY uk_app_user_email   (email)
) ENGINE=InnoDB ROW_FORMAT=DYNAMIC;
```

Why:
- `keycloak_subject` is the only trusted identity claim (architecture §3.3). `UNIQUE` lets us look it up in O(log n) during JWT exchange.
- `email` denormalised so staff lists don't require a Keycloak round-trip (SA-02).
- `platform_admin` mirrors the realm role for fast gating; authoritative check is still the JWT role.
- `app_user` is tenant-less (whitelisted, §1.5).

---

## 6. `tenant` module

### 6.1 `restaurant_user` (D-15)
Purpose: many-to-many membership between `app_user` and `restaurant`, with role, status and invitation state.

```sql
CREATE TABLE restaurant_user (
  id              BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  restaurant_id   BIGINT UNSIGNED NOT NULL,
  user_id         BIGINT UNSIGNED NOT NULL,
  role            VARCHAR(16)     NOT NULL,                      -- OWNER | MANAGER | CASHIER | KITCHEN
  status          VARCHAR(16)     NOT NULL DEFAULT 'ACTIVE',     -- ACTIVE | DISABLED | INVITED
  invite_token_hash CHAR(64)      NULL,                          -- for pending invitations
  invited_by_user_id BIGINT UNSIGNED NULL,
  invited_at      DATETIME(6)     NULL,
  accepted_at     DATETIME(6)     NULL,
  created_at      DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  updated_at      DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  version         INT             NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_rest_user (restaurant_id, user_id),              -- one membership per (restaurant, user)
  KEY ix_rest_user_user (user_id),                               -- "my restaurants" lookup
  KEY ix_rest_user_rest_role (restaurant_id, role, status),      -- staff list filters
  CONSTRAINT fk_rest_user_restaurant FOREIGN KEY (restaurant_id) REFERENCES restaurant(id),
  CONSTRAINT fk_rest_user_user       FOREIGN KEY (user_id)       REFERENCES app_user(id),
  CONSTRAINT fk_rest_user_inviter    FOREIGN KEY (invited_by_user_id) REFERENCES app_user(id)
) ENGINE=InnoDB ROW_FORMAT=DYNAMIC;
```

Why:
- `UNIQUE(restaurant_id, user_id)` prevents duplicate memberships. A role change is an UPDATE, not an INSERT.
- Role lives here, not in Keycloak (D-15). One Keycloak user can be `OWNER` at restaurant A and `CASHIER` at restaurant B.
- Membership is the authority for `RestaurantMembershipFilter` (architecture §4.2); every staff request checks it.

Role & permission tables (`Role`, `Permission` from SRS §8.1) are **not** modelled as DB tables because roles are a fixed enum resolved in code (CLAUDE.md "RBAC" + architecture §5). This is deliberate: keeps the permission matrix in version-controlled code and tests, not in a mutable table.

---

## 7. `restaurant` module

```mermaid
erDiagram
  restaurant ||--o{ restaurant_slug_history : ""
  restaurant ||--o{ restaurant_opening_hour : ""
  restaurant {
    bigint id PK
    char26 public_id
    varchar slug
    varchar name
    varchar timezone
    decimal service_charge_rate
    tinyint service_charge_enabled
    decimal tax_rate
    tinyint tax_enabled
    varchar tax_label
    tinyint allow_orders_when_closed
    smallint max_parties_per_table
    varchar status
  }
```

### 7.1 `restaurants` (RE-01..RE-10, D-05, D-08, D-11, D-24)

Applied as `restaurants` (plural) across migrations V5 (lean shell), V7 (Phase 3 profile +
branding + charges + publication columns). The DDL sketch below is the **target** shape;
`V7__restaurant_profile_columns.sql` is the authoritative file. New in Phase 3:
`description, address, phone, email, currency (LKR), language (en), logo_storage_*,
cover_storage_*, service_charge_enabled/rate, tax_enabled/rate/label, max_parties_per_table (4),
ordering_enabled, allow_orders_when_closed, published, published_at`, plus CHECK constraints
on rates (0..100), provider enums, max-parties range (1..50) and `published → published_at`
consistency.


```sql
CREATE TABLE restaurant (
  id                        BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  public_id                 CHAR(26)        NOT NULL,                     -- ULID
  slug                      VARCHAR(64)     NOT NULL,                     -- current slug (D-06)
  name                      VARCHAR(160)    NOT NULL,
  description               TEXT            NULL,
  address                   VARCHAR(500)    NULL,
  phone                     VARCHAR(32)     NULL,
  email                     VARCHAR(255)    NULL,
  currency                  CHAR(3)         NOT NULL DEFAULT 'LKR',       -- ISO 4217 (RE-06)
  language                  VARCHAR(16)     NOT NULL DEFAULT 'en',        -- RE-07
  timezone                  VARCHAR(64)     NOT NULL DEFAULT 'Asia/Colombo', -- D-24, IANA
  logo_storage_key          VARCHAR(300)    NULL,                         -- (provider,key) handled via app config (D-17)
  logo_storage_provider     VARCHAR(16)     NULL,                         -- LOCAL | S3 | AZURE_BLOB
  cover_storage_key         VARCHAR(300)    NULL,
  cover_storage_provider    VARCHAR(16)     NULL,
  -- D-08: tax & service charge are independent, each switchable, snapshotted on every order
  service_charge_enabled    TINYINT(1)      NOT NULL DEFAULT 1,
  service_charge_rate       DECIMAL(5,2)    NOT NULL DEFAULT 10.00,       -- percent
  tax_enabled               TINYINT(1)      NOT NULL DEFAULT 1,
  tax_rate                  DECIMAL(5,2)    NOT NULL DEFAULT 10.00,
  tax_label                 VARCHAR(40)     NOT NULL DEFAULT 'VAT',
  -- D-05
  max_parties_per_table     SMALLINT UNSIGNED NOT NULL DEFAULT 4,
  -- D-24
  allow_orders_when_closed  TINYINT(1)      NOT NULL DEFAULT 0,
  -- RE-10 publication + lifecycle
  published                 TINYINT(1)      NOT NULL DEFAULT 0,
  status                    VARCHAR(24)     NOT NULL DEFAULT 'PENDING_EMAIL_VERIFICATION',
                                                                           -- PENDING_EMAIL_VERIFICATION
                                                                           --  | PENDING_APPROVAL (D-11)
                                                                           --  | ACTIVE
                                                                           --  | SUSPENDED
                                                                           --  | DEACTIVATED
  created_at                DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  updated_at                DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  version                   INT             NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_restaurant_public_id (public_id),
  UNIQUE KEY uk_restaurant_slug      (slug),
  KEY ix_restaurant_status           (status)
) ENGINE=InnoDB ROW_FORMAT=DYNAMIC;
```

Why:
- `UNIQUE(slug)` is the primary lookup for the public URL. Slug changes rotate the current slug into `restaurant_slug_history` (D-06).
- `max_parties_per_table` default 4 (D-05).
- Tax & service charge columns default to 10%, each independently enabled (D-08). Writes must be audited (architecture §3.9).
- Storage columns hold `(provider, key)`, never full URLs (D-17); the public URL is built at read time.
- `timezone` default `Asia/Colombo` (D-24). Opening hours and "today" use it.

### 7.2 `restaurant_slug_history` (D-06)
Purpose: redirects old printed-URL traffic to the current slug.

```sql
CREATE TABLE restaurant_slug_history (
  id             BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  restaurant_id  BIGINT UNSIGNED NOT NULL,
  slug           VARCHAR(64)     NOT NULL,
  retired_at     DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  PRIMARY KEY (id),
  UNIQUE KEY uk_rsh_slug (slug),                               -- old slug must not collide with another current slug
  KEY ix_rsh_restaurant (restaurant_id),
  CONSTRAINT fk_rsh_restaurant FOREIGN KEY (restaurant_id) REFERENCES restaurant(id)
) ENGINE=InnoDB ROW_FORMAT=DYNAMIC;
```

Why: `UNIQUE(slug)` across history lets the slug-resolution service try `restaurants.slug` then `restaurant_slug_history.slug` with no ambiguity (D-06).

Applied in `V9__restaurant_slug_history.sql`. The migration adds `created_at` alongside
`retired_at` for operational traceability and swaps the plain `ix_rsh_restaurant` for a
composite `(restaurant_id, retired_at)` to serve "what were this tenant's old slugs,
newest first?" cheaply.

### 7.3 `restaurant_opening_hours` (RE-05, D-24)
Purpose: open/close intervals per weekday in restaurant-local time. The app rejects orders outside hours unless `allow_orders_when_closed=true`.

Applied as `restaurant_opening_hours` (plural) in `V8__restaurant_opening_hours.sql`.
Columns extended vs. the original sketch: `crosses_midnight TINYINT(1) NOT NULL DEFAULT 0`
to make the "range crosses midnight" case explicit (AC5), and `version INT` for optimistic
locking on edits. `opens_at`/`closes_at` are `NOT NULL DEFAULT '00:00:00'` so `closed=1`
rows don't need NULL handling. `day_of_week` is constrained via CHECK to ISO 1..7. The
DDL sketch below keeps the original shape for reference; the migration file is the source
of truth.

```sql
CREATE TABLE restaurant_opening_hour (
  id            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  restaurant_id BIGINT UNSIGNED NOT NULL,
  day_of_week   TINYINT UNSIGNED NOT NULL,                       -- 1 (Mon) .. 7 (Sun), ISO
  opens_at      TIME            NOT NULL,                        -- local time
  closes_at     TIME            NOT NULL,                        -- local time; may be < opens_at for overnight ranges
  closed        TINYINT(1)      NOT NULL DEFAULT 0,              -- full-day closed
  created_at    DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  PRIMARY KEY (id),
  KEY ix_roh_restaurant (restaurant_id, day_of_week),
  CONSTRAINT fk_roh_restaurant FOREIGN KEY (restaurant_id) REFERENCES restaurant(id)
) ENGINE=InnoDB ROW_FORMAT=DYNAMIC;
```

Why: multiple intervals per day allowed (e.g. lunch + dinner) → no `UNIQUE(day_of_week)`; validation enforces non-overlap in app code.

---

## 8. `menu` module

```mermaid
erDiagram
  menu_category ||--o{ food_item : ""
  food_item ||--o{ food_variant : ""
  food_item ||--o{ food_addon : ""
  food_item ||--o{ food_item_image : ""
  food_item ||--o{ food_item_allergen : ""
  food_item ||--o{ food_item_ingredient : ""
  allergen ||--o{ food_item_allergen : ""
```

### 8.1 `menu_category` (ME-01..ME-04)

```sql
CREATE TABLE menu_category (
  id            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  restaurant_id BIGINT UNSIGNED NOT NULL,                        -- D-22
  name          VARCHAR(120)    NOT NULL,
  description   VARCHAR(500)    NULL,
  display_order INT             NOT NULL DEFAULT 0,              -- ME-04
  archived_at   DATETIME(6)     NULL,
  created_at    DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  updated_at    DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  version       INT             NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_cat_name (restaurant_id, name),                   -- per-tenant unique name
  KEY ix_cat_rest_order (restaurant_id, display_order, id),
  CONSTRAINT fk_cat_restaurant FOREIGN KEY (restaurant_id) REFERENCES restaurant(id)
) ENGINE=InnoDB ROW_FORMAT=DYNAMIC;
```

Why: `ix_cat_rest_order` serves the public menu's "list categories in order" query. `UNIQUE(restaurant_id, name)` keeps the admin UI honest. Soft-delete only — a category referenced by a food item is archived, not deleted (SRS §8.3).

### 8.2 `food_item` (ME-05..ME-19)

```sql
CREATE TABLE food_item (
  id                 BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  restaurant_id      BIGINT UNSIGNED NOT NULL,
  category_id        BIGINT UNSIGNED NOT NULL,
  name               VARCHAR(160)    NOT NULL,
  description        TEXT            NULL,
  base_price         DECIMAL(12,2)   NOT NULL,                   -- tax-exclusive (D-08)
  spice_level        VARCHAR(16)     NULL,                       -- enum-ish, nullable
  portion_size       VARCHAR(40)     NULL,
  preparation_minutes SMALLINT UNSIGNED NULL,                    -- ME-18
  available          TINYINT(1)      NOT NULL DEFAULT 1,         -- ME-15
  featured           TINYINT(1)      NOT NULL DEFAULT 0,         -- ME-16
  best_seller        TINYINT(1)      NOT NULL DEFAULT 0,         -- ME-17 (manual flag; analytics is separate)
  display_order      INT             NOT NULL DEFAULT 0,
  -- Rating aggregates (CLAUDE.md "Rating aggregates"): PUBLISHED reviews only; moderation adjusts both atomically
  rating_sum         INT             NOT NULL DEFAULT 0,
  rating_count       INT             NOT NULL DEFAULT 0,
  archived_at        DATETIME(6)     NULL,                        -- SRS §7.8, §8.3
  created_at         DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  updated_at         DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  version            INT             NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_fi_rest_name (restaurant_id, name),
  KEY ix_fi_rest_cat_order (restaurant_id, category_id, display_order, id),
  KEY ix_fi_rest_available (restaurant_id, available, archived_at),
  KEY ix_fi_rest_featured  (restaurant_id, featured, archived_at),
  CONSTRAINT fk_fi_restaurant FOREIGN KEY (restaurant_id) REFERENCES restaurant(id),
  CONSTRAINT fk_fi_category   FOREIGN KEY (category_id)   REFERENCES menu_category(id)
) ENGINE=InnoDB ROW_FORMAT=DYNAMIC;
```

Why:
- `rating_sum` + `rating_count` are updated with `UPDATE … SET rating_sum = rating_sum + ?, rating_count = rating_count + 1 …` (CLAUDE.md), which under REPEATABLE READ gives the correct count even on 20 concurrent reviews (RV-06, AC5 of 11).
- `archived_at` means SRS §7.8 is enforced: reviews and orders keep pointing at the item snapshot.
- `ix_fi_rest_cat_order` powers the public menu render; `ix_fi_rest_available` the admin availability dashboard.

### 8.3 `food_variant` (ME-13)

```sql
CREATE TABLE food_variant (
  id            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  restaurant_id BIGINT UNSIGNED NOT NULL,                        -- redundantly stored for tenant filter
  food_item_id  BIGINT UNSIGNED NOT NULL,
  name          VARCHAR(80)     NOT NULL,                        -- e.g. Small/Medium/Large
  price_delta   DECIMAL(12,2)   NOT NULL DEFAULT 0.00,           -- added to base_price
  display_order INT             NOT NULL DEFAULT 0,
  available     TINYINT(1)      NOT NULL DEFAULT 1,
  archived_at   DATETIME(6)     NULL,
  created_at    DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  updated_at    DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  version       INT             NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_fv_item_name (food_item_id, name),
  KEY ix_fv_restaurant (restaurant_id),
  KEY ix_fv_item_order (food_item_id, display_order, id),
  CONSTRAINT fk_fv_restaurant FOREIGN KEY (restaurant_id) REFERENCES restaurant(id),
  CONSTRAINT fk_fv_item       FOREIGN KEY (food_item_id)  REFERENCES food_item(id)
) ENGINE=InnoDB ROW_FORMAT=DYNAMIC;
```

Note on SRS §8.1 `AddonGroup`/`Addon`: the MVP collapses these into a flat `food_addon` per food item. Grouping is a presentation concern and can be added as `addon_group_id` later without data loss.

### 8.4 `food_addon` (ME-14)

```sql
CREATE TABLE food_addon (
  id            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  restaurant_id BIGINT UNSIGNED NOT NULL,
  food_item_id  BIGINT UNSIGNED NOT NULL,
  name          VARCHAR(80)     NOT NULL,                        -- e.g. Extra cheese
  price         DECIMAL(12,2)   NOT NULL DEFAULT 0.00,
  display_order INT             NOT NULL DEFAULT 0,
  available     TINYINT(1)      NOT NULL DEFAULT 1,
  archived_at   DATETIME(6)     NULL,
  created_at    DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  updated_at    DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  version       INT             NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_fa_item_name (food_item_id, name),
  KEY ix_fa_restaurant (restaurant_id),
  KEY ix_fa_item_order (food_item_id, display_order, id),
  CONSTRAINT fk_fa_restaurant FOREIGN KEY (restaurant_id) REFERENCES restaurant(id),
  CONSTRAINT fk_fa_item       FOREIGN KEY (food_item_id)  REFERENCES food_item(id)
) ENGINE=InnoDB ROW_FORMAT=DYNAMIC;
```

### 8.5 `food_item_image` (ME-08)

```sql
CREATE TABLE food_item_image (
  id               BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  restaurant_id    BIGINT UNSIGNED NOT NULL,
  food_item_id     BIGINT UNSIGNED NOT NULL,
  storage_provider VARCHAR(16)     NOT NULL,                     -- LOCAL | S3 | AZURE_BLOB (D-17)
  storage_key      VARCHAR(300)    NOT NULL,                     -- {publicId}/food/{ulid}.{ext}
  content_type     VARCHAR(40)     NOT NULL,
  width_px         INT UNSIGNED    NULL,
  height_px        INT UNSIGNED    NULL,
  bytes            INT UNSIGNED    NOT NULL,
  is_primary       TINYINT(1)      NOT NULL DEFAULT 0,
  display_order    INT             NOT NULL DEFAULT 0,
  created_at       DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  PRIMARY KEY (id),
  KEY ix_fii_item (food_item_id, display_order, id),
  KEY ix_fii_restaurant (restaurant_id),
  CONSTRAINT fk_fii_restaurant FOREIGN KEY (restaurant_id) REFERENCES restaurant(id),
  CONSTRAINT fk_fii_item       FOREIGN KEY (food_item_id)  REFERENCES food_item(id)
) ENGINE=InnoDB ROW_FORMAT=DYNAMIC;
```

Why: `storage_key` is the server-generated ULID path (D-17); public URLs built at read time, so swapping provider is a lazy migration.

### 8.6 `allergen` (global dictionary, tenant-less)

```sql
CREATE TABLE allergen (
  id          SMALLINT UNSIGNED NOT NULL AUTO_INCREMENT,
  code        VARCHAR(40)       NOT NULL,                        -- e.g. GLUTEN, PEANUT
  name        VARCHAR(80)       NOT NULL,
  description VARCHAR(255)      NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uk_allergen_code (code)
) ENGINE=InnoDB ROW_FORMAT=DYNAMIC;
```

Why: allergens are standardised across tenants (whitelisted tenant-less, §1.5). Restaurants cannot invent allergens; they pick from the dictionary.

### 8.7 `food_item_allergen` (ME-11) & `food_item_ingredient` (ME-10)

```sql
CREATE TABLE food_item_allergen (
  food_item_id  BIGINT UNSIGNED  NOT NULL,
  allergen_id   SMALLINT UNSIGNED NOT NULL,
  restaurant_id BIGINT UNSIGNED  NOT NULL,                       -- denormalised for tenant filter
  PRIMARY KEY (food_item_id, allergen_id),
  KEY ix_fia_restaurant (restaurant_id),
  CONSTRAINT fk_fia_item     FOREIGN KEY (food_item_id)  REFERENCES food_item(id),
  CONSTRAINT fk_fia_allergen FOREIGN KEY (allergen_id)   REFERENCES allergen(id),
  CONSTRAINT fk_fia_restaurant FOREIGN KEY (restaurant_id) REFERENCES restaurant(id)
) ENGINE=InnoDB ROW_FORMAT=DYNAMIC;

CREATE TABLE food_item_ingredient (
  id            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  restaurant_id BIGINT UNSIGNED NOT NULL,
  food_item_id  BIGINT UNSIGNED NOT NULL,
  name          VARCHAR(120)    NOT NULL,                        -- free text, per-restaurant
  display_order INT             NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_fii_item_name (food_item_id, name),
  KEY ix_fii_rest (restaurant_id),
  CONSTRAINT fk_fingr_item       FOREIGN KEY (food_item_id)  REFERENCES food_item(id),
  CONSTRAINT fk_fingr_restaurant FOREIGN KEY (restaurant_id) REFERENCES restaurant(id)
) ENGINE=InnoDB ROW_FORMAT=DYNAMIC;
```

Why: ingredients are free-text per food item (customer-facing display). Normalising them to a global dictionary wasn't requested and adds no MVP value.

---

## 9. `table` module

### 9.1 `restaurant_table` (QR-01..QR-03, D-05 locking target)

```sql
CREATE TABLE restaurant_table (
  id            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  restaurant_id BIGINT UNSIGNED NOT NULL,
  label         VARCHAR(40)     NOT NULL,                        -- "Table 05", "T-5"
  seats         SMALLINT UNSIGNED NULL,
  active        TINYINT(1)      NOT NULL DEFAULT 1,              -- QR-03
  created_at    DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  updated_at    DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  version       INT             NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_rt_label (restaurant_id, label),
  KEY ix_rt_restaurant (restaurant_id, active),
  CONSTRAINT fk_rt_restaurant FOREIGN KEY (restaurant_id) REFERENCES restaurant(id)
) ENGINE=InnoDB ROW_FORMAT=DYNAMIC;
```

Why:
- Row-locked with `SELECT … FOR UPDATE` during party allocation (D-05, architecture §8.2).
- `UNIQUE(restaurant_id, label)` prevents staff from duplicating human-visible labels.

### 9.2 `table_qr_code` (QR-04..QR-07, QR-08)

```sql
CREATE TABLE table_qr_code (
  id            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  restaurant_id BIGINT UNSIGNED NOT NULL,
  table_id      BIGINT UNSIGNED NOT NULL,
  token_hash    CHAR(64)        NOT NULL,                        -- SHA-256(token); token is ≥128-bit SecureRandom (rule 7)
  active        TINYINT(1)      NOT NULL DEFAULT 1,              -- regenerated QR → this row becomes 0
  issued_at     DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  revoked_at    DATETIME(6)     NULL,
  revoked_reason VARCHAR(80)    NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uk_qr_token_hash (token_hash),                       -- rule 7
  KEY ix_qr_table_active (table_id, active),
  KEY ix_qr_restaurant   (restaurant_id),
  CONSTRAINT fk_qr_restaurant FOREIGN KEY (restaurant_id) REFERENCES restaurant(id),
  CONSTRAINT fk_qr_table      FOREIGN KEY (table_id)      REFERENCES restaurant_table(id)
) ENGINE=InnoDB ROW_FORMAT=DYNAMIC;
```

Why:
- Token is stored **hashed**, never raw. The scan path hashes the scanned token and looks it up (rule 7).
- Multiple rows per table are kept (history) so old regenerated tokens can be rejected with a clear `410 QR_TOKEN_REVOKED` message (SRS §5.10, rule 7). The `active=1` row is the current one; old rows have `active=0` and `revoked_at`.
- `UNIQUE(token_hash)` across the whole table makes a hash collision a DB error — not a silent reuse (CLAUDE.md "QR tokens").

---

## 10. `dining` module

```mermaid
erDiagram
  restaurant_table ||--o{ dining_session : ""
  dining_session ||--o{ customer_session : ""
  dining_session {
    bigint id PK
    char26 public_id
    bigint restaurant_id
    bigint table_id
    char2 party_label
    varchar status
    bigint live_table_id "STORED generated"
  }
  customer_session {
    bigint id PK
    char26 public_id
    bigint dining_session_id
    char64 token_hash
    varchar status
  }
```

### 10.1 `dining_session` (D-03, D-05, D-23)
Purpose: one row = one live party at a table (3A, 3B, …). The architectural centerpiece for concurrency correctness.

```sql
CREATE TABLE dining_session (
  id             BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  public_id      CHAR(26)        NOT NULL,                       -- ULID; exposed to customers
  restaurant_id  BIGINT UNSIGNED NOT NULL,
  table_id       BIGINT UNSIGNED NOT NULL,
  party_label    CHAR(2)         NOT NULL,                       -- 'A', 'B', ... (D-05)
  status         VARCHAR(16)     NOT NULL,                       -- ACTIVE | CLOSING | CLOSED | EXPIRED
  opened_at      DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  closed_at      DATETIME(6)     NULL,
  closed_by_user_id BIGINT UNSIGNED NULL,
  close_reason   VARCHAR(255)    NULL,
  -- D-03/D-05 generated column: non-NULL only while the party is live
  live_table_id  BIGINT UNSIGNED GENERATED ALWAYS AS
                   (CASE WHEN status IN ('ACTIVE','CLOSING') THEN table_id ELSE NULL END) STORED,
  created_at     DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  updated_at     DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  version        INT             NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_ds_public_id (public_id),
  UNIQUE KEY uk_ds_live_table_label (live_table_id, party_label),  -- D-03/D-05 core constraint
  KEY ix_ds_restaurant_status (restaurant_id, status, opened_at),
  KEY ix_ds_table_status (table_id, status),
  CONSTRAINT fk_ds_restaurant FOREIGN KEY (restaurant_id) REFERENCES restaurant(id),
  CONSTRAINT fk_ds_table      FOREIGN KEY (table_id)      REFERENCES restaurant_table(id),
  CONSTRAINT fk_ds_closed_by  FOREIGN KEY (closed_by_user_id) REFERENCES app_user(id)
) ENGINE=InnoDB ROW_FORMAT=DYNAMIC;
```

Why (the critical bit):
- `live_table_id` is a **STORED** generated column equal to `table_id` only while status ∈ {ACTIVE, CLOSING}, else NULL.
- `UNIQUE(live_table_id, party_label)` therefore uniquely constrains party labels **only among live parties** at a table. MySQL unique indexes allow many NULLs, so CLOSED/EXPIRED rows never collide and labels can be reused (D-03 conversion of the SRS partial unique index).
- The row-lock on `restaurant_table` during allocation serialises label assignment; this UNIQUE is the final guarantee if two racing instances ever slipped the lock (architecture §8).
- `ix_ds_restaurant_status` powers the occupancy board (`GET /api/tables/occupancy`) and the cashier queue.

### 10.2 `customer_session` (D-04)
Purpose: one row per device, bound to one dining session. Token stored hashed only.

```sql
CREATE TABLE customer_session (
  id                BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  public_id         CHAR(26)        NOT NULL,                    -- ULID, safe to log
  restaurant_id     BIGINT UNSIGNED NOT NULL,
  dining_session_id BIGINT UNSIGNED NOT NULL,
  token_hash        CHAR(64)        NOT NULL,                    -- SHA-256(token) (D-04); raw token never stored
  user_agent        VARCHAR(255)    NULL,
  ip                VARBINARY(16)   NULL,
  display_name      VARCHAR(40)     NULL,                        -- optional, for reviews (D-10)
  status            VARCHAR(16)     NOT NULL DEFAULT 'ACTIVE',   -- ACTIVE | REVIEW_ONLY | REVOKED
  issued_at         DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  last_seen_at      DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  revoked_at        DATETIME(6)     NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uk_cs_public_id (public_id),
  UNIQUE KEY uk_cs_token_hash (token_hash),                       -- fast O(log n) auth lookup
  KEY ix_cs_dining (dining_session_id, status),
  KEY ix_cs_restaurant (restaurant_id, status),
  CONSTRAINT fk_cs_restaurant FOREIGN KEY (restaurant_id)     REFERENCES restaurant(id),
  CONSTRAINT fk_cs_dining     FOREIGN KEY (dining_session_id) REFERENCES dining_session(id)
) ENGINE=InnoDB ROW_FORMAT=DYNAMIC;
```

Why:
- Token is **one-way hashed** (D-04) — if the DB leaks, nobody can reuse the token.
- `UNIQUE(token_hash)` serves `CustomerSessionAuthenticationFilter`.
- `status=REVIEW_ONLY` is set when the party closes but the review window is still open (D-10).

---

## 11. `cart` module (D-21)

```sql
CREATE TABLE cart (
  id                 BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  restaurant_id      BIGINT UNSIGNED NOT NULL,
  customer_session_id BIGINT UNSIGNED NOT NULL,
  dining_session_id  BIGINT UNSIGNED NOT NULL,                   -- denormalised for cheap filters
  created_at         DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  updated_at         DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  version            INT             NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_cart_customer (customer_session_id),              -- one cart per customer session (SRS §5.5)
  KEY ix_cart_restaurant (restaurant_id),
  KEY ix_cart_dining (dining_session_id),
  CONSTRAINT fk_cart_restaurant FOREIGN KEY (restaurant_id)      REFERENCES restaurant(id),
  CONSTRAINT fk_cart_customer   FOREIGN KEY (customer_session_id) REFERENCES customer_session(id),
  CONSTRAINT fk_cart_dining     FOREIGN KEY (dining_session_id)  REFERENCES dining_session(id)
) ENGINE=InnoDB ROW_FORMAT=DYNAMIC;

CREATE TABLE cart_item (
  id            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  restaurant_id BIGINT UNSIGNED NOT NULL,
  cart_id       BIGINT UNSIGNED NOT NULL,
  food_item_id  BIGINT UNSIGNED NOT NULL,                        -- menu-live reference (not snapshot)
  variant_id    BIGINT UNSIGNED NULL,
  quantity      SMALLINT UNSIGNED NOT NULL,
  special_instructions VARCHAR(500) NULL,
  created_at    DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  updated_at    DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  version       INT             NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  KEY ix_ci_cart (cart_id),
  KEY ix_ci_restaurant (restaurant_id),
  CONSTRAINT fk_ci_restaurant FOREIGN KEY (restaurant_id) REFERENCES restaurant(id),
  CONSTRAINT fk_ci_cart       FOREIGN KEY (cart_id)       REFERENCES cart(id),
  CONSTRAINT fk_ci_food       FOREIGN KEY (food_item_id)  REFERENCES food_item(id),
  CONSTRAINT fk_ci_variant    FOREIGN KEY (variant_id)    REFERENCES food_variant(id)
) ENGINE=InnoDB ROW_FORMAT=DYNAMIC;

CREATE TABLE cart_item_addon (
  id           BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  restaurant_id BIGINT UNSIGNED NOT NULL,
  cart_item_id BIGINT UNSIGNED NOT NULL,
  addon_id     BIGINT UNSIGNED NOT NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uk_cia (cart_item_id, addon_id),
  KEY ix_cia_restaurant (restaurant_id),
  CONSTRAINT fk_cia_restaurant FOREIGN KEY (restaurant_id) REFERENCES restaurant(id),
  CONSTRAINT fk_cia_cart_item  FOREIGN KEY (cart_item_id)  REFERENCES cart_item(id),
  CONSTRAINT fk_cia_addon      FOREIGN KEY (addon_id)      REFERENCES food_addon(id)
) ENGINE=InnoDB ROW_FORMAT=DYNAMIC;
```

Why:
- `UNIQUE(customer_session_id)` on `cart` enforces "each device has its own cart" (SRS §5.5).
- Carts reference live `food_item`/`food_variant`/`food_addon` rows — prices on cart read are **quotes only**. Order submission re-reads prices inside its transaction (architecture §3.7). SRS §8.3 snapshotting lives in `order_item` / `order_item_addon`, not here.
- No `archived_at` — cart contents can be hard-deleted on clear or after order submission.

---

## 12. `order` module (D-07, D-08, D-14, SRS §8.3)

```mermaid
erDiagram
  dining_session ||--o{ order : ""
  customer_session ||--o{ order : ""
  order ||--o{ order_item : ""
  order_item ||--o{ order_item_addon : ""
  order ||--o{ order_status_history : ""
  restaurant_order_counter ||--|| order : "numbered via"
```

### 12.1 `order`
Purpose: order header with full snapshot (SRS §8.3), opaque public id and human order number.

```sql
CREATE TABLE `order` (
  id                    BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  public_id             CHAR(26)        NOT NULL,                -- ULID
  restaurant_id         BIGINT UNSIGNED NOT NULL,
  dining_session_id     BIGINT UNSIGNED NOT NULL,
  customer_session_id   BIGINT UNSIGNED NOT NULL,
  order_number          VARCHAR(16)     NOT NULL,                 -- 'A-MMDD-NNN' (D-14)
  business_date         DATE            NOT NULL,                 -- restaurant-local "today" (D-24)
  status                VARCHAR(16)     NOT NULL,                 -- PENDING | ACCEPTED | PREPARING | READY | SERVED | COMPLETED | REJECTED | CANCELLED (D-07)
  idempotency_key       VARCHAR(128)    NOT NULL,                 -- captured for traceability
  -- Pricing snapshots (D-08, SRS §8.3)
  subtotal              DECIMAL(12,2)   NOT NULL,
  service_charge_enabled TINYINT(1)     NOT NULL,
  service_charge_rate   DECIMAL(5,2)    NOT NULL,                 -- percent at time of order
  service_charge_amount DECIMAL(12,2)   NOT NULL,
  tax_enabled           TINYINT(1)      NOT NULL,
  tax_rate              DECIMAL(5,2)    NOT NULL,
  tax_label             VARCHAR(40)     NOT NULL,
  tax_amount            DECIMAL(12,2)   NOT NULL,
  total                 DECIMAL(12,2)   NOT NULL,
  currency              CHAR(3)         NOT NULL,                 -- snapshot of restaurant.currency
  -- lifecycle
  submitted_at          DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  accepted_at           DATETIME(6)     NULL,
  rejected_at           DATETIME(6)     NULL,
  rejected_reason       VARCHAR(255)    NULL,
  cancelled_at          DATETIME(6)     NULL,
  cancelled_reason      VARCHAR(255)    NULL,
  completed_at          DATETIME(6)     NULL,
  notes                 VARCHAR(500)    NULL,                     -- e.g. waiter request (OR-14), bill request (OR-15)
  created_at            DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  updated_at            DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  version               INT             NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_order_public_id   (public_id),
  UNIQUE KEY uk_order_number      (restaurant_id, order_number),  -- D-14
  UNIQUE KEY uk_order_idem        (customer_session_id, idempotency_key),  -- CLAUDE.md "Idempotent orders"
  KEY ix_order_rest_status_created (restaurant_id, status, created_at),    -- cashier queue
  KEY ix_order_rest_business_date  (restaurant_id, business_date, created_at), -- analytics
  KEY ix_order_dining              (dining_session_id, created_at),
  KEY ix_order_customer            (customer_session_id, created_at),
  KEY ix_order_rest_updated        (restaurant_id, updated_at),            -- WS reconnect replay (NT-07)
  CONSTRAINT fk_order_restaurant FOREIGN KEY (restaurant_id)      REFERENCES restaurant(id),
  CONSTRAINT fk_order_dining     FOREIGN KEY (dining_session_id)  REFERENCES dining_session(id),
  CONSTRAINT fk_order_customer   FOREIGN KEY (customer_session_id) REFERENCES customer_session(id)
) ENGINE=InnoDB ROW_FORMAT=DYNAMIC;
```

Why:
- `UNIQUE(customer_session_id, idempotency_key)` is the hard guarantee that double-submitting the same order can never create a duplicate (rule 3, OR-12, §6.1). Together with the `idempotency_key` row this gives belt-and-braces: even a bug that skips the service-layer check would fail at the DB.
- `UNIQUE(restaurant_id, order_number)` protects the human-visible counter (D-14).
- Every pricing field is snapshotted — "changing settings never changes existing orders" (D-08).
- `business_date` is restaurant-local (D-24), so analytics in `Asia/Colombo` is a simple group-by, not a timezone dance.
- `ix_order_rest_status_created` matches the cashier queue (CA-01: "oldest PENDING first").
- `ix_order_rest_updated` matches NT-07 reconnect replay (`updatedSince`).

### 12.2 `order_item` and `order_item_addon`
Purpose: full snapshot — never joined to live menu at read time (SRS §8.3).

```sql
CREATE TABLE order_item (
  id                     BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  restaurant_id          BIGINT UNSIGNED NOT NULL,
  order_id               BIGINT UNSIGNED NOT NULL,
  -- Snapshot columns (SRS §8.3)
  food_item_id           BIGINT UNSIGNED NULL,                    -- nullable so archive doesn't break history; name/price are the truth
  food_item_name         VARCHAR(160)    NOT NULL,
  variant_id             BIGINT UNSIGNED NULL,
  variant_name           VARCHAR(80)     NULL,
  unit_price             DECIMAL(12,2)   NOT NULL,                -- base + variant delta at the time
  quantity               SMALLINT UNSIGNED NOT NULL,
  special_instructions   VARCHAR(500)    NULL,
  line_subtotal          DECIMAL(12,2)   NOT NULL,                -- (unit_price + Σ addon prices) × quantity
  created_at             DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  PRIMARY KEY (id),
  KEY ix_oi_order (order_id),
  KEY ix_oi_restaurant (restaurant_id),
  KEY ix_oi_food (food_item_id),                                    -- for food-level review/popularity reads
  CONSTRAINT fk_oi_restaurant FOREIGN KEY (restaurant_id) REFERENCES restaurant(id),
  CONSTRAINT fk_oi_order      FOREIGN KEY (order_id)      REFERENCES `order`(id),
  CONSTRAINT fk_oi_food       FOREIGN KEY (food_item_id)  REFERENCES food_item(id),
  CONSTRAINT fk_oi_variant    FOREIGN KEY (variant_id)    REFERENCES food_variant(id)
) ENGINE=InnoDB ROW_FORMAT=DYNAMIC;

CREATE TABLE order_item_addon (
  id             BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  restaurant_id  BIGINT UNSIGNED NOT NULL,
  order_item_id  BIGINT UNSIGNED NOT NULL,
  addon_id       BIGINT UNSIGNED NULL,                            -- nullable so archive doesn't break history
  addon_name     VARCHAR(80)     NOT NULL,                        -- snapshot
  addon_price    DECIMAL(12,2)   NOT NULL,                        -- snapshot, per unit of the parent item
  created_at     DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  PRIMARY KEY (id),
  KEY ix_oia_order_item (order_item_id),
  KEY ix_oia_restaurant (restaurant_id),
  CONSTRAINT fk_oia_restaurant FOREIGN KEY (restaurant_id) REFERENCES restaurant(id),
  CONSTRAINT fk_oia_order_item FOREIGN KEY (order_item_id) REFERENCES order_item(id),
  CONSTRAINT fk_oia_addon      FOREIGN KEY (addon_id)      REFERENCES food_addon(id)
) ENGINE=InnoDB ROW_FORMAT=DYNAMIC;
```

Why:
- Snapshot name + price + quantity + line total means a receipt renders from `order_item` / `order_item_addon` alone (SRS §8.3). Archiving a food item never changes a historical order.
- `food_item_id` / `variant_id` / `addon_id` are **optional back-references** (nullable), kept for analytics ("most ordered items", AN-05) and review linkage. Setting them to NULL on hard-delete of a menu row would never happen (the FK stops it) — the enforcement is "don't hard-delete menu rows referenced by orders" (CLAUDE.md). Archive (soft delete) is always safe.

### 12.3 `order_status_history` (D-07, append-only)

```sql
CREATE TABLE order_status_history (
  id             BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  restaurant_id  BIGINT UNSIGNED NOT NULL,
  order_id       BIGINT UNSIGNED NOT NULL,
  from_status    VARCHAR(16)     NULL,                            -- NULL on initial insert (PENDING)
  to_status      VARCHAR(16)     NOT NULL,
  reason         VARCHAR(255)    NULL,                            -- required for REJECTED/CANCELLED (D-07)
  actor_type     VARCHAR(16)     NOT NULL,                        -- SYSTEM | CUSTOMER | STAFF
  actor_user_id  BIGINT UNSIGNED NULL,
  created_at     DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  PRIMARY KEY (id),
  KEY ix_osh_order (order_id, created_at),
  KEY ix_osh_restaurant (restaurant_id, created_at),
  CONSTRAINT fk_osh_restaurant FOREIGN KEY (restaurant_id) REFERENCES restaurant(id),
  CONSTRAINT fk_osh_order      FOREIGN KEY (order_id)      REFERENCES `order`(id),
  CONSTRAINT fk_osh_actor      FOREIGN KEY (actor_user_id) REFERENCES app_user(id)
) ENGINE=InnoDB ROW_FORMAT=DYNAMIC;
```

Why: one row per successful transition (CLAUDE.md non-negotiable 6). Append-only, no `version`. Audit-log is separate because it covers more than orders.

### 12.4 `restaurant_order_counter` (D-14)
Purpose: per-restaurant daily counter for the human order number `A-MMDD-NNN`.

```sql
CREATE TABLE restaurant_order_counter (
  restaurant_id  BIGINT UNSIGNED NOT NULL,
  business_date  DATE            NOT NULL,                        -- restaurant-local day
  last_value     INT UNSIGNED    NOT NULL DEFAULT 0,
  updated_at     DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  PRIMARY KEY (restaurant_id, business_date),
  CONSTRAINT fk_roc_restaurant FOREIGN KEY (restaurant_id) REFERENCES restaurant(id)
) ENGINE=InnoDB ROW_FORMAT=DYNAMIC;
```

Why:
- Composite PK is the row-lock target. Inside the order submit transaction:
  ```
  SELECT last_value FROM restaurant_order_counter
    WHERE restaurant_id = ? AND business_date = ?
    FOR UPDATE;
  INSERT ON DUPLICATE KEY UPDATE last_value = last_value + 1;
  ```
  Backend-engineer should use `INSERT ... ON DUPLICATE KEY UPDATE last_value = last_value + 1` (or upsert-then-select) to also create the row on day roll-over. The lock scope is one counter row per restaurant per day — no cross-tenant contention (D-14).
- No `version` — single hot column, locked explicitly.

---

## 13. `payment` module (D-09)

```sql
CREATE TABLE payment (
  id                 BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  public_id          CHAR(26)        NOT NULL,
  restaurant_id      BIGINT UNSIGNED NOT NULL,
  dining_session_id  BIGINT UNSIGNED NOT NULL,                    -- D-09: payment linked to session
  method             VARCHAR(16)     NOT NULL,                    -- CASH | CARD | OTHER
  amount             DECIMAL(12,2)   NOT NULL,
  currency           CHAR(3)         NOT NULL,
  reference          VARCHAR(80)     NULL,                        -- external reference (e.g. card slip)
  recorded_by_user_id BIGINT UNSIGNED NOT NULL,                   -- CASHIER+ required (CA-12)
  recorded_at        DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  version            INT             NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_payment_public_id (public_id),
  KEY ix_payment_session (dining_session_id, recorded_at),
  KEY ix_payment_restaurant (restaurant_id, recorded_at),
  CONSTRAINT fk_payment_restaurant FOREIGN KEY (restaurant_id)      REFERENCES restaurant(id),
  CONSTRAINT fk_payment_session    FOREIGN KEY (dining_session_id)  REFERENCES dining_session(id),
  CONSTRAINT fk_payment_user       FOREIGN KEY (recorded_by_user_id) REFERENCES app_user(id)
) ENGINE=InnoDB ROW_FORMAT=DYNAMIC;

CREATE TABLE payment_order (
  payment_id    BIGINT UNSIGNED NOT NULL,
  order_id      BIGINT UNSIGNED NOT NULL,
  restaurant_id BIGINT UNSIGNED NOT NULL,
  PRIMARY KEY (payment_id, order_id),
  KEY ix_po_order (order_id),
  KEY ix_po_restaurant (restaurant_id),
  CONSTRAINT fk_po_payment    FOREIGN KEY (payment_id) REFERENCES payment(id),
  CONSTRAINT fk_po_order      FOREIGN KEY (order_id)   REFERENCES `order`(id),
  CONSTRAINT fk_po_restaurant FOREIGN KEY (restaurant_id) REFERENCES restaurant(id)
) ENGINE=InnoDB ROW_FORMAT=DYNAMIC;
```

Why:
- `payment.dining_session_id` matches D-09: a payment covers a session (= a party), with the optional join table listing specific orders. A bill summary (CA-13) joins `payment_order` → `order_item` → totals.
- No split payments in the MVP → no additional per-split columns.
- Recording a payment is audited (CA-12, architecture §3.9).

---

## 14. `review` module (D-10, RV-01..RV-13)

```mermaid
erDiagram
  order_item ||--o| review : "one per item"
  review ||--o{ review_photo : ""
  review ||--o{ review_report : ""
  review ||--o{ review_moderation_action : ""
```

### 14.1 `review`

```sql
CREATE TABLE review (
  id                  BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  public_id           CHAR(26)        NOT NULL,
  restaurant_id       BIGINT UNSIGNED NOT NULL,
  food_item_id        BIGINT UNSIGNED NOT NULL,                   -- never NULL; stays valid even if archived (§7.8)
  order_id            BIGINT UNSIGNED NOT NULL,
  order_item_id       BIGINT UNSIGNED NOT NULL,                   -- the eligibility anchor
  customer_session_id BIGINT UNSIGNED NOT NULL,
  rating              TINYINT UNSIGNED NOT NULL,                  -- 1..5 (RV-01)
  body                VARCHAR(1000)   NULL,                       -- 0..1000 chars raw text (RV-02)
  display_name        VARCHAR(40)     NOT NULL DEFAULT 'Guest',   -- D-10
  status              VARCHAR(16)     NOT NULL DEFAULT 'PUBLISHED',
                                                                    -- PUBLISHED | HIDDEN_REPORTED | REMOVED
  edited_at           DATETIME(6)     NULL,                       -- one edit within 48h (D-10)
  created_at          DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  updated_at          DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  version             INT             NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_review_public_id (public_id),
  UNIQUE KEY uk_review_order_item (order_item_id),                 -- CLAUDE.md "One review per order item" (RV-05)
  KEY ix_review_food_status_created (food_item_id, status, created_at),  -- public listings (RV-08/09)
  KEY ix_review_restaurant_status (restaurant_id, status, created_at),
  KEY ix_review_customer (customer_session_id),
  CONSTRAINT fk_review_restaurant FOREIGN KEY (restaurant_id)      REFERENCES restaurant(id),
  CONSTRAINT fk_review_food       FOREIGN KEY (food_item_id)       REFERENCES food_item(id),
  CONSTRAINT fk_review_order      FOREIGN KEY (order_id)           REFERENCES `order`(id),
  CONSTRAINT fk_review_order_item FOREIGN KEY (order_item_id)      REFERENCES order_item(id),
  CONSTRAINT fk_review_customer   FOREIGN KEY (customer_session_id) REFERENCES customer_session(id)
) ENGINE=InnoDB ROW_FORMAT=DYNAMIC;
```

Why:
- `UNIQUE(order_item_id)` — hard enforcement of "one verified review per eligible order item" (RV-05, §7.3). A race on 10 parallel reviews → 9 fail with `409 REVIEW_ALREADY_EXISTS`.
- `ix_review_food_status_created` powers `GET /api/public/food-items/{id}/reviews?sort=…`.
- Rating aggregates live on `food_item` and are updated **atomically** in the same transaction that flips `status`, so removal via moderation decrements correctly (RV-06, §7.9).

### 14.2 `review_photo` (RV-03)

```sql
CREATE TABLE review_photo (
  id               BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  restaurant_id    BIGINT UNSIGNED NOT NULL,
  review_id        BIGINT UNSIGNED NOT NULL,
  storage_provider VARCHAR(16)     NOT NULL,
  storage_key      VARCHAR(300)    NOT NULL,
  content_type     VARCHAR(40)     NOT NULL,
  bytes            INT UNSIGNED    NOT NULL,
  status           VARCHAR(16)     NOT NULL DEFAULT 'PUBLISHED',  -- PUBLISHED | REMOVED
  removed_at       DATETIME(6)     NULL,
  removed_by_user_id BIGINT UNSIGNED NULL,
  created_at       DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  PRIMARY KEY (id),
  KEY ix_rp_review (review_id),
  KEY ix_rp_restaurant (restaurant_id),
  CONSTRAINT fk_rp_restaurant FOREIGN KEY (restaurant_id)     REFERENCES restaurant(id),
  CONSTRAINT fk_rp_review     FOREIGN KEY (review_id)         REFERENCES review(id),
  CONSTRAINT fk_rp_remover    FOREIGN KEY (removed_by_user_id) REFERENCES app_user(id)
) ENGINE=InnoDB ROW_FORMAT=DYNAMIC;
```

Why: moderation can remove a single photo without removing the whole review (feature 11).

### 14.3 `review_report` (RV-12, append-only)

```sql
CREATE TABLE review_report (
  id                  BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  restaurant_id       BIGINT UNSIGNED NOT NULL,
  review_id           BIGINT UNSIGNED NOT NULL,
  reporter_type       VARCHAR(16)     NOT NULL,                   -- CUSTOMER | STAFF | PLATFORM_ADMIN
  reporter_user_id    BIGINT UNSIGNED NULL,
  reporter_session_id BIGINT UNSIGNED NULL,                        -- customer_session.id when reporter_type=CUSTOMER
  reason              VARCHAR(40)     NOT NULL,                   -- enum: SPAM | OFFENSIVE | FAKE | OTHER
  text                VARCHAR(500)    NULL,
  created_at          DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  PRIMARY KEY (id),
  KEY ix_rr_review (review_id, created_at),
  KEY ix_rr_restaurant (restaurant_id, created_at),
  CONSTRAINT fk_rr_restaurant FOREIGN KEY (restaurant_id)      REFERENCES restaurant(id),
  CONSTRAINT fk_rr_review     FOREIGN KEY (review_id)          REFERENCES review(id),
  CONSTRAINT fk_rr_user       FOREIGN KEY (reporter_user_id)   REFERENCES app_user(id),
  CONSTRAINT fk_rr_session    FOREIGN KEY (reporter_session_id) REFERENCES customer_session(id)
) ENGINE=InnoDB ROW_FORMAT=DYNAMIC;
```

Why: reports are append-only; auto-hide threshold (default 3) is computed from COUNT. Rate limit enforced in the service layer.

### 14.4 `review_moderation_action` (RV-13, append-only)

```sql
CREATE TABLE review_moderation_action (
  id            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  restaurant_id BIGINT UNSIGNED NOT NULL,
  review_id     BIGINT UNSIGNED NOT NULL,
  actor_user_id BIGINT UNSIGNED NOT NULL,                         -- platform admin
  action        VARCHAR(32)     NOT NULL,                         -- KEEP | REMOVE_REVIEW | REMOVE_PHOTO
  photo_id      BIGINT UNSIGNED NULL,                             -- set when action=REMOVE_PHOTO
  reason        VARCHAR(255)    NOT NULL,
  created_at    DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  PRIMARY KEY (id),
  KEY ix_rma_review (review_id, created_at),
  KEY ix_rma_restaurant (restaurant_id, created_at),
  CONSTRAINT fk_rma_restaurant FOREIGN KEY (restaurant_id) REFERENCES restaurant(id),
  CONSTRAINT fk_rma_review     FOREIGN KEY (review_id)     REFERENCES review(id),
  CONSTRAINT fk_rma_actor      FOREIGN KEY (actor_user_id) REFERENCES app_user(id),
  CONSTRAINT fk_rma_photo      FOREIGN KEY (photo_id)      REFERENCES review_photo(id)
) ENGINE=InnoDB ROW_FORMAT=DYNAMIC;
```

Why: full moderation history is append-only, audited. `audit_log` also records the action (double-write is deliberate — one is domain history, the other is the platform audit trail with uniform filters).

---

## 15. `notification` module (NT-01..NT-07)

```sql
CREATE TABLE notification (
  id              BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  restaurant_id   BIGINT UNSIGNED NOT NULL,
  recipient_type  VARCHAR(24)     NOT NULL,                       -- STAFF_ROLE | CUSTOMER_SESSION | DINING_SESSION
  recipient_role  VARCHAR(16)     NULL,                           -- for STAFF_ROLE: CASHIER | KITCHEN | MANAGER | OWNER | ALL_STAFF
  recipient_customer_session_id BIGINT UNSIGNED NULL,
  recipient_dining_session_id   BIGINT UNSIGNED NULL,
  kind            VARCHAR(40)     NOT NULL,                       -- ORDER_CREATED | ORDER_STATUS_CHANGED | REVIEW_REPORTED | ...
  payload         JSON            NOT NULL,                       -- body shown to UI
  related_order_id BIGINT UNSIGNED NULL,
  read_at         DATETIME(6)     NULL,                           -- set per-recipient reads (simplified for MVP)
  created_at      DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  PRIMARY KEY (id),
  KEY ix_notif_rest_recipient (restaurant_id, recipient_type, recipient_role, created_at),
  KEY ix_notif_customer       (recipient_customer_session_id, created_at),
  KEY ix_notif_dining         (recipient_dining_session_id, created_at),
  KEY ix_notif_rest_created   (restaurant_id, created_at),        -- NT-07 "since" replay
  CONSTRAINT fk_notif_restaurant FOREIGN KEY (restaurant_id) REFERENCES restaurant(id),
  CONSTRAINT fk_notif_customer   FOREIGN KEY (recipient_customer_session_id) REFERENCES customer_session(id),
  CONSTRAINT fk_notif_dining     FOREIGN KEY (recipient_dining_session_id)   REFERENCES dining_session(id),
  CONSTRAINT fk_notif_order      FOREIGN KEY (related_order_id)              REFERENCES `order`(id)
) ENGINE=InnoDB ROW_FORMAT=DYNAMIC;
```

Why:
- Append-only (NT-06). `read_at` is a concession for the simple MVP "mark read" case (NT per `/api/notifications/{id}/read`).
- `ix_notif_rest_created` covers the NT-07 "replay since T" endpoint used on WebSocket reconnect (architecture §3.5, §7.4).

Note: `WebSocket session registry` (the architecture mentions optional `notification_subscription`) is **not** persisted. STOMP sessions are in-memory + Redis pub/sub only; crossing instances uses the pub/sub channel, not a DB table. If audited WS sessions become necessary post-MVP, a new `notification_subscription` table can be added without migration pain.

---

## 16. `subscription` module (D-13, SA-06, SA-07, §12)

```mermaid
erDiagram
  subscription_plan ||--o{ subscription : ""
  subscription ||--o{ subscription_history : ""
  subscription_plan {
    bigint id PK
    varchar product
    varchar name
    decimal price_monthly
    decimal price_annual
    int trial_days
    int max_tables
    int max_food_items
    int max_staff
  }
  subscription {
    bigint id PK
    bigint restaurant_id
    varchar product
    bigint plan_id
    varchar status
    datetime starts_at
    datetime ends_at
  }
```

### 16.1 `subscription_plan` (tenant-less)

```sql
CREATE TABLE subscription_plan (
  id              BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  product         VARCHAR(16)     NOT NULL,                       -- MENU | ORDERING (D-13)
  name            VARCHAR(80)     NOT NULL,                       -- Starter / Professional / Enterprise (§12)
  description     VARCHAR(500)    NULL,
  price_monthly   DECIMAL(12,2)   NOT NULL,                       -- LKR
  price_annual    DECIMAL(12,2)   NOT NULL,
  trial_days      INT UNSIGNED    NOT NULL DEFAULT 30,
  max_tables      INT UNSIGNED    NULL,                           -- NULL = unlimited
  max_food_items  INT UNSIGNED    NULL,
  max_staff       INT UNSIGNED    NULL,
  features        JSON            NOT NULL,                       -- flags: ordering_enabled, reviews_enabled, custom_branding
  active          TINYINT(1)      NOT NULL DEFAULT 1,
  created_at      DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  updated_at      DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  version         INT             NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_plan_product_name (product, name),
  KEY ix_plan_product_active (product, active)
) ENGINE=InnoDB ROW_FORMAT=DYNAMIC;
```

Why: plans are shared across restaurants; `product` discriminator keeps MENU and ORDERING in one table (D-13). `features` is JSON because the feature list is expected to grow without migrations.

### 16.2 `subscription` (D-13)

```sql
CREATE TABLE subscription (
  id             BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  restaurant_id  BIGINT UNSIGNED NOT NULL,
  product        VARCHAR(16)     NOT NULL,                        -- MENU | ORDERING (D-13)
  plan_id        BIGINT UNSIGNED NOT NULL,
  status         VARCHAR(16)     NOT NULL,                        -- TRIAL | ACTIVE | EXPIRED | SUSPENDED
  starts_at      DATETIME(6)     NOT NULL,
  ends_at        DATETIME(6)     NULL,                            -- NULL = open-ended
  trial_ends_at  DATETIME(6)     NULL,
  created_at     DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  updated_at     DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  version        INT             NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_sub_current (restaurant_id, product),             -- CLAUDE.md "Subscriptions": one current row per (restaurant, product)
  KEY ix_sub_rest_product_status (restaurant_id, product, status), -- "active ORDERING subscription for restaurant X"
  KEY ix_sub_expiry (ends_at),                                     -- daily expiry job
  CONSTRAINT fk_sub_restaurant FOREIGN KEY (restaurant_id) REFERENCES restaurant(id),
  CONSTRAINT fk_sub_plan       FOREIGN KEY (plan_id)       REFERENCES subscription_plan(id)
) ENGINE=InnoDB ROW_FORMAT=DYNAMIC;
```

Why:
- `UNIQUE(restaurant_id, product)` is the direct DB expression of "at most one current subscription per product per restaurant" (D-13, feature 13). Transitions (plan change, upgrade) UPDATE the row and INSERT a history row.
- `ix_sub_rest_product_status` is the hot-path index for `SubscriptionQueryService.hasActiveOrdering` (architecture §3.11) — hit on every guarded endpoint.
- `ix_sub_expiry` drives the daily expiry job.

### 16.3 `subscription_history` (append-only)

```sql
CREATE TABLE subscription_history (
  id              BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  restaurant_id   BIGINT UNSIGNED NOT NULL,
  subscription_id BIGINT UNSIGNED NOT NULL,
  product         VARCHAR(16)     NOT NULL,
  plan_id         BIGINT UNSIGNED NOT NULL,
  from_status     VARCHAR(16)     NULL,
  to_status       VARCHAR(16)     NOT NULL,
  starts_at       DATETIME(6)     NOT NULL,
  ends_at         DATETIME(6)     NULL,
  changed_by_user_id BIGINT UNSIGNED NULL,
  change_reason   VARCHAR(255)    NULL,
  created_at      DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  PRIMARY KEY (id),
  KEY ix_subh_restaurant (restaurant_id, created_at),
  KEY ix_subh_subscription (subscription_id, created_at),
  CONSTRAINT fk_subh_restaurant   FOREIGN KEY (restaurant_id)   REFERENCES restaurant(id),
  CONSTRAINT fk_subh_subscription FOREIGN KEY (subscription_id) REFERENCES subscription(id),
  CONSTRAINT fk_subh_plan         FOREIGN KEY (plan_id)         REFERENCES subscription_plan(id),
  CONSTRAINT fk_subh_actor        FOREIGN KEY (changed_by_user_id) REFERENCES app_user(id)
) ENGINE=InnoDB ROW_FORMAT=DYNAMIC;
```

---

## 17. `analytics` module

No tables in the MVP. The analytics endpoints (AN-01..AN-09) are satisfied by queries over `order`, `order_item`, `review`, `food_item`, `restaurant`. The two indexes that back them are already present:
- `ix_order_rest_business_date` on `order` → today/period aggregates in restaurant-local time (AN-01, AN-02, AN-09).
- `ix_review_food_status_created` on `review` → RV-08/09, AN-06/07.

Materialised aggregate tables (if post-MVP) must be rebuildable from these source-of-truth tables.

---

## 18. `platformadmin` module

No tables in the MVP. Platform admins operate across tenants, read broadly, and write only to `audit_log`, `platform_config`, `subscription` and `subscription_plan` — all owned by other modules. The `app_user.platform_admin` flag + Keycloak realm role are the identity signal.

SRS §8.1's `Role` and `Permission` are **not** modelled as DB tables: see §6 above.

---

## 19. Index plan (hot queries → indexes)

| Query (where used) | Access path | Index |
|---|---|---|
| Public menu by slug | `restaurant WHERE slug = ?` | `uk_restaurant_slug` |
| Public menu by past slug | `restaurant_slug_history WHERE slug = ?` | `uk_rsh_slug` |
| Public menu food list | `food_item WHERE restaurant_id = ? AND category_id = ? AND archived_at IS NULL ORDER BY display_order` | `ix_fi_rest_cat_order` |
| QR scan resolve | `table_qr_code WHERE token_hash = ?` | `uk_qr_token_hash` |
| Party label scan at a table | `dining_session WHERE table_id = ? AND status IN ('ACTIVE','CLOSING')` | `ix_ds_table_status` |
| Live party uniqueness check | insert into `dining_session` | `uk_ds_live_table_label` |
| Customer-session auth | `customer_session WHERE token_hash = ?` | `uk_cs_token_hash` |
| Cashier pending queue | `order WHERE restaurant_id = ? AND status = 'PENDING' ORDER BY created_at` | `ix_order_rest_status_created` |
| Order lookup by human number | `order WHERE restaurant_id = ? AND order_number = ?` | `uk_order_number` |
| Order idempotency | `order WHERE customer_session_id = ? AND idempotency_key = ?` | `uk_order_idem` |
| Reconnect replay (NT-07) | `order WHERE restaurant_id = ? AND updated_at > ?` | `ix_order_rest_updated` |
| Dining session orders (CA-11) | `order WHERE dining_session_id = ? ORDER BY created_at` | `ix_order_dining` |
| Reviews for a food item | `review WHERE food_item_id = ? AND status = 'PUBLISHED' ORDER BY created_at` | `ix_review_food_status_created` |
| Idempotency re-check | `idempotency_key WHERE restaurant_id = ? AND scope = ? AND key_value = ?` | `uk_idem_scope_key` |
| Outbox relay poll | `outbox_event WHERE status = 'NEW' AND available_at <= NOW() ORDER BY id LIMIT n FOR UPDATE SKIP LOCKED` | `ix_outbox_relay` |
| Active ORDERING subscription | `subscription WHERE restaurant_id = ? AND product = 'ORDERING' AND status IN ('TRIAL','ACTIVE')` | `ix_sub_rest_product_status` (and `uk_sub_current` on insert) |
| Platform audit filter | `audit_log WHERE restaurant_id = ? AND created_at BETWEEN ? AND ?` | `ix_audit_restaurant_time` |
| Today's analytics (AN-01/02) | `order WHERE restaurant_id = ? AND business_date = ?` | `ix_order_rest_business_date` |
| Notification replay (NT-07) | `notification WHERE restaurant_id = ? AND created_at > ?` | `ix_notif_rest_created` |
| Order counter lock (D-14) | `restaurant_order_counter WHERE restaurant_id = ? AND business_date = ?` | PK |

Every tenant-scoped index starts with `restaurant_id`; Hibernate's auto-appended `restaurant_id = ?` predicate benefits from this on every query.

---

## 20. Locking & isolation

Default transaction isolation: **REPEATABLE READ** (InnoDB default). We rely on explicit row locks for serialisation, not on tightening isolation.

### 20.1 Explicit locks
| Operation | Lock | Why |
|---|---|---|
| Party create/join | `SELECT id FROM restaurant_table WHERE id = ? FOR UPDATE` (architecture §8.2) | Serialises label allocation at a table across instances. The `uk_ds_live_table_label` UNIQUE is the DB-level safety net. |
| Order numbering (D-14) | `SELECT last_value FROM restaurant_order_counter WHERE restaurant_id = ? AND business_date = ? FOR UPDATE` | Monotonic daily counter per restaurant. Lock scope is one row per restaurant per day. |
| Rating aggregate update | `UPDATE food_item SET rating_sum = rating_sum + ?, rating_count = rating_count + 1 WHERE id = ?` (row lock on `food_item`) | Atomic, no explicit `FOR UPDATE` needed since the UPDATE itself is atomic under REPEATABLE READ. 20 concurrent reviews on one food item converge correctly. |
| Order state transition | `UPDATE \`order\` SET status = :new, version = version + 1 WHERE id = ? AND version = :expected` (optimistic lock) | Rejects stale updates from two cashiers (CA-04 AC2). On a conflict, re-read and either succeed or return `409`. |
| Idempotency guard | `INSERT INTO idempotency_key ...` with `UNIQUE(restaurant_id, scope, key_value)` | One INSERT wins the race, the loser reads back. |
| Outbox relay | `SELECT ... FROM outbox_event WHERE status = 'NEW' ... FOR UPDATE SKIP LOCKED LIMIT n` | Multiple relay workers never pick the same row; crashed workers release locks on timeout (D-18). |

### 20.2 Isolation notes
- `FOR SHARE` is used on `dining_session` / `customer_session` reads during order submission to prevent a closing transaction from commiting mid-submit (architecture §7.2).
- No table-level locks are ever taken. No `LOCK TABLES`. No MySQL `GET_LOCK`.
- No Redis locks are used as authority (D-16). Redis is cache/pubsub/rate-limit only.

---

## 21. Hand-off notes for backend-engineer

(Reflects what the backend needs to encode. Not Java code; just field/behaviour hints.)

1. **Entities that need `@Version`** (optimistic lock):
   `restaurant`, `restaurant_user`, `menu_category`, `food_item`, `food_variant`, `food_addon`,
   `restaurant_table`, `dining_session`, `cart`, `cart_item`, `order`, `payment`, `review`,
   `subscription`, `subscription_plan`, `app_user`, `platform_config`.
2. **Entities with `@TenantId` discriminator**: every table with `restaurant_id NOT NULL` (see §1.5 for the whitelist of tenant-less tables).
3. **Opaque public IDs**: `restaurant.public_id`, `dining_session.public_id`, `customer_session.public_id`,
   `order.public_id`, `payment.public_id`, `review.public_id`, `audit_log.public_id`, `outbox_event.public_id`.
   Always generate before INSERT; never auto-derive from the BIGINT.
4. **Snapshot everything on order submit**: `order.subtotal`, `order.service_*`, `order.tax_*`, `order.total`,
   `order.currency`; `order_item.food_item_name`, `variant_name`, `unit_price`, `line_subtotal`;
   `order_item_addon.addon_name`, `addon_price`. No JOIN to `food_item` at receipt render.
5. **Idempotent order submit**:
   - Service layer: use `IdempotencyService.withKey(ORDER_SUBMIT, header, requestHash, …)`.
   - DB: the `UNIQUE(customer_session_id, idempotency_key)` on `order` is the backstop. On duplicate-key, re-read and return the existing row.
6. **Order number allocation**: inside the order submit transaction, `SELECT … FOR UPDATE` the `restaurant_order_counter` row (creating it on day roll-over with `INSERT ON DUPLICATE KEY UPDATE last_value = last_value + 1`). Format `A-MMDD-NNN` where `A` is the first char of the restaurant's short code (TBD by restaurant module) or a platform-wide letter per D-14's "restaurant prefix" — backend to confirm with product.
7. **Party allocation**: see §20.1 — row-lock `restaurant_table`, compute lowest free label, INSERT `dining_session` with `party_label`. On `uk_ds_live_table_label` violation, re-read and retry once; a second failure returns `503 PARTY_LABEL_RACE`.
8. **Rating aggregates**: update `food_item.rating_sum` and `rating_count` in the same transaction as any `review.status` flip (PUBLISHED↔REMOVED, edit-rating). Use `SET rating_sum = rating_sum ± :delta, rating_count = rating_count ± 1`. Excluded reviews (REMOVED, HIDDEN_REPORTED) must not contribute.
9. **Customer token**: hash with SHA-256 before storing; raw token leaves the server exactly once in the response that issues it (header + `Set-Cookie`). Lookup path: hash the inbound token, `uk_cs_token_hash` lookup.
10. **QR token**: same hashing rule; `uk_qr_token_hash`. Regenerate = INSERT new row (active=1) + UPDATE old (active=0, revoked_at). Scanning an old token → `410 QR_TOKEN_REVOKED`.
11. **Audit on**: menu publish/unpublish, tax/service config change (D-08), subscription change, moderation decision, force-close session (D-23), order cancel/reject (reason required, D-07), QR regenerate, platform admin actions, suspension.
12. **Soft delete only** on menu rows — set `archived_at`, never DELETE. Enforced by convention; the FK from `order_item` would prevent accidental deletes.
13. **Outbox writes** in the same transaction as the business change. The `@Scheduled` relay is the only writer of `status='SENT'`.
14. **Order `WHERE status = :expected AND version = :v` conditional updates** for state transitions — the state machine rejects backward moves and the `@Version` rejects stale reads (D-07, CA-04).
15. **Timezones**: compute `order.business_date` in the restaurant's IANA zone from `submitted_at`; never derive it in the client (D-24).

---

## 22. Traceability to decisions

| D-xx | Where honoured |
|---|---|
| D-01 Spring Boot 4.1 | N/A (DB only) |
| D-02 Keycloak 18.0.2 | §5 `app_user.keycloak_subject` |
| D-03 MySQL mapping | §1, §10.1 generated column + unique index |
| D-04 Opaque customer token | §10.2 `customer_session.token_hash` |
| D-05 Party model | §7.1 `max_parties_per_table`, §9.1, §10.1, §20.1 |
| D-06 Slug history | §7.2 |
| D-07 Order state machine | §12.1 status, §12.3 history, §20.1 optimistic lock |
| D-08 Tax & service independent | §7.1, §12.1 snapshot columns |
| D-09 Payment per session | §13 `payment.dining_session_id` + `payment_order` |
| D-10 Review eligibility | §14.1 `uk_review_order_item`, `status`, `edited_at` |
| D-11 Registration approval | §7.1 `status=PENDING_APPROVAL` |
| D-12 Kitchen role | §6.1 `role` enum |
| D-13 Ordering subscription gating | §16 `subscription(product, status)`, `uk_sub_current`, `ix_sub_rest_product_status` |
| D-14 Order number counter | §12.4 `restaurant_order_counter` + §12.1 `order_number`, `business_date` |
| D-15 User in several restaurants | §6.1 `restaurant_user` M:N |
| D-16 WebSocket fan-out via Redis | No DB table (intentional); §15 notes |
| D-17 Pluggable storage | §7.1, §8.5, §14.2 `storage_provider` + `storage_key` |
| D-18 Transactional outbox | §4.1 `outbox_event` + `ix_outbox_relay` |
| D-20 Auth endpoints vs Keycloak | §5 `app_user` is a projection |
| D-21 Server-side cart | §11 |
| D-22 Tenant isolation via @TenantId | §1.5, every tenant table has `restaurant_id` |
| D-23 Session closing rules | §10.1 `status`, `closed_by_user_id`, `close_reason` |
| D-24 Timezone and opening hours | §7.1 `timezone`, §7.3 `restaurant_opening_hour`, §12.1 `business_date` |

---

## 23. New questions

None raised in this pass. Every entity in SRS §8.1 and every cross-cutting table from the architecture is covered. `AddonGroup` is deliberately merged into `food_addon` (grouping is UI-only in the MVP) — raised here as a note, not as a blocking question.

---

## 24. Phase 2 migration notes (reconciliation with V4–V6)

The Phase 0 draft above (§5, §6.1, §7.1) sketched `app_user`, `restaurant_user`, `restaurant` in the singular, with `keycloak_subject BINARY(16)`, `display_name`, and a richer column set. Phase 2 (feature 02-auth-tenancy, migrations V4–V6) deliberately lands a **minimal, plural-named** shape that is binding going forward. Where this section and the earlier sketch disagree, **this section wins**.

### 24.1 Name reconciliation
| Phase 0 draft name | Phase 2 binding name (V4–V6) | Notes |
|---|---|---|
| `app_user` | `users` | CLAUDE.md §Conventions and schema.md §1.7 both require snake_case plural. "users" is reserved-word-safe in MySQL (not reserved). |
| `restaurant` | `restaurants` | Same reason. All later FKs reference `restaurants(id)`. |
| `restaurant_user` | `restaurant_users` | Same reason. |

### 24.2 Column reconciliation on `users` (V4)
| Draft | Binding (V4) | Why |
|---|---|---|
| `keycloak_subject BINARY(16)` | `keycloak_sub VARCHAR(64) NOT NULL UNIQUE` | Feature spec names it `keycloak_sub`. Keycloak `sub` is a 36-char UUID string; VARCHAR keeps joins readable in dumps and avoids a packing helper. UNIQUE enables O(log n) JWT→user lookup (hit on every authenticated request). |
| `display_name VARCHAR(120) NOT NULL` | `name VARCHAR(160) NULL` | Feature spec uses `name`. Nullable because Keycloak may create a user before first/last name is captured (invite flow). |
| `platform_admin TINYINT(1)` | *(deferred)* | PLATFORM_ADMIN is a Keycloak **realm role** (D-02, feature 02). Reading it from the JWT per request is authoritative; mirroring it in the DB is a Phase 13 optimisation, not a Phase 2 need. |
| `phone`, `last_login_at` | *(deferred)* | Not required by AC1–AC9. Added when a feature needs them. |
| `version INT` | `version BIGINT` | Task spec — harmless widening; fits JPA Long. |
| `status` ACTIVE\|DISABLED | *(unchanged)* | Backed by a `CHECK` constraint. Mirrors Keycloak `enabled`. |

### 24.3 Column reconciliation on `restaurants` (V5)
Phase 2 ships only the columns needed for registration + tenant scoping + status gating. The rest of §7.1 (currency, language, logo/cover storage, tax/service-charge, max_parties_per_table, allow_orders_when_closed, published, description, address, phone, email) is scheduled for **Phase 3 (feature 03-restaurant-profile)**, which will add them with sensible defaults in a single ALTER TABLE migration. Backend-engineer: do not map those columns on the Phase-2 `Restaurant` entity.

Status enum in V5 is `PENDING_VERIFICATION | PENDING_APPROVAL | ACTIVE | SUSPENDED` (per feature 02 §Data + D-11). `PENDING_EMAIL_VERIFICATION` from the draft is renamed to the shorter `PENDING_VERIFICATION`. `DEACTIVATED` from the draft is omitted until the platform-admin phase actually needs it (a CHECK-constraint widening migration will add it when wired up).

### 24.4 Column reconciliation on `restaurant_users` (V6)
- Role enum unchanged: `OWNER | MANAGER | CASHIER | KITCHEN` (D-12).
- Status enum is Phase-2 minimal: `ACTIVE | INACTIVE`. `INVITED` (and the invite_token_hash / invited_at / accepted_at columns in the draft) is **deferred** to the Phase 3+ staff-invite flow (AU-06). The owner membership created by AU-01 goes straight to ACTIVE after the Keycloak user is created.
- Indexes: `UNIQUE(restaurant_id, user_id)` for membership uniqueness, `(user_id)` for `GET /api/me`, `(restaurant_id, status)` for the staff list filter. No `(restaurant_id, role, status)` index yet — role filtering happens in-memory over a bounded staff list; revisit if staff count per restaurant grows beyond a few hundred.

### 24.5 Open items visible to later phases
- When Phase 3 lands the richer `restaurants` columns, it must preserve the current CHECK constraint names or drop/recreate them explicitly. The Phase-3 migration owner is the db-engineer.
- When Phase 3 adds the invite flow, extend `restaurant_users.status` CHECK to include `INVITED` and add the `invite_token_hash`, `invited_by_user_id`, `invited_at`, `accepted_at` columns from §6.1.
- `audit_log.actor_user_id` (V1) currently has no FK to `users(id)` — V1 was written before `users` existed. Adding the FK is safe to do in a Phase 3 migration; left for later to keep Phase 2 strictly additive.
