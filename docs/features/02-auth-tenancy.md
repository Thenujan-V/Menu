# 02 · Authentication, authorization & multi-tenancy
**Phase:** 2 · **SRS:** AU-01..AU-09, SA-01, §13.1–3 · **Decisions:** D-02, D-04, D-11, D-15, D-20, D-22
**Depends on:** 01

## Business rules
- Identity = Keycloak **18.0.2** (realm `qrmenu`, issuer `…/realms/qrmenu`, no `/auth`). Admin API calls go through
  Spring `RestClient` (D-02). The backend is an OAuth2 resource server and validates JWTs (issuer,
  audience, expiry, RS256).
- Restaurant roles (OWNER, MANAGER, CASHIER, KITCHEN) live in the app DB (`RestaurantUser`:
  user ↔ restaurant ↔ role ↔ status), **not** in the token. PLATFORM_ADMIN is a Keycloak realm role.
- Each request: JWT `sub` → active user → (if `X-Restaurant-Id` is given) active membership → tenant + role.
  Cache memberships in Redis for 60 s and evict on any membership change.
- Deactivated staff (AU-07): membership `INACTIVE` + Keycloak user disabled. Blocked **immediately**
  through the DB/cache check, even while their access token is still valid.
- Registration (AU-01): `POST /api/auth/register` → create Keycloak user (VERIFY_EMAIL required
  action, execute-actions email) → create `Restaurant` (status `PENDING_VERIFICATION`) + owner membership.
  If the DB step fails, delete the Keycloak user (compensation). If Keycloak fails, create nothing.
  Duplicate email → `409 EMAIL_TAKEN` without revealing other details.
- Email verified (AU-03) → restaurant `ACTIVE`, or `PENDING_APPROVAL` if D-11 is on. Detect it via
  Keycloak event listener **or** check `email_verified` claim on the first authenticated call (default: the claim check).
- Login, logout, password reset (AU-02, AU-04) are Keycloak flows. The backend has no password endpoints.
- Staff creation (AU-06): OWNER (or MANAGER for CASHIER/KITCHEN only) → Keycloak user with
  UPDATE_PASSWORD + VERIFY_EMAIL actions + membership. Creating a role equal to or higher than your own is forbidden.

## API
`POST /api/auth/register` (public, rate limited) · `GET /api/me` (user, memberships, roles) ·
`GET/POST /api/staff` · `PATCH /api/staff/{id}` (role, status) · `POST /api/staff/{id}/resend-invite`

## Data
`users` (id, keycloak_sub UNIQUE, email, name, status), `restaurant_users` (restaurant_id, user_id,
role, status, UNIQUE(restaurant_id, user_id)), `restaurants` (minimal: name, slug, status).

## Acceptance criteria
- AC1 (AU-01) Valid registration creates exactly one Keycloak user, one restaurant and one OWNER membership.
- AC2 (AU-01) A Keycloak failure leaves zero DB rows. A DB failure leaves zero Keycloak users.
- AC3 (AU-03) An unverified owner gets `403 EMAIL_NOT_VERIFIED` on all restaurant endpoints.
- AC4 (AU-05) CASHIER calling a MANAGER endpoint → 403. KITCHEN can't accept orders.
- AC5 (AU-07) Deactivating a cashier makes their next request fail within the cache TTL (≤ 60 s, 0 s if evicted).
- AC6 (AU-08) A user of Restaurant A sending `X-Restaurant-Id: B` → 403. No B data in the response or logs.
- AC7 (SA-01) PLATFORM_ADMIN endpoints reject restaurant users. Restaurant endpoints without membership reject a platform admin (no implicit tenant access).
- AC8 (AU-09) A customer-session token on any `/api/**` staff endpoint → 401.
- AC9 MANAGER can't create OWNER or MANAGER. An OWNER can't remove the last OWNER.
