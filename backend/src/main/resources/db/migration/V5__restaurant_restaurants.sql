-- Phase 2 (feature 02-auth-tenancy): minimal restaurants row to support registration + tenant scoping.
-- See docs/db/schema.md §7.1. Richer columns (tax/service-charge, max_parties_per_table, opening hours,
-- logo/cover storage, description, etc.) are added by Phase 3 (feature 03-restaurant-profile). Keeping
-- this migration lean avoids back-filling defaults twice.
--
-- Rationale
--   * `public_id` CHAR(26) is a ULID — the externally safe identifier (never leak BIGINT ids). UNIQUE.
--   * `slug` is the current public URL slug (RE-09). UNIQUE across all restaurants. Past slugs will go
--     to `restaurant_slug_history` (Phase 3) so regenerated URLs don't 404.
--   * `status` lifecycle per feature 02 + D-11:
--       PENDING_VERIFICATION  — row created by AU-01 registration, email not yet verified.
--       PENDING_APPROVAL      — only reached when the global flag `registration.requiresApproval=true` (D-11).
--       ACTIVE                — verified (and approved if required).
--       SUSPENDED             — platform-admin action (SA-08).
--     DEACTIVATED is deliberately not included in Phase 2; it will be added by the platform-admin phase
--     via a CHECK-constraint drop/recreate migration if needed.
--   * `timezone` stores an IANA zone (D-24). Default Asia/Colombo per SRS primary market.
--   * `version` for JPA optimistic locking.

CREATE TABLE restaurants (
    id          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    public_id   CHAR(26)        NOT NULL,
    name        VARCHAR(160)    NOT NULL,
    slug        VARCHAR(64)     NOT NULL,
    status      VARCHAR(24)     NOT NULL DEFAULT 'PENDING_VERIFICATION',
    timezone    VARCHAR(64)     NOT NULL DEFAULT 'Asia/Colombo',
    created_at  DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at  DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    version     BIGINT          NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_restaurants_public_id (public_id),
    UNIQUE KEY uk_restaurants_slug      (slug),
    KEY ix_restaurants_status           (status),
    CONSTRAINT ck_restaurants_status CHECK (status IN (
        'PENDING_VERIFICATION','PENDING_APPROVAL','ACTIVE','SUSPENDED'
    ))
) ENGINE=InnoDB ROW_FORMAT=DYNAMIC DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
