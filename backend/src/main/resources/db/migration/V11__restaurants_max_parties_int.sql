-- Phase 3 fix: align `restaurants.max_parties_per_table` with the JPA mapping
-- (`private int maxPartiesPerTable`), which Hibernate 7 maps to INTEGER. V7 shipped
-- the column as SMALLINT UNSIGNED, causing schema validation to fail with
-- "found [smallint unsigned], but expecting [integer]". Forward-only remediation.
--
-- 1..50 range is still guarded by the CHECK constraint `ck_restaurants_max_parties`
-- defined in V7; the data domain is unchanged.

ALTER TABLE restaurants
    MODIFY COLUMN max_parties_per_table INT NOT NULL DEFAULT 4;
