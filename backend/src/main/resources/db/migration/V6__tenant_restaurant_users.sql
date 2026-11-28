-- Phase 2 (feature 02-auth-tenancy): staff membership linking users to restaurants with a role.
-- See docs/db/schema.md §6.1. D-15 (one user in several restaurants) + D-22 (tenant isolation).
--
-- Rationale
--   * `UNIQUE (restaurant_id, user_id)` prevents duplicate memberships for the same (restaurant,user).
--     A role change is an UPDATE of this row, not an INSERT.
--   * Role is stored here (DB), **not** in the Keycloak token (D-15). One Keycloak user can therefore be
--     OWNER at restaurant A and CASHIER at restaurant B.
--   * `ix_rest_users_user` powers "list my restaurants" (GET /api/me) — a hot, per-request lookup.
--   * `ix_rest_users_restaurant_status` powers the staff-list filter used by OWNER/MANAGER UIs
--     (GET /api/staff?status=ACTIVE).
--   * `status` = ACTIVE | INACTIVE. Deactivated staff (AU-07) go to INACTIVE and the membership cache
--     is evicted; their next request fails even if their Keycloak access token is still valid.
--     INVITED is not modelled in Phase 2 — the AU-01 flow creates the owner membership directly as
--     ACTIVE once the Keycloak user exists; the AU-06 invite flow (Phase 3+) will add an INVITED state
--     via a follow-up migration (CHECK drop/recreate) rather than permit it silently here.
--   * `version` for JPA optimistic locking on role/status changes (racing OWNERs editing the same row).
--   * FK direction: restaurant_users -> restaurants, restaurant_users -> users (both mandatory).

CREATE TABLE restaurant_users (
    id             BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    restaurant_id  BIGINT UNSIGNED NOT NULL,
    user_id        BIGINT UNSIGNED NOT NULL,
    role           VARCHAR(16)     NOT NULL,
    status         VARCHAR(16)     NOT NULL DEFAULT 'ACTIVE',
    created_at     DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at     DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    version        BIGINT          NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_rest_users_membership       (restaurant_id, user_id),
    KEY        ix_rest_users_user             (user_id),
    KEY        ix_rest_users_restaurant_status (restaurant_id, status),
    CONSTRAINT fk_rest_users_restaurant FOREIGN KEY (restaurant_id) REFERENCES restaurants (id),
    CONSTRAINT fk_rest_users_user       FOREIGN KEY (user_id)       REFERENCES users (id),
    CONSTRAINT ck_rest_users_role   CHECK (role   IN ('OWNER','MANAGER','CASHIER','KITCHEN')),
    CONSTRAINT ck_rest_users_status CHECK (status IN ('ACTIVE','INACTIVE'))
) ENGINE=InnoDB ROW_FORMAT=DYNAMIC DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
