-- Phase 2 (feature 02-auth-tenancy): local projection of Keycloak staff/admin users.
-- See docs/db/schema.md §5 (reconciled: task-spec names are authoritative for Phase 2).
--
-- Rationale
--   * One row per Keycloak user the backend has ever observed (D-02, D-04). We never store passwords.
--   * `keycloak_sub` is the only trusted identity claim and is the join key on every JWT exchange,
--     hence UNIQUE and NOT NULL.
--   * `email` is stored lowercase (application-enforced on insert/update) with case-insensitive
--     collation so duplicate-detection and staff lookup work without `LOWER(...)` function indexes.
--   * `status` = ACTIVE | DISABLED mirrors Keycloak user-enabled state. Immediate deactivation (AU-07)
--     checks this column, so no Keycloak round-trip is needed to block a revoked user within the
--     60-second membership cache TTL.
--   * `version` enables JPA optimistic locking on profile/status changes.

CREATE TABLE users (
    id            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    keycloak_sub  VARCHAR(64)     NOT NULL,
    email         VARCHAR(255)    NOT NULL,
    name          VARCHAR(160)    NULL,
    status        VARCHAR(16)     NOT NULL DEFAULT 'ACTIVE',
    created_at    DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at    DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    version       BIGINT          NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_users_keycloak_sub (keycloak_sub),
    UNIQUE KEY uk_users_email        (email),
    CONSTRAINT ck_users_status CHECK (status IN ('ACTIVE','DISABLED'))
) ENGINE=InnoDB ROW_FORMAT=DYNAMIC DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
