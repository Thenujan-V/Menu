# Phase 2 DB hand-off — Auth, registration, staff, RBAC, tenancy

Owner: db-engineer. Audience: backend-engineer (entity mapping) and qa-engineer (test fixtures).
Reference: `docs/features/02-auth-tenancy.md`, `docs/db/schema.md` §5, §6.1, §7.1, §24, decisions D-02, D-04, D-11, D-15, D-20, D-22.

## 1. Tables added

| Migration | Table | Purpose |
|---|---|---|
| `V4__auth_users.sql` | `users` | Local projection of each Keycloak staff/admin user (never stores passwords). One row per Keycloak `sub` we have ever seen. |
| `V5__restaurant_restaurants.sql` | `restaurants` | Minimal restaurant tenant row: `id`, `public_id (ULID)`, `name`, `slug`, `status`, `timezone`, audit + `version`. Richer columns come in Phase 3. |
| `V6__tenant_restaurant_users.sql` | `restaurant_users` | Many-to-many membership (D-15) between `users` and `restaurants`, with `role` (OWNER\|MANAGER\|CASHIER\|KITCHEN) and `status` (ACTIVE\|INACTIVE). |

All three are InnoDB, `utf8mb4` / `utf8mb4_0900_ai_ci`, `DATETIME(6)` in UTC, `BIGINT` PKs.

## 2. Uniqueness + locking strategy

- **`users.keycloak_sub` UNIQUE** — the sole trusted identity claim (D-02). Looked up on every authenticated request (post-JWT-validate); UNIQUE gives the index + enforces single projection per Keycloak user.
- **`users.email` UNIQUE** — AU-01 duplicate-registration path (`409 EMAIL_TAKEN`). Collation is case-insensitive (`utf8mb4_0900_ai_ci`), so "ABC@x.com" and "abc@x.com" collide at the DB. Backend still normalises to lowercase on write to keep stored data tidy and to avoid relying solely on collation semantics.
- **`restaurants.public_id` UNIQUE**, **`restaurants.slug` UNIQUE** — the two external lookup paths (API + public URL).
- **`restaurant_users` UNIQUE(restaurant_id, user_id)** — one membership per (restaurant, user). A role change is an UPDATE, never a second INSERT. No DB-level locking needed; JPA `@Version` handles concurrent OWNER edits.
- **No table-level or advisory locks** for Phase 2. Registration (AU-01) is a single-row INSERT per table, serialised by the UNIQUE constraints above. The Keycloak-vs-DB compensation on failure (AC2) is a backend concern; the DB side is simply "either all three rows exist or none do".

## 3. Index choices (and why)

- `uk_users_keycloak_sub`, `uk_users_email` — covered above.
- `uk_restaurants_public_id`, `uk_restaurants_slug` — covered above.
- `ix_restaurants_status` — supports platform-admin filters ("show PENDING_APPROVAL") in Phase 13 and the daily job that counts unverified sign-ups.
- `restaurant_users`:
  - `uk_rest_users_membership (restaurant_id, user_id)` — uniqueness **and** the tenant-scoped "load this user's role at this restaurant" path, which is on the hot path of every `X-Restaurant-Id` request. Composite leads with `restaurant_id` per D-22.
  - `ix_rest_users_user (user_id)` — `GET /api/me` → list a user's restaurants. Secondary access path that does **not** start with `restaurant_id` because the user is the known key here; this is the one documented exception to the §1.5 tenant-first rule and is acceptable because the result set is bounded (D-15: a user is in few restaurants) and the subsequent response is filtered by membership.
  - `ix_rest_users_restaurant_status (restaurant_id, status)` — staff list for a restaurant filtered by status. Role filtering is applied in-memory on the resulting bounded set.

## 4. What backend-engineer needs to know

