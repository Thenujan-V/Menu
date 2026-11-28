package lk.qrmenu.it.shared.tenancy;

import lk.qrmenu.it.AbstractIntegrationTest;
import lk.qrmenu.shared.exception.TenantNotResolvedException;
import lk.qrmenu.shared.tenancy.TenantContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * AC3 — Hibernate @TenantId guard integration test.
 *
 * Verifies that:
 * - Persisting a @TenantId entity without TenantContext set throws TenantNotResolvedException.
 * - With a tenant set, insert + load succeeds and the restaurant_id is set.
 * - With a different tenant, the row is filtered out (tenant isolation).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class TenantEnforcementIT extends AbstractIntegrationTest {

    @Autowired
    TestTenantStubRepository repo;

    @Autowired
    TransactionTemplate txTemplate;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @BeforeEach
    void setUp() {
        TenantContext.clear();
        // Clean table between tests (JDBC bypass to avoid tenant-context requirement)
        jdbcTemplate.execute("DELETE FROM test_tenant_stub");
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    // -----------------------------------------------------------------------
    // AC3a — persist without tenant → TenantNotResolvedException
    // -----------------------------------------------------------------------

    @Test
    @DisplayName("AC3 - no tenant set -> TenantNotResolvedException on @TenantId entity persist")
    void AC3_noTenantSet_throwsTenantNotResolvedException() {
        TenantContext.clear(); // guarantee: no tenant

        assertThatThrownBy(() ->
                txTemplate.execute(status -> {
                    // Attempt to persist a @TenantId entity with no tenant in context
                    return repo.save(new TestTenantStub("should-fail"));
                })
        ).satisfies(ex -> {
            // TenantNotResolvedException may be wrapped by Spring in a RuntimeException
            Throwable cause = ex;
            boolean found = false;
            while (cause != null) {
                if (cause instanceof TenantNotResolvedException) {
                    found = true;
                    break;
                }
                cause = cause.getCause();
            }
            assertThat(found)
                    .as("Expected TenantNotResolvedException in exception chain, got: %s", ex)
                    .isTrue();
        });
    }

    // -----------------------------------------------------------------------
    // AC3b — with tenant set → persist and load succeed
    // -----------------------------------------------------------------------

    @Test
    @DisplayName("AC3 - tenant set -> persist and load succeed with correct restaurant_id")
    void AC3_tenantSet_insertAndLoadSucceed() {
        Long[] savedId = new Long[1];

        txTemplate.execute(status -> {
            TenantContext.set(1L);
            TestTenantStub stub = new TestTenantStub("widget-A");
            TestTenantStub saved = repo.save(stub);
            savedId[0] = saved.getId();
            return null;
        });

        txTemplate.execute(status -> {
            TenantContext.set(1L);
            TestTenantStub found = repo.findById(savedId[0]).orElse(null);
            assertThat(found).isNotNull();
            assertThat(found.getName()).isEqualTo("widget-A");
            assertThat(found.getRestaurantId()).isEqualTo(1L);
            return null;
        });
    }

    // -----------------------------------------------------------------------
    // AC3c — different tenant → row filtered out
    // -----------------------------------------------------------------------

    @Test
    @DisplayName("AC3 - different tenant -> row filtered out (tenant isolation)")
    void AC3_differentTenant_rowFilteredOut() {
        // Insert as tenant 10
        txTemplate.execute(status -> {
            TenantContext.set(10L);
            repo.save(new TestTenantStub("for-tenant-10"));
            return null;
        });

        // Verify row exists in DB (bypass tenant filter via JDBC)
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM test_tenant_stub WHERE restaurant_id = 10", Integer.class);
        assertThat(count).isEqualTo(1);

        // Query as tenant 20 — must see zero rows (tenant discriminator filters it)
        txTemplate.execute(status -> {
            TenantContext.set(20L);
            List<TestTenantStub> results = repo.findAll();
            assertThat(results).isEmpty();
            return null;
        });

        // Query as tenant 10 — must see the row
        txTemplate.execute(status -> {
            TenantContext.set(10L);
            List<TestTenantStub> results = repo.findAll();
            assertThat(results).hasSize(1);
            assertThat(results.get(0).getName()).isEqualTo("for-tenant-10");
            return null;
        });
    }
}
