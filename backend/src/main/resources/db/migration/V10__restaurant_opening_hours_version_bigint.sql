-- Phase 3 fix: align `restaurant_opening_hours.version` with the project-wide convention
-- (BIGINT NOT NULL DEFAULT 0, matching JPA `@Version private Long version` used by every other
-- aggregate — see V4/V5/V6 and schema.md §1.4 "Audit columns"). V8 shipped it as INT, which
-- caused Hibernate 7 schema validation to fail: "wrong column type ... found [int], but expecting
-- [bigint]". Forward-only remediation.

ALTER TABLE restaurant_opening_hours
    MODIFY COLUMN version BIGINT NOT NULL DEFAULT 0;
