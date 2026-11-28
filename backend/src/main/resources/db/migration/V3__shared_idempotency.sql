-- Phase 1 baseline: idempotency records (rule 3).
-- Phase-6 migration will extend to add restaurant_id for per-tenant uniqueness.

CREATE TABLE idempotency_record (
    id            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    scope         VARCHAR(40)  NOT NULL,
    key_value     VARCHAR(128) NOT NULL,
    request_hash  CHAR(64)     NOT NULL,
    response_json JSON         NULL,
    created_at    DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uk_idem_scope_key (scope, key_value)
) ENGINE=InnoDB ROW_FORMAT=DYNAMIC DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
