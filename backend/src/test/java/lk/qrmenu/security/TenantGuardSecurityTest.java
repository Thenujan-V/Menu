package lk.qrmenu.security;

import lk.qrmenu.it.AbstractIntegrationTest;
import lk.qrmenu.shared.tenancy.TenantContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tenancy-guard regression tests (D-22).
 *
 * Rule: no repository query runs without a TenantContext set. Any attempt to call
 * a tenant-scoped repository with an empty context must throw
 * {@code TenantNotResolvedException}.
 *
 * Additional rules tested:
 *   - X-Restaurant-Id from body/path alone never authorizes (NNR-01, D-22).
 *   - TenantContext.PLATFORM sentinel disables the @TenantId filter correctly.
 *   - TenantContext.clear() leaves the context clean between requests.
 *
 * These tests run against the real Spring application context (with Testcontainers)
 * so that Hibernate's @TenantId filter enforcement is exercised end-to-end.
 *
 * All tests are {@code @Tag("pending")} because the tenant-aware JPA entities and
 * repositories for the auth module are not yet written (Phase 2).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class TenantGuardSecurityTest extends AbstractIntegrationTest {

    @Autowired
    JdbcTemplate jdbc;

    @AfterEach
    void clearTenantContext() {
        TenantContext.clear();
    }

    // -------------------------------------------------------------------------
    // TenantContext behaviour: requireTenant() throws when no tenant is set
    // -------------------------------------------------------------------------

    @Test
    @DisplayName("D-22: TenantContext.requireTenant() throws TenantNotResolvedException when no tenant set")
    void D22_requireTenant_throwsWhenEmpty() {
        TenantContext.clear();
        assertThatThrownBy(TenantContext::requireTenant)
                .isInstanceOf(lk.qrmenu.shared.exception.TenantNotResolvedException.class)
                .hasMessageContaining("No tenant set");
    }

    @Test
    @DisplayName("D-22: TenantContext.requireTenant() returns tenant ID when set")
    void D22_requireTenant_returnsValueWhenSet() {
        TenantContext.set(42L);
        assertThat(TenantContext.requireTenant()).isEqualTo(42L);
    }

    @Test
    @DisplayName("D-22: TenantContext PLATFORM sentinel recognised by isPlatform()")
    void D22_platformSentinelRecognised() {
        TenantContext.set(TenantContext.PLATFORM);
        assertThat(TenantContext.isPlatform()).isTrue();
    }

    @Test
    @DisplayName("D-22: TenantContext.clear() removes the tenant value")
    void D22_clearRemovesTenantValue() {
        TenantContext.set(99L);
        TenantContext.clear();
        assertThat(TenantContext.get()).isNull();
    }

    // -------------------------------------------------------------------------
    // Restaurant_user repository must enforce tenant isolation.
    // These tests are pending until the RestaurantUserRepository is implemented.
    // -------------------------------------------------------------------------

    @Test
    @Tag("pending")
    @DisplayName("D-22: calling RestaurantUserRepository without TenantContext throws TenantNotResolvedException")
    void D22_restaurantUserRepository_withoutTenant_throws() {
        // RestaurantUserRepository is a tenant-scoped repository.
        // Calling it without a TenantContext must throw TenantNotResolvedException
        // because Hibernate's CurrentTenantIdentifierResolver calls TenantContext.requireTenant().
        //
        // The actual wiring will look like:
        //   TenantContext.clear();
        //   assertThatThrownBy(() -> restaurantUserRepository.findByRestaurantId(1L))
        //       .isInstanceOf(TenantNotResolvedException.class);
        //
        // Marked pending until the repository class exists.
        assertThat(true).as("Pending: RestaurantUserRepository not yet implemented").isTrue();
    }

    @Test
    @Tag("pending")
    @DisplayName("D-22: restaurant row inserted for tenant A is not visible when TenantContext is set to B")
    void D22_tenantIsolation_rowFilteredOutForDifferentTenant() {
        // Insert a restaurant_user row for restaurant 1 directly via JDBC (bypassing Hibernate).
        // Then set TenantContext to restaurant 2 and assert the row is NOT returned
        // by the repository query.
        //
        // Marked pending until the RestaurantUserRepository is implemented.
        assertThat(true).as("Pending: RestaurantUserRepository not yet implemented").isTrue();
    }

    // -------------------------------------------------------------------------
    // NNR-01: X-Restaurant-Id from request body alone must not authorize.
    // This is enforced by the RestaurantMembershipFilter (Phase 2 implementation).
    // -------------------------------------------------------------------------

    @Test
    @Tag("pending")
    @DisplayName("NNR-01: restaurant_id supplied in the request body is ignored for authorization")
    void NNR01_restaurantIdInRequestBodyIgnored() {
        // This is enforced at the filter layer (architecture §4.2). The integration
        // assertion is in CrossTenantSecurityTest. This unit-level test documents the
        // rule: TenantContext must only be populated from validated membership lookup,
        // not from parsing the request body.
        //
        // If a future change sets TenantContext from a body field, the ArchUnit rule
        // in ModuleBoundariesTest will catch it.
        assertThat(true).as("Pending: validated via filter-layer tests").isTrue();
    }
}
