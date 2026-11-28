# 13 · Platform administration & subscriptions
**Phase:** 10 · **SRS:** SA-02..SA-09, SA-12, §3.1, §12 · **Decisions:** D-11, D-13 · **Depends on:** 02

## Business rules
- Restaurants (SA-02..05): list/search/filter (status, plan, registration date), detail view, approve or reject
  (when D-11 is on), suspend or activate with a reason. A suspension takes effect immediately: public menu
  unavailable, ordering disabled, staff can log in read-only (default) to see existing orders (§14.5 last case).
- Plans (SA-06): name, monthly + annual price (LKR), trial days, limits (`max_tables`, `max_food_items`,
  `max_staff`), feature flags (`ordering_enabled`, `reviews_enabled`, `custom_branding`). Seed MENU plans (Starter) and ORDERING plans
  (Professional, Enterprise) per §12.
- **Two subscription products (D-13):** MENU (base) and ORDERING (add-on). Each restaurant has at most one
  current subscription per product, with its own plan. Plans belong to a product.
- Subscriptions (SA-07): manual assignment per product, status TRIAL / ACTIVE / EXPIRED / SUSPENDED, start/end dates,
  history kept. A daily job marks expired subscriptions and applies the grace policy (default: 7 days, then features
  fall back to Starter limits, no data deleted).
- Enforcement (D-13): `SubscriptionPolicy` in the application layer. No active ORDERING → scan is browse-only and
  ordering, cashier, dining and review endpoints return `403 ORDERING_NOT_SUBSCRIBED`. If ORDERING expires mid-service,
  live parties finish (no new orders; staff can still manage existing orders and payments).
- Platform stats (SA-08/09): restaurant counts by status, total orders (today/period), active subscriptions,
  subscription revenue records (manual entries, not processed payments).
- Audit (SA-12): **every** admin action → `audit_log` (actor, action, target, before/after, reason, IP, time).
  Admin audit view with filters. Audit rows are never updated or deleted.
- Global config (§2.1): key/value with typed validation (e.g. `registration.requiresApproval`, report threshold).

## API (all `PLATFORM_ADMIN`)
`/api/admin/restaurants[/{id}][/approve|/reject|/suspend|/activate]` · `/api/admin/plans` ·
`/api/admin/restaurants/{id}/subscription` · `/api/admin/stats` · `/api/admin/audit-logs` · `/api/admin/config`

## Acceptance criteria
- AC1 Suspending restaurant A → A's public menu and ordering are unavailable within one request, and the action is audited.
- AC2 MENU-only restaurant → QR scan returns `BROWSE_ONLY` and order submit returns `403 ORDERING_NOT_SUBSCRIBED`.
  Adding an ORDERING subscription enables both with no restart.
- AC2b ORDERING expires while party 3A is live → 3A's new orders are rejected, and existing orders can still be accepted, served and paid.
- AC3 Exceeding `max_tables` → `422 PLAN_LIMIT_REACHED`.
- AC4 The expiry job moves subscriptions to EXPIRED and applies the grace policy, and it's idempotent if run twice.
- AC5 Every endpoint here → 403 for any restaurant role. Every mutating call creates an audit row.
