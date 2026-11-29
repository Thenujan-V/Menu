-- Phase 3 (feature 03-restaurant-profile · RE-09, D-06):
-- Old → new slug redirects so changing a slug never 404s past links.
--
-- Design notes (see docs/db/schema.md §7.2):
--   * On slug change the backend inserts the OLD slug here, pointing to the restaurant,
--     in the same transaction that updates `restaurants.slug`.
--   * `UNIQUE(slug)` across the history table means slug resolution has one unambiguous
--     path: try `restaurants.slug` first, fall back to `restaurant_slug_history.slug`.
--     Reusing an old slug (either on this restaurant or another) is rejected up front
--     because the UNIQUE will fail — so AC3 "duplicate or reserved slug → 409/422" is
--     DB-backed, not just service-layer.
--   * Tenant rule D-22: `restaurant_id` NOT NULL, FK, indexed.
--   * Append-only semantics (no `updated_at`, no `version`): a history row is written
--     once and never mutated. Deletion is governed by the restaurant row (on restaurant
--     delete, history rows cascade — but we don't hard-delete restaurants in MVP).

CREATE TABLE restaurant_slug_history (
    id             BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    restaurant_id  BIGINT UNSIGNED NOT NULL,
    slug           VARCHAR(64)     NOT NULL,
    retired_at     DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    created_at     DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uk_rsh_slug (slug),
    KEY ix_rsh_restaurant (restaurant_id, retired_at),
    CONSTRAINT fk_rsh_restaurant
        FOREIGN KEY (restaurant_id) REFERENCES restaurants (id)
) ENGINE=InnoDB ROW_FORMAT=DYNAMIC
  DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