1. **Entity package** — all JPA entities live in `lk.qrmenu.shared.model` (CLAUDE.md "Shared package"). Expected classes: `User`, `Restaurant`, `RestaurantUser`. Tenant module holds the service/repository/controller; the entity itself is shared.
2. **Optimistic locking** — annotate all three entities with `@Version` on a `Long version` field (DB is `BIGINT`). Writes that race (two OWNERs editing the same membership, email change on a user) must fail with `ObjectOptimisticLockingFailureException` and surface as `409 CONCURRENT_UPDATE`.
3. **Tenant discriminator (D-22)** — `restaurant_users.restaurant_id` is a tenant column. However, Phase 2 **reads** it through explicit repository queries (`findByRestaurantIdAndUserId`, `findAllByUserId`), not via Hibernate `@TenantId` — because `/api/auth/register` and `/api/me` operate before/outside a tenant context. Do not annotate `RestaurantUser.restaurantId` with `@TenantId` yet; that annotation will be added in Phase 3 when the first `restaurant_id`-scoped repository is introduced, together with the `TenantContext` filter configuration.
4. **Active-membership lookup (the hot path for every staff request):**
   ```
   SELECT ru.id, ru.role, ru.status, r.status AS restaurant_status
     FROM restaurant_users ru
     JOIN restaurants r ON r.id = ru.restaurant_id
    WHERE ru.restaurant_id = :restaurantId
      AND ru.user_id       = :userId
      AND ru.status        = 'ACTIVE'
   ```
   Expected plan: `uk_rest_users_membership` → PK lookup on `restaurants`. One index dive, one PK dive, ~0 ms. Cache the result in Redis (key `membership:{userId}:{restaurantId}`, TTL 60 s per feature spec). Evict on any UPDATE of either row.
5. **Public-id generation** — generate the `restaurants.public_id` ULID in the service layer (Java 21 + `java.util.random.RandomGenerator`) before INSERT. Never derive from `id`. CHAR(26) Crockford-base32.
6. **Email storage** — lowercase on write in the application (`email.trim().toLowerCase(Locale.ROOT)`). The UNIQUE + ci collation is a safety net, not the primary normaliser.
7. **Status enum constraints are CHECK-based** — adding a new value (e.g. `DEACTIVATED` for restaurants, or `INVITED` for memberships) requires a follow-up migration that drops and recreates the CHECK. Do not try to INSERT an out-of-set value; the DB will reject with `3819` which bubbles up as `DataIntegrityViolationException`.
8. **AU-01 transaction shape** — the DB side of registration is one JPA transaction that:
   1. INSERT `users` (status=ACTIVE),
   2. INSERT `restaurants` (status=PENDING_VERIFICATION, or PENDING_APPROVAL if `registration.requiresApproval=true`),
   3. INSERT `restaurant_users` (role=OWNER, status=ACTIVE).
   If any of the three fails (e.g. UNIQUE violation), roll back and compensate the Keycloak user. The outbox write for `USER_REGISTERED` goes into the same transaction (Phase 1 infra).
9. **No FK yet from `audit_log.actor_user_id` to `users.id`** — V1 pre-dated this table. Backend may still write audit rows with `actor_user_id` set; the FK will be added in Phase 3.

## 5. Assumptions worth flagging

- **Keycloak `sub` as VARCHAR(64)** (not `BINARY(16)`) despite the Phase 0 draft. Rationale: feature 02 explicitly names the column `keycloak_sub` and Keycloak emits a 36-char UUID string in the `sub` claim. 64 chars leaves headroom if Keycloak is ever swapped for an IdP with longer subjects. If this choice is wrong, revisit before Phase 3 lands FKs that reference `users`.
- **Membership `INVITED` state deferred.** AU-01 (owner self-registration) creates OWNER membership as ACTIVE directly. AU-06 (staff invite) and the invite_token columns arrive in Phase 3. Backend should not read/write any value other than ACTIVE or INACTIVE until that migration ships.
- **No `last_login_at`** on `users` in Phase 2. If feature 13 (platform admin) needs it for a "dormant users" report, add it then.
- **Tables named plural** (`users`, `restaurants`, `restaurant_users`) per CLAUDE.md and schema.md §1.7, overriding the singular names used in the Phase 0 draft of §5, §6.1, §7.1. The reconciliation is recorded in schema.md §24. Later phases must reference the plural names.

## 6. Nothing blocked

No PENDING decision hit, no new question appended to `docs/decisions.md`. Phase 2 DB work is ready for backend-engineer and qa-engineer.
