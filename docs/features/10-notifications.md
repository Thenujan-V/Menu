# 10 · Real-time notifications (WebSocket) & recovery
**Phase:** 8 · **SRS:** NT-01..NT-07, §6.5, §10.3, §13.15–16 · **Decisions:** D-16, D-18 · **Depends on:** 08, 09

## Business rules
- Pipeline: business transaction writes `notifications` + `outbox_event` → relay (after commit) →
  `NotificationPublisher` → Redis pub/sub (D-16) → STOMP broker → clients.
- Endpoint `/ws` (STOMP). CONNECT carries `Authorization: Bearer <jwt>` (staff) **or**
  `X-Customer-Session: <token>` (customer). Invalid → connection refused.
- Destinations & authorization (checked on **every** SUBSCRIBE):
  | Destination | Who |
  |---|---|
  | `/topic/restaurants/{rid}/orders` | active members of rid (not KITCHEN: `/kitchen` variant) |
  | `/topic/restaurants/{rid}/kitchen` | KITCHEN + higher |
  | `/topic/restaurants/{rid}/service-requests` | CASHIER + higher |
  | `/user/queue/orders` | the customer session (user principal = customer session) |
- Event payload: `{eventId, sequence, type, restaurantId, orderPublicId, tableLabel, partyLabel, status, occurredAt}`. **No PII.**
  `sequence` increases monotonically per restaurant.
- Events: ORDER_CREATED, ORDER_STATUS_CHANGED (accepted, rejected + reason, preparing, ready, served, completed, cancelled),
  SERVICE_REQUESTED (waiter/bill), SESSION_STATUS_CHANGED.
- Recovery (NT-07): `GET /api/notifications?afterSequence=` (staff) and `GET /api/public/orders` (customer).
  The client re-syncs on every reconnect. Notification history is persisted (NT-06) and read/unread per user.
- Revocation: when a staff member is deactivated or a customer session closes, their open WebSocket sessions are disconnected.

## API
`/ws` · `GET /api/notifications` · `PATCH /api/notifications/{id}/read` · `POST /api/notifications/read-all`

## Acceptance criteria
- AC1 (NT-01) A cashier subscribed to their restaurant receives ORDER_CREATED within 2 s of commit.
- AC2 (§13.16) A user of restaurant B subscribing to `/topic/restaurants/A/orders` → SUBSCRIBE rejected (ERROR frame), no message received.
- AC3 A customer can't subscribe to restaurant topics, and can't receive another customer's order events.
- AC4 (NT-07) Disconnect the cashier, create 3 orders, reconnect → the recovery endpoint returns exactly those 3 (no gaps, no duplicates).
- AC5 (§6.5) With Redis/WebSocket down, order submission still succeeds and the order appears in the pending list. Events flush when it recovers.
- AC6 A rolled-back order produces no event. The relay crashing after publish but before marking sent → a duplicate event with the same eventId (clients dedupe). This is documented.
- AC7 Deactivated staff → WebSocket session closed within the cache TTL.
