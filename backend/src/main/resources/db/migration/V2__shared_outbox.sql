-- Phase 1 baseline: transactional outbox (D-18).
-- Matches docs/db/schema.md section 4.1, simplified to the Phase-1 field set used by OutboxEvent.java.

CREATE TABLE outbox_event (
    id              BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    public_id       CHAR(26)        NOT NULL,
    restaurant_id   BIGINT UNSIGNED NULL,
    aggregate_type  VARCHAR(64)     NOT NULL,
    aggregate_id    VARCHAR(64)     NOT NULL,
    event_type      VARCHAR(80)     NOT NULL,
    payload         JSON            NOT NULL,
    status          VARCHAR(16)     NOT NULL DEFAULT 'PENDING',
    attempts        INT             NOT NULL DEFAULT 0,
    available_at    DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    sent_at         DATETIME(6)     NULL,
    last_error      VARCHAR(500)    NULL,
    idempotency_key VARCHAR(128)    NULL,
    created_at      DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uk_outbox_public_id       (public_id),
    UNIQUE KEY uk_outbox_idempotency_key (idempotency_key),
    KEY ix_outbox_relay     (status, available_at, id),
    KEY ix_outbox_aggregate (aggregate_type, aggregate_id)
) ENGINE=InnoDB ROW_FORMAT=DYNAMIC DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
