
-- Phase 3 (feature 03-restaurant-profile): extend `restaurants` with profile, branding,
-- contact, localisation, ordering toggles, service charge + tax configuration, party cap,
-- and publication lifecycle columns.
--
-- Rationale per column (see docs/db/schema.md §7.1 and decisions D-05, D-08, D-17, D-24):
--
--   description                 TEXT, nullable. Long-form profile copy (RE-01).
--   address / phone / email     Public contact block (RE-01, RE-06).
--   currency                    ISO 4217, default 'LKR'. Snapshotted on every order (D-08).
--   language                    Single UI language, default 'en' (RE-07).
--   logo_* / cover_*            Storage key + provider pair, never a full URL (D-17).
--                               Provider enum enforced via CHECK so the backend can trust
--                               "which adapter owns this blob" at render time.
--   service_charge_enabled/rate Service charge is ON by default at 10.00% (D-08). Rate is
--                               DECIMAL(5,2) stored as percent (not fraction) per §1.3.
--   tax_enabled/rate/label      Tax is independent of service charge (D-08). Default label
--                               'Tax' so public quotes have something safe to render even
--                               before owners rename it (feature AC says default "Tax").
--   max_parties_per_table       Default 4 (D-05). SMALLINT UNSIGNED, >=1 enforced via CHECK.
--   allow_orders_when_closed    D-24: if true, ordering outside opening hours is allowed.
--   published / published_at    RE-10: menu visibility gate. `published=0` → public GET /r/{slug}
--                               returns 404. `published_at` records the first/last publish
--                               time for analytics and audit.
--
-- Rate bounds: both service_charge_rate and tax_rate are constrained to [0.00, 100.00]
-- with a CHECK constraint. DECIMAL(5,2) already pins scale to 2 dp (storage-side), so
-- the CHECK is only about range. MySQL 8.4 enforces CHECK (not just parses it).
--
-- Forward-only ALTER. Defaults chosen so existing Phase-2 rows (if any) back-fill cleanly
-- without a separate UPDATE pass. tax_label is NOT NULL with default 'Tax' for the same
-- reason.

ALTER TABLE restaurants
    ADD COLUMN description               TEXT             NULL        AFTER name,
    ADD COLUMN address                   VARCHAR(500)     NULL        AFTER description,
    ADD COLUMN phone                     VARCHAR(32)      NULL        AFTER address,
    ADD COLUMN email                     VARCHAR(255)     NULL        AFTER phone,
    ADD COLUMN currency                  CHAR(3)          NOT NULL DEFAULT 'LKR' AFTER email,
    ADD COLUMN language                  VARCHAR(16)      NOT NULL DEFAULT 'en'  AFTER currency,
    ADD COLUMN logo_storage_provider     VARCHAR(16)      NULL        AFTER language,
    ADD COLUMN logo_storage_key          VARCHAR(300)     NULL        AFTER logo_storage_provider,
    ADD COLUMN cover_storage_provider    VARCHAR(16)      NULL        AFTER logo_storage_key,
    ADD COLUMN cover_storage_key         VARCHAR(300)     NULL        AFTER cover_storage_provider,
    ADD COLUMN service_charge_enabled    TINYINT(1)       NOT NULL DEFAULT 1    AFTER cover_storage_key,
    ADD COLUMN service_charge_rate       DECIMAL(5,2)     NOT NULL DEFAULT 10.00 AFTER service_charge_enabled,
    ADD COLUMN tax_enabled               TINYINT(1)       NOT NULL DEFAULT 1    AFTER service_charge_rate,
    ADD COLUMN tax_rate                  DECIMAL(5,2)     NOT NULL DEFAULT 10.00 AFTER tax_enabled,
    ADD COLUMN tax_label                 VARCHAR(40)      NOT NULL DEFAULT 'Tax' AFTER tax_rate,
    ADD COLUMN max_parties_per_table     SMALLINT UNSIGNED NOT NULL DEFAULT 4   AFTER tax_label,
    ADD COLUMN ordering_enabled          TINYINT(1)       NOT NULL DEFAULT 1    AFTER max_parties_per_table,
    ADD COLUMN allow_orders_when_closed  TINYINT(1)       NOT NULL DEFAULT 0    AFTER ordering_enabled,
    ADD COLUMN published                 TINYINT(1)       NOT NULL DEFAULT 0    AFTER allow_orders_when_closed,
    ADD COLUMN published_at              DATETIME(6)      NULL                  AFTER published,
    ADD CONSTRAINT ck_restaurants_service_charge_rate
        CHECK (service_charge_rate >= 0.00 AND service_charge_rate <= 100.00),
    ADD CONSTRAINT ck_restaurants_tax_rate
        CHECK (tax_rate >= 0.00 AND tax_rate <= 100.00),
    ADD CONSTRAINT ck_restaurants_logo_provider
        CHECK (logo_storage_provider IS NULL
            OR logo_storage_provider IN ('LOCAL','S3','AZURE_BLOB')),
    ADD CONSTRAINT ck_restaurants_cover_provider
        CHECK (cover_storage_provider IS NULL
            OR cover_storage_provider IN ('LOCAL','S3','AZURE_BLOB')),
    ADD CONSTRAINT ck_restaurants_max_parties
        CHECK (max_parties_per_table >= 1 AND max_parties_per_table <= 50),
    ADD CONSTRAINT ck_restaurants_logo_pair
        CHECK ((logo_storage_provider IS NULL AND logo_storage_key IS NULL)
            OR (logo_storage_provider IS NOT NULL AND logo_storage_key IS NOT NULL)),
    ADD CONSTRAINT ck_restaurants_cover_pair
        CHECK ((cover_storage_provider IS NULL AND cover_storage_key IS NULL)
            OR (cover_storage_provider IS NOT NULL AND cover_storage_key IS NOT NULL)),
    ADD CONSTRAINT ck_restaurants_published_at
        CHECK ((published = 0) OR (published = 1 AND published_at IS NOT NULL));

-- Index for "is this slug currently published?" — public menu resolution hits
-- (slug) → check `published`. Keeping a dedicated index on `published` lets platform
-- dashboards ("how many restaurants are live today?") stay cheap.
CREATE INDEX ix_restaurants_published ON restaurants (published, published_at);
