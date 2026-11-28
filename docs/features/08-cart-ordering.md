# 08 · Cart & order submission  ⚠ high-risk slice
**Phase:** 6 · **SRS:** OR-01..OR-15, §3.3 steps 6–8, §5.5–5.6, §6, §8.3, §14.3 ·
**Decisions:** D-05, D-07, D-08, D-13, D-14, D-21, D-23, D-24 · **Depends on:** 06, 07

## Cart rules
- One server-side cart per customer session. Items: food item, variant, add-ons, quantity (1..50,
  configurable), special instructions (≤ 300 chars, plain text).
- Adding validates: the item belongs to the session's restaurant, is available and not archived, variant/add-on rules (min/max/required) hold.
- The cart stores what the customer **saw** (unit price at add time) so price changes can be detected.

## Submission (`POST /api/public/orders`, header `Idempotency-Key: <uuid>`, body `{ expectedTotal }`)
In one transaction:
1. Idempotency: if `(customer_session, key)` exists → return that order (200, same body). No side effects.
2. Validate: restaurant ACTIVE + published + `ordering_enabled` + **active Ordering subscription** (D-13, else `403 ORDERING_NOT_SUBSCRIBED`) + open
   (D-24); party (dining session) ACTIVE (CLOSING → `423 SESSION_CLOSING`); table active; cart not empty.
3. Re-price from the **DB**: availability of items, variants and add-ons; current prices; service charge; tax (D-08).
4. If anything is unavailable → `409 ITEMS_UNAVAILABLE` with the list. The cart is **not** modified (§6.2).
5. If the computed total ≠ `expectedTotal` → `409 ORDER_PRICE_CHANGED` with a new quote. The client confirms and
   resubmits with the **new** expectedTotal and the **same** idempotency key (§6.3).
6. Insert the order (status PENDING, number per D-14), items + add-ons as **snapshots**, status history row,
   outbox `ORDER_CREATED`, notification for the restaurant. Clear **only this customer's** cart.
7. Return 201 `{ orderPublicId, orderNumber, status, totals }`.
- A unique-key race (two identical requests at once) → the loser re-reads and returns the winner's order.
- `GET /api/public/quote`: returns current totals for the cart without ordering (checkout screen, OR-07).
- `GET /api/public/orders` (OR-13): this customer session's orders. `GET /api/public/orders/{id}`: only own orders.
- No customer cancel endpoint. Customers ask staff, who cancel by table/party number (D-07, feature 09).
- Waiter / bill requests (OR-14/15): `POST /api/public/dining-sessions/current/requests {type: WAITER|BILL}`
  → notification to staff, rate limited (1/min per customer session per type).

## Acceptance criteria (§6, §14.3)
- AC1 (OR-12) The same idempotency key ×20 in parallel → exactly 1 order and 20 identical responses.
- AC2 (OR-12, §6.8) First request commits but the response is "lost" → retry with the same key returns the same order.
- AC3 Two customers in party 3A submit at once → 2 orders in 3A, carts independent (B's cart is untouched).
  Customers in 3A and 3B submit at once → each order lands in its own party.
- AC4 (§6.2) An item made unavailable between add and submit → 409 ITEMS_UNAVAILABLE, the cart is unchanged, and no order is created.
- AC5 (§6.3) Price 1000 → 1200 between add and submit → 409 ORDER_PRICE_CHANGED. Resubmit with the new total → order
  stored with 1200 in its snapshots.
- AC6 (OR-07) Totals match D-08 for a matrix: service charge on/off × tax on/off × custom rates (e.g. 10%, 12.5%, 0%)
  × variants/add-ons/quantities × rounding edges (e.g. subtotal LKR 1,234.55 → SC 123.46, tax 123.46, total 1,481.47).
- AC7 (§8.3) After an order, renaming or repricing or archiving the item doesn't change the stored order.
- AC8 Submitting with a CLOSED/EXPIRED session or a suspended restaurant → rejected with the specific code.
- AC9 A client-sent price, total or restaurant ID in the body is ignored or rejected (mass-assignment test).
- AC10 Order numbers are unique per restaurant per day under 50 concurrent submissions.
- AC12 Restaurant whose Ordering subscription is inactive → `403 ORDERING_NOT_SUBSCRIBED`, no cart rows.
- AC11 Order submit p95 < 1 s in a local load test.
