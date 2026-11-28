# 06 · Parties (dining sessions) & customer sessions  ⚠ highest-risk slice
**Phase:** 4 · **SRS:** QR-10..QR-12, §5.1–§5.9, §14.2 · **Decisions:** D-03, D-04, **D-05**, D-13, D-23 · **Depends on:** 05

> D-05 replaces the SRS's "one dining session per table". A table can host several live **parties**
> (3A, 3B, 3C). A `DiningSession` row = one party. Everything else in SRS §5 still applies per party.

## Scan flow
`POST /api/public/tables/scan { qrToken, existingCustomerToken? }`
1. Resolve the QR (feature 05). If the restaurant has no active Ordering subscription (D-13) →
   `200 { mode: "BROWSE_ONLY" }`: no party, no customer session.
2. If `existingCustomerToken` is valid and its party is live at this table → `200 { mode: "RESUMED", party, customerToken }`.
3. One transaction: `SELECT … FOR UPDATE` on the `restaurant_tables` row → load live parties
   (status ACTIVE or CLOSING) for this table.
   - **None** → create party **A** (ACTIVE) + customer session + empty cart →
     `201 { mode: "CREATED", party: {id, label: "3A"}, customerToken }`.
   - **One or more** → create nothing → `200 { mode: "CHOICE_REQUIRED", choiceToken, parties: [{id, label, members, joinable}] }`.
     `joinable=false` for CLOSING parties. `choiceToken` is short-lived (5 min), signed or stored, and bound to this
     QR token, so the next call can't be made without a real scan.

`POST /api/public/tables/join { choiceToken, partyId }` → lock the table row, re-check the party is ACTIVE at
this table → create customer session + cart → `{ party, customerToken }`. If the party is now CLOSING/CLOSED →
`409 PARTY_NOT_JOINABLE` (the client shows the choice again).

`POST /api/public/tables/new-party { choiceToken }` → lock the table row → if live parties ≥
`max_parties_per_table` → `409 TABLE_FULL` → otherwise the lowest free label (A, B, C…) → create the party +
customer session + cart. On a unique violation `(live_table_id, party_label)` → re-read and retry once.

Customer token: header + cookie (D-04), stored hashed, scoped to **one party**.

## Rules
- A browser close or disconnect never changes party status (§5.7).
- Within a party, every device has its **own cart and own orders**. Customers see only their own orders.
  The party's combined view and bill are staff-only (D-05 privacy).
- Rate limit: `new-party` per IP (default 3 per 10 min per table) to slow remote QR abuse (§5.9).
- Staff actions (CASHIER+):
  - `POST /api/dining-sessions/{id}/request-close` → CLOSING (no new joins, no new orders).
  - `POST /api/dining-sessions/{id}/close { force?, reason? }` → CLOSED. Requires every order terminal
    (COMPLETED/REJECTED/CANCELLED) and payment recorded, unless `force=true` + reason (MANAGER+), audited (D-23).
  - `POST /api/dining-sessions/{id}/expire { reason }` → EXPIRED for a stale party nobody closed (§5.8).
    Same open-order safeguards. The label becomes free again.
  - `POST /api/tables/{id}/parties` → staff can open a party for walk-ins (optional, Should).
- After CLOSED/EXPIRED, customer tokens lose ordering rights. They keep read access to own orders and review rights (D-10).
- Occupancy board: `GET /api/tables/occupancy` → per table, live parties with label, members, open order
  count, unpaid total, and age.

## Acceptance criteria (§14.2 adapted to parties)
- AC1 First-scan race: 2, 10 and 100 simultaneous scans of a table with no party → **exactly one** party A is
  created. One caller gets `CREATED`, the rest get `CHOICE_REQUIRED` listing A. No duplicate labels in the DB.
- AC2 50 simultaneous `new-party` calls on one table (cap 4) → exactly 3 new parties (B, C, D), the rest get `TABLE_FULL`, labels unique.
- AC3 20 simultaneous `join` into 3A → 20 distinct customer sessions, all in 3A.
- AC4 Refresh with a valid token → `RESUMED` with the same customer session. Another device → choice flow.
- AC5 After 3A closes, the next scan with no other live party creates a new party A (new ID). Label A is reused.
- AC6 `join` with an expired or foreign `choiceToken`, or a party from another table → 403/409. A CLOSING party → `PARTY_NOT_JOINABLE`.
- AC7 Restaurant without an Ordering subscription → `BROWSE_ONLY`, and no rows created.
- AC8 A customer in 3A can't read or modify carts or orders of another customer in 3A or 3B → 404.
- AC9 Close with unpaid or open orders without force → `409 SESSION_HAS_OPEN_ORDERS`. With force → closed + audit row.
- AC10 Two cashiers closing the same party at once → one transition, one audit row.
- AC11 Old QR after regeneration → 410. Disabled table → 423. No party is created in either case.
- AC12 Scans on **different** tables don't block each other (lock scope = one table row).
