# Phase 3 DB hand-off — Restaurant profile & branding

Owner: db-engineer. Audience: backend-engineer (entity mapping) and qa-engineer (test fixtures).
Reference: `docs/features/03-restaurant-profile.md`, `docs/db/schema.md` §7, decisions D-05, D-06, D-08, D-17, D-24.

## 1. Migrations added

| File | Change |
|---|---|
| `V7__restaurant_profile_columns.sql` | `ALTER TABLE restaurants ADD COLUMN …` for description, address, phone, email, currency, language, logo/cover (provider + key), service charge + tax (enabled/rate/label), max_parties_per_table, ordering_enabled, allow_orders_when_closed, published, published_at. Adds CHECK constraints on rate bounds, provider enum, max-parties range, provider/key pair consistency, and `published → published_at`. Adds `ix_restaurants_published`. |
| `V8__restaurant_opening_hours.sql` | New table `restaurant_opening_hours` — per-weekday intervals, multiple ranges per day, `crosses_midnight` flag, `closed` flag, `version` for optimistic locking, FK + composite index `(restaurant_id, day_of_week)`. |
| `V9__restaurant_slug_history.sql` | New table `restaurant_slug_history` — old slug → restaurant mapping for RE-09 redirects (D-06). `UNIQUE(slug)` across history + `(restaurant_id, retired_at)` index, FK to `restaurants(id)`. |

All InnoDB, `utf8mb4_0900_ai_ci`, `DATETIME(6)` UTC, DECIMAL(5,2) for rates, DECIMAL(12,2) elsewhere for money (none in this slice).

## 2. Columns added to `restaurants`

| Column | Type | Default | Notes |
|---|---|---|---|
| description | TEXT NULL | — | Long-form profile (RE-01). |
| address | VARCHAR(500) NULL | — | Free text (RE-01). |
| phone | VARCHAR(32) NULL | — | RE-06. |
| email | VARCHAR(255) NULL | — | RE-06. |
| currency | CHAR(3) NOT NULL | `LKR` | ISO 4217. Snapshotted on every order (D-08). |
| language | VARCHAR(16) NOT NULL | `en` | Single UI language (RE-07). |
| logo_storage_provider | VARCHAR(16) NULL | — | `LOCAL \| S3 \| AZURE_BLOB` (D-17). CHECK-constrained. |
| logo_storage_key | VARCHAR(300) NULL | — | Server-generated key (D-17). Pair with provider enforced by CHECK. |
| cover_storage_provider / cover_storage_key | same shape as logo | — | — |
| service_charge_enabled | TINYINT(1) NOT NULL | 1 | D-08. |
| service_charge_rate | DECIMAL(5,2) NOT NULL | `10.00` | Percent, 0..100 (CHECK). |
| tax_enabled | TINYINT(1) NOT NULL | 1 | D-08. |
| tax_rate | DECIMAL(5,2) NOT NULL | `10.00` | Percent, 0..100 (CHECK). |
| tax_label | VARCHAR(40) NOT NULL | `Tax` | Shown on receipts. |
| max_parties_per_table | SMALLINT UNSIGNED NOT NULL | `4` | D-05. CHECK 1..50. |
| ordering_enabled | TINYINT(1) NOT NULL | 1 | Soft kill-switch for ordering independent of subscription. |
| allow_orders_when_closed | TINYINT(1) NOT NULL | 0 | D-24. |
| published | TINYINT(1) NOT NULL | 0 | RE-10. |
| published_at | DATETIME(6) NULL | — | Required when `published=1` (CHECK). |

New index: `ix_restaurants_published (published, published_at)`.

## 3. New tables

### 3.1 `restaurant_opening_hours`

- PK `id BIGINT UNSIGNED`.
- `restaurant_id BIGINT UNSIGNED NOT NULL` + FK to `restaurants(id)`.
- `day_of_week TINYINT UNSIGNED NOT NULL` (ISO 1..7, CHECK).
- `opens_at`, `closes_at` `TIME NOT NULL DEFAULT '00:00:00'`.
- `crosses_midnight TINYINT(1) NOT NULL DEFAULT 0` — AC5: cross-midnight ranges must be explicit.
- `closed TINYINT(1) NOT NULL DEFAULT 0` — whole-day closed.
- `created_at`, `updated_at`, `version INT NOT NULL DEFAULT 0`.
- Index `(restaurant_id, day_of_week)`.
- **No DB UNIQUE on day_of_week** — multiple intervals per day are allowed.
- **No DB non-overlap check** — MySQL 8.4 has no range type; non-overlap is a service-layer invariant.

### 3.2 `restaurant_slug_history`

- PK `id`, `restaurant_id` NOT NULL + FK, `slug VARCHAR(64) NOT NULL`, `retired_at`, `created_at`.
- `UNIQUE(slug)` — a slug (new or old) is unique across the entire platform. Attempting to reuse a historical slug fails at the DB with duplicate-key, so AC3 is DB-backed.
- Index `(restaurant_id, retired_at)` for "list this tenant's past slugs".
- Append-only; no `updated_at`, no `version`.

## 4. ACs this enables

- **AC1 (RE-02)** – `version` columns everywhere (restaurants, opening hours) → backend uses `@Version` optimistic lock; audit_log (Phase 2) captures who/what.
- **AC2 (RE-03/04)** – logo/cover storage columns + CHECK on provider; storage service decides async delete on replace.
- **AC3 (RE-09)** – `UNIQUE(slug)` on `restaurants` + `UNIQUE(slug)` on `restaurant_slug_history` combine so a duplicate or historical slug both fail at the DB with a distinguishable row.
- **AC4 (RE-10)** – `published` + `published_at` gate the public menu; CHECK enforces the consistent pair.
- **AC5 (RE-05)** – `restaurant_opening_hours` supports multiple intervals/day, closed days, cross-midnight explicit flag.
- **AC7 (RE-08)** – `service_charge_*` and `tax_*` are independently switchable with bounded rates; existing orders snapshot on their own rows (existing `order` schema §12.1) and are untouched.
- **AC6 (tenant isolation)** – every new row has `restaurant_id NOT NULL` + FK + `(restaurant_id, …)` index (D-22).

