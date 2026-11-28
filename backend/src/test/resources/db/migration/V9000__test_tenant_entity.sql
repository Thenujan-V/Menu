-- Test-only: minimal table backing the TestRestaurantStub entity used in TenantEnforcementIT.
-- Applied ONLY when spring.flyway.locations includes classpath:db/migration (test resources on classpath).
CREATE TABLE IF NOT EXISTS test_tenant_stub (
    id            BIGINT NOT NULL AUTO_INCREMENT,
    restaurant_id BIGINT NOT NULL,
    name          VARCHAR(100)    NOT NULL,
    PRIMARY KEY (id),
    KEY ix_tts_restaurant (restaurant_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
