# ADR-0004: Transactional outbox + Redis pub/sub WebSocket fan-out

Status: Accepted
Date: 2026-11-28
Related decisions: D-16, D-18
Related docs: `docs/architecture.md` §3.4, §3.5, §7.2, §7.3, §7.4, SRS §6.5, §10.3, CLAUDE.md non-negotiable #5

## Context

Two independent needs:
1. **Reliable notification delivery (D-18).** A persisted order must never fail to produce an event. Inline `send → commit` risks sending without persisting; inline `commit → send` risks persisting without sending. Both are unacceptable (SRS §6.5, rule #5).
2. **Multi-instance WebSocket delivery (D-16).** Spring's STOMP simple broker is in-memory and single-instance. We deploy one instance for MVP, but the architecture must allow adding instances without changing callers.

## Decision

### Outbox

- Table `outbox_event(id, aggregate_type, aggregate_id, event_type, payload_json, tenant_id, created_at, available_at, sent_at, attempts)`.
- Every state change that produces a notification also `INSERT`s into `outbox_event` **in the same transaction**. Done via `OutboxEventPublisher.publish(...)` called from the application service.
- A `@Scheduled(fixedDelay=500ms)` `OutboxRelay` bean polls:
  ```sql
  SELECT id, ... FROM outbox_event
  WHERE sent_at IS NULL AND available_at <= NOW(6)
  ORDER BY id
  LIMIT 200
  FOR UPDATE SKIP LOCKED
  ```
  (MySQL 8+). Each row is dispatched to `NotificationPublisher` in a separate transaction, then marked `sent_at`. Failures increment `attempts` with exponential backoff (`available_at = NOW + backoff`). No Kafka in MVP (D-18).
- Rows older than 14 days with `sent_at IS NOT NULL` are purged by a daily job.

### WebSocket fan-out

- `NotificationPublisher` is a port in `shared`; the implementation is in `notification`.
- `publish(tenantId, topic, payload)`:
  1. Pushes to the local Spring STOMP broker.
  2. Publishes to Redis channel `qrmenu.events` with `origin=<instanceId>`.
- A `RedisMessageListener` on every instance receives messages, drops its own (`origin == self`), and forwards to its local broker.
- STOMP topics are always tenant-prefixed (`/topic/r/{restaurantId}/...`); SUBSCRIBE is authorized against membership or customer-session tenancy (see `architecture.md` §4.4).
- The source of truth for recovery is the DB. On reconnect clients call `GET /api/orders?updatedSince=T` and `GET /api/notifications?since=T` (NT-07). WebSocket is a push channel, not a store.

## Consequences

Positive:
- The HTTP 2xx on order submit guarantees both the order and the event are persisted atomically — we can never "lose" an order to a notification failure.
- `FOR UPDATE SKIP LOCKED` lets several relay instances coexist without stepping on each other (ready for N).
- Single-instance MVP pays zero extra cost (Redis pub/sub is already deployed for cache/rate-limit).
- Callers (e.g. order service) don't know whether we are single or multi-instance; only the `NotificationPublisher` implementation knows.

Negative:
- Added latency between commit and WebSocket push (~500 ms worst case). Acceptable: the SRS §9 budget for order submit is 1 s, and this is after the 2xx.
- The outbox adds disk I/O on every eventful transaction. Row volume is small; the table is partitioned by month if growth demands it.
- Operationally we must monitor `outbox_event WHERE sent_at IS NULL AND created_at < NOW() - INTERVAL 1 MINUTE` as a health metric.