## 5. Backend hand-off (entities and locking hints)

Owner for entities: backend-engineer. Entities live in `lk.qrmenu.shared.model` (CLAUDE.md single entity registry).

### 5.1 `Restaurant` (extend existing)

Add the following fields (names mirror columns). Use `@Enumerated(STRING)` for `StorageProvider` where mapped. All rate fields are `BigDecimal`, never `double` (CLAUDE.md). Keep the existing `@Version` field — Phase 3 **does not change the PK or version semantics**, it only adds columns.

Suggested JPA type mapping:
- `currency` → `String` (ISO code) or a `CurrencyCode` value object.
- `language` → `String` (BCP-47-ish; "en" default).
- `logoStorageProvider` / `coverStorageProvider` → `enum StorageProvider { LOCAL, S3, AZURE_BLOB }` (nullable).
- `serviceChargeEnabled`, `taxEnabled`, `orderingEnabled`, `allowOrdersWhenClosed`, `published` → `boolean`.
- `serviceChargeRate`, `taxRate` → `BigDecimal` (scale 2).
- `maxPartiesPerTable` → `short` or `int` (persist via SMALLINT).
- `publishedAt` → `Instant` (UTC).

Writes to any of these columns must go through the owner/manager-guarded service method and write an `audit_log` row (D-08 note + feature AC1). The pricing snapshot responsibility for existing orders lives in the `order` module, not here — do **not** retroactively edit `order.*rate`/`*amount` on restaurant edits.

### 5.2 `RestaurantOpeningHour` (new entity)

- Fields: `id`, `restaurantId` (tenant discriminator via `@TenantId`, D-22), `dayOfWeek` (`java.time.DayOfWeek`), `opensAt` (`LocalTime`), `closesAt` (`LocalTime`), `crossesMidnight` (`boolean`), `closed` (`boolean`), `version`, `createdAt`, `updatedAt`.
- Repository: `findAllByRestaurantId(...)` ordered by `(dayOfWeek, opensAt)`.
- **Non-overlap is a service-layer invariant.** Load the current set in the update transaction, validate the candidate set, then replace (delete all + insert new) under the `restaurants` row's `@Version` to serialise concurrent edits. No `SELECT ... FOR UPDATE` needed because `@Version` on the parent aggregate prevents lost updates.

### 5.3 `RestaurantSlugHistory` (new entity)

- Read-model mostly. Fields: `id`, `restaurantId`, `slug`, `retiredAt`, `createdAt`.
- Append on slug change in the **same transaction** that updates `restaurants.slug`. Catch `DataIntegrityViolationException` on the `UNIQUE(slug)` and map to `409 SLUG_TAKEN` / `422 SLUG_RESERVED`.
- Resolver: `restaurantRepository.findBySlug(s)` first; on empty, `slugHistoryRepository.findBySlug(s)` then load the referenced restaurant. Return a `301` style redirect DTO at the controller.

### 5.4 Locking hints

- Restaurant profile edits: `@Version` on `Restaurant` alone — no table lock, no advisory lock.
- Slug rename: single transaction `UPDATE restaurants SET slug=? WHERE id=? AND version=?` + `INSERT restaurant_slug_history`. Both UNIQUE constraints enforce safety under concurrent renames.
- Opening-hours replace: load existing + `DELETE ... WHERE restaurant_id=?` + bulk `INSERT`, all within one transaction + `@Version` check on `Restaurant`.
- Publish/unpublish: `UPDATE restaurants SET published=?, published_at=? WHERE id=? AND version=?`. The CHECK enforces the pair; if you only flip `published` without setting `published_at` on first publish, the DB will reject it.

## 6. QA hand-off

- Write constraint tests: rate > 100, rate < 0, published=1 without `published_at`, mismatched `(provider, key)` pair, `day_of_week=0` or `=8`, `max_parties_per_table=0` — all must fail at the DB (not just the service).
- Slug tests: rename A→B; attempt to reuse A (409 via history UNIQUE), attempt to reuse A on a *different* restaurant (409 via history UNIQUE), attempt to reuse A as the current slug of yet another restaurant (409 via `restaurants.slug` UNIQUE).
- Opening-hours overlap: validated by service layer only — the DB will happily accept 10:00–12:00 + 11:00–13:00. Integration tests must cover the rejection path.
- Tenant isolation: restaurant B must not be able to read or write restaurant A's opening hours or slug history. ArchUnit + repository tests (owned by qa-engineer).

## 7. Trade-offs and deferred items

- **Table name plural vs schema.md singular.** Phase 2 landed `restaurants` / `restaurant_users`; Phase 3 keeps the plural convention for `restaurant_opening_hours` and `restaurant_slug_history`. `schema.md` has been annotated; the migration files are authoritative.
- **No DB-level opening-hours overlap check.** MySQL 8.4 lacks range types; triggers would need `SERIALIZABLE` to be correct. Defer to the service layer under `@Version` on the parent aggregate.
- **No DB-level slug format regex (RE-09 `[a-z0-9-]{3,60}`).** Could be added as a CHECK with REGEXP; deferred because the backend validator must run first anyway (better error messages, reserved-word list) and a duplicate CHECK would only ever fire on direct SQL writes.
- **Reserved-slug list** stays in app config, not the DB. If a future requirement needs runtime edits, promote to `platform_config`.
