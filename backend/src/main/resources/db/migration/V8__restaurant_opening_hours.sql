-- Phase 3 (feature 03-restaurant-profile · RE-05, D-24):
-- Per-weekday opening-hour intervals in restaurant-local time.
--
-- Design notes (see docs/db/schema.md §7.3):
--   * Multiple intervals per day are allowed (lunch + dinner), so we do NOT put a UNIQUE
--     on (restaurant_id, day_of_week). Non-overlap is validated in the service layer
--     before persisting — the DB alone cannot cheaply assert "no two intervals overlap"
--     without range types (not available in MySQL 8.4).
--   * `closes_at < opens_at` is legal: it signals a cross-midnight range (e.g. 18:00 → 02:00).
--     The feature AC requires this to be explicit ("marked explicitly"); the backend sets
--     `crosses_midnight = 1` when it accepts such a range so the open/close evaluator can
--     choose between "today or yesterday's close" quickly.
--   * `closed = 1` means the whole day is closed. In that case opens_at/closes_at are still
--     NOT NULL (default 00:00:00) because we don't want a tri-state and the service layer
--     treats `closed` as the authoritative signal.
--   * Opening-hours rows are tenant-owned (D-22): `restaurant_id` NOT NULL, FK, and the
--     index starts with `restaurant_id`.
--   * day_of_week uses ISO: 1=Mon, …, 7=Sun.
--
-- Table name: `restaurant_opening_hours` (plural per Phase-2 convention; schema.md's
-- singular `restaurant_opening_hour` is normalised to plural to stay consistent with
-- `restaurants`, `restaurant_users`).

CREATE TABLE restaurant_opening_hours (
    id                BIGINT UNSIGNED  NOT NULL AUTO_INCREMENT,
    restaurant_id     BIGINT UNSIGNED  NOT NULL,
    day_of_week       TINYINT UNSIGNED NOT NULL,
    opens_at          TIME             NOT NULL DEFAULT '00:00:00',
    closes_at         TIME             NOT NULL DEFAULT '00:00:00',
    crosses_midnight  TINYINT(1)       NOT NULL DEFAULT 0,
    closed            TINYINT(1)       NOT NULL DEFAULT 0,
    created_at        DATETIME(6)      NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at        DATETIME(6)      NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
                                        ON UPDATE CURRENT_TIMESTAMP(6),
    version           INT              NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    KEY ix_roh_restaurant_day (restaurant_id, day_of_week),
    CONSTRAINT fk_roh_restaurant
        FOREIGN KEY (restaurant_id) REFERENCES restaurants (id),
    CONSTRAINT ck_roh_day_of_week
        CHECK (day_of_week BETWEEN 1 AND 7)
) ENGINE=InnoDB ROW_FORMAT=DYNAMIC
  DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
