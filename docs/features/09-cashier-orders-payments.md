# 09 · Cashier order management, payments & bills
**Phase:** 7 · **SRS:** CA-01..CA-14, §3.3 steps 10–12, §6.6–6.7, §14.3 · **Decisions:** D-05, D-07, D-09, D-12, D-13, D-23
**Depends on:** 08

## Business rules
- Pending queue (CA-01): `GET /api/orders?status=PENDING`, oldest first, includes table + party label (e.g. "3B")
  + time waiting. This endpoint is the **source of truth**; WebSocket only hints (§6.5).
- Accept / reject (CA-04/05): reject needs a reason (enum + free text) and a client-side confirmation (UI). The backend
  requires the reason field. Status change → history row + outbox event → customer notified.
- State machine (D-07), one place, guards per role:
  | Transition | Roles |
  |---|---|
  | PENDING→ACCEPTED / REJECTED | CASHIER, MANAGER, OWNER |
  | ACCEPTED→PREPARING→READY | KITCHEN, CASHIER, MANAGER, OWNER |
  | READY→SERVED→COMPLETED | CASHIER, MANAGER, OWNER |
  | PENDING/ACCEPTED/PREPARING→CANCELLED | CASHIER, MANAGER, OWNER (reason required, audited) |
  Forward skips allowed (e.g. ACCEPTED→SERVED). Backwards transitions are not allowed.
- Idempotency (§6.7): `POST /api/orders/{id}/accept` on an already-ACCEPTED order → 200 with the current state, no new
  history row. Conflicting transitions at once (accept vs reject) → exactly one wins, the other gets `409 INVALID_TRANSITION`
  with the current status. Uses `@Version` or a conditional update `WHERE status = :expected`.
- **Cancel by table number (D-07):** `GET /api/orders?table=3&party=B&open=true` finds the party's open orders.
  `POST /api/orders/{id}/cancel {reason}` cancels one. `POST /api/dining-sessions/{id}/cancel-open-orders {reason}`
  cancels every PENDING/ACCEPTED/PREPARING order of that party in one transaction. READY/SERVED can't be cancelled.
- COMPLETED requires the payment for its session to be recorded (or `PAID` per order per D-09). **Default:** COMPLETED is allowed
  once the session payment is recorded.
- Search/filter (CA-07/08): by order number, table, status, date range, paginated. History (CA-09).
- Session view (CA-11): all orders of a dining session + combined totals.
- Bill summary (CA-13): per party (dining session, e.g. 3B), all non-rejected/non-cancelled orders, line items, service charge and tax
  (each shown only if it was enabled on those orders), total.
  Printable receipt (CA-14) is a simple HTML/PDF endpoint.
- Payment record (CA-12): method (CASH, CARD, OTHER), amount, reference, recorded_by, covers the session (D-09).
  Recording a payment is audited. No real payment processing.

## API
`GET /api/orders` · `GET /api/orders/{id}` · `POST /api/orders/{id}/accept` · `POST /api/orders/{id}/reject` ·
`PATCH /api/orders/{id}/status` · `POST /api/orders/{id}/cancel` · `GET /api/dining-sessions/{id}/bill` ·
`GET /api/dining-sessions/{id}/receipt.pdf` · `POST /api/dining-sessions/{id}/payments`

## Acceptance criteria
- AC1 (CA-04, §6.7) Accept ×5 in parallel → status ACCEPTED, exactly 1 history row.
- AC2 (§14.3) Accept and reject at the same instant by two cashiers → one wins, one 409, consistent history.
- AC3 (CA-05) Reject without a reason → 422. The rejected order stays in history and the customer sees the reason.
- AC4 Every invalid transition (e.g. COMPLETED→PREPARING, PENDING→READY by KITCHEN) → 409/403.
- AC5 (CA-13) A bill for a session with 3 orders (1 rejected) totals only the 2 valid orders, and the totals match the snapshots.
- AC6 KITCHEN sees only ACCEPTED/PREPARING orders and can't see payment data.
- AC8 Cancel by party: 3B with orders in PENDING, PREPARING and READY → cancel-open-orders cancels the first two,
  leaves READY untouched, writes 2 history rows + 1 audit row. 3A is unaffected.
- AC9 Cancelling a SERVED order → `409 INVALID_TRANSITION`. Missing reason → 422.
- AC7 Tenant: B's cashier can't read or act on A's orders (by ID guessing too).
