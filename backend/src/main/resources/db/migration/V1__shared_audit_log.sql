-- Phase 1 baseline: audit trail (append-only).
-- Owned by db-engineer normally; written by backend-engineer here as a one-off (feature 01).
-- Schema matches docs/db/schema.md section 4.3 (simplified: public_id and actor_label deferred to a later migration).

CREATE TABLE audit_log (
    id             BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    restaurant_id  BIGINT UNSIGNED NULL,
    actor_user_id  BIGINT UNSIGNED NULL,
    actor_type     VARCHAR(24)     NOT NULL,
    action         VARCHAR(80)     NOT NULL,
    target_type    VARCHAR(48)     NOT NULL,
    target_id      BIGINT UNSIGNED NULL,
    details_json   JSON            NULL,
    created_at     DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    KEY ix_audit_restaurant_time (restaurant_id, created_at),
    KEY ix_audit_action_time     (action, created_at),
    KEY ix_audit_target          (target_type, target_id)
) ENGINE=InnoDB ROW_FORMAT=DYNAMIC DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
