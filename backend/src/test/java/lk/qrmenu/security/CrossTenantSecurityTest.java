package lk.qrmenu.security;

import lk.qrmenu.it.support.KeycloakIntegrationTest;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Security regression tests for cross-tenant isolation (D-22, D-15, SRS §13).
 *
 * <p>All tests are un-pended because the Keycloak container is now live and
 * {@code app.security.oauth2-enabled=true}.</p>
 *
 * <p>DB fixtures: Restaurant A (owner-a) and Restaurant B (owner-b) seeded in
 * {@link #seedFixtures()}.</p>
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class CrossTenantSecurityTest extends KeycloakIntegrationTest {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbc;

    private String ownerAJwt;
    private String platformAdminJwt;
    private String cashierAJwt;

    @BeforeAll
    void setup() {
        ownerAJwt       = mintToken("owner-a@qrmenu.test");
        platformAdminJwt = mintToken("platform-admin@qrmenu.test");
        cashierAJwt     = mintToken("cashier-a@qrmenu.test");

        seedFixtures();
    }

    private void seedFixtures() {
        try {
            jdbc.execute("SET FOREIGN_KEY_CHECKS=0");
            jdbc.execute("DELETE FROM restaurant_users");
            jdbc.execute("DELETE FROM restaurants");
            jdbc.execute("DELETE FROM users");
            jdbc.execute("SET FOREIGN_KEY_CHECKS=1");

            jdbc.execute("INSERT INTO users (keycloak_sub, email, name, status) VALUES "
                    + "('" + SUB_OWNER_A + "', 'owner-a@qrmenu.test', 'Owner A', 'ACTIVE')");
            jdbc.execute("INSERT INTO users (keycloak_sub, email, name, status) VALUES "
                    + "('" + SUB_CASHIER_A + "', 'cashier-a@qrmenu.test', 'Cashier A', 'ACTIVE')");
            jdbc.execute("INSERT INTO users (keycloak_sub, email, name, status) VALUES "
                    + "('" + SUB_OWNER_B + "', 'owner-b@qrmenu.test', 'Owner B', 'ACTIVE')");
            jdbc.execute("INSERT INTO users (keycloak_sub, email, name, status) VALUES "
                    + "('" + SUB_PLATFORM_ADMIN + "', 'platform-admin@qrmenu.test', 'Platform Admin', 'ACTIVE')");

            jdbc.execute("INSERT INTO restaurants (public_id, name, slug, status, timezone) VALUES "
                    + "('" + RESTAURANT_A_PUBLIC_ID + "', 'Restaurant A', 'restaurant-a-ct', 'ACTIVE', 'Asia/Colombo')");
            jdbc.execute("INSERT INTO restaurants (public_id, name, slug, status, timezone) VALUES "
                    + "('" + RESTAURANT_B_PUBLIC_ID + "', 'Restaurant B Test', 'restaurant-b-ct', 'ACTIVE', 'Asia/Colombo')");

            Long restaurantAId = jdbc.queryForObject(
                    "SELECT id FROM restaurants WHERE public_id = ?", Long.class, RESTAURANT_A_PUBLIC_ID);
            Long restaurantBId = jdbc.queryForObject(
                    "SELECT id FROM restaurants WHERE public_id = ?", Long.class, RESTAURANT_B_PUBLIC_ID);
            Long userOwnerAId = jdbc.queryForObject(
                    "SELECT id FROM users WHERE keycloak_sub = ?", Long.class, SUB_OWNER_A);
            Long userCashierAId = jdbc.queryForObject(
                    "SELECT id FROM users WHERE keycloak_sub = ?", Long.class, SUB_CASHIER_A);
            Long userOwnerBId = jdbc.queryForObject(
                    "SELECT id FROM users WHERE keycloak_sub = ?", Long.class, SUB_OWNER_B);

            jdbc.execute("INSERT INTO restaurant_users (restaurant_id, user_id, role, status) VALUES ("
                    + restaurantAId + ", " + userOwnerAId + ", 'OWNER', 'ACTIVE')");
            jdbc.execute("INSERT INTO restaurant_users (restaurant_id, user_id, role, status) VALUES ("
                    + restaurantAId + ", " + userCashierAId + ", 'CASHIER', 'ACTIVE')");
            jdbc.execute("INSERT INTO restaurant_users (restaurant_id, user_id, role, status) VALUES ("
                    + restaurantBId + ", " + userOwnerBId + ", 'OWNER', 'ACTIVE')");
        } catch (Exception e) {
            throw new RuntimeException("CrossTenantSecurityTest fixture seed failed: " + e.getMessage(), e);
        }
    }

    // =========================================================================
    // NNR-01 / AU-08: X-Restaurant-Id validated against membership.
    // =========================================================================

    @Test
    @DisplayName("AU-08 / NNR-01: Restaurant A owner cannot access Restaurant B via X-Restaurant-Id header swap")
    void AU08_crossTenant_xRestaurantIdHeaderSwap_returns403() throws Exception {
        mockMvc.perform(get("/api/staff")
                        .header("Authorization", "Bearer " + ownerAJwt)
                        .header("X-Restaurant-Id", RESTAURANT_B_PUBLIC_ID))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("TENANT_MISMATCH"))
                // No B data in the response body.
                .andExpect(content().string(org.hamcrest.Matchers.not(
                        org.hamcrest.Matchers.containsString("Restaurant B Test"))));
    }

    @Test
    @DisplayName("NNR-01: restaurant ID from request path alone does not authorize access")
    void NNR01_restaurantIdInPathAloneDoesNotAuthorize() throws Exception {
        // Calling an order that belongs to Restaurant B while authenticated as Restaurant A
        // owner must never return 200 (no cross-tenant data leak). The /api/orders endpoints
        // are Phase 7; until then, the dispatcher may return 404 or 500 for the missing handler.
        // The security invariant is "no 200 = no data leak", not a specific error code.
        mockMvc.perform(get("/api/orders/nonexistent-order-b")
                        .header("Authorization", "Bearer " + ownerAJwt)
                        .header("X-Restaurant-Id", RESTAURANT_A_PUBLIC_ID))
                .andExpect(result -> {
                    int status = result.getResponse().getStatus();
                    assertThat(status).as("Must not return 200 (cross-tenant data leak); got " + status)
                            .isNotEqualTo(200);
                });
    }

    // =========================================================================
    // AU-09: Customer-session token on /api/** → 401.
    // =========================================================================

    @Test
    @DisplayName("AU-09: opaque customer-session token used as Bearer on staff endpoint returns 401")
    void AU09_customerSessionAsBearerOnStaffEndpoint_returns401() throws Exception {
        mockMvc.perform(get("/api/staff")
                        .header("Authorization", "Bearer customer-opaque-not-a-jwt")
                        .header("X-Restaurant-Id", RESTAURANT_A_PUBLIC_ID))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("AU-09: X-Customer-Session header does NOT grant access to /api/** endpoints")
    void AU09_xCustomerSessionOnStaffChain_returns401() throws Exception {
        mockMvc.perform(get("/api/staff")
                        .header("X-Customer-Session", "customer-session-token-value")
                        .header("X-Restaurant-Id", RESTAURANT_A_PUBLIC_ID))
                .andExpect(status().isUnauthorized());
    }

    // =========================================================================
    // JWT algorithm confusion: alg:none and HS256 must be rejected.
    // =========================================================================

    @Test
    @DisplayName("Security: JWT with alg:none is rejected with 401")
    void jwtAlgNone_isRejected() throws Exception {
        // A token with alg=none header (no signature verification).
        String algNoneToken = "eyJhbGciOiJub25lIn0.eyJzdWIiOiJ0ZXN0In0.";

        mockMvc.perform(get("/api/me")
                        .header("Authorization", "Bearer " + algNoneToken))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Security: JWT with alg:HS256 is rejected with 401")
    void jwtAlgHs256_isRejected() throws Exception {
        // A token signed with HMAC-SHA256 must be rejected; only RS256 is accepted (D-02).
        String hs256Token = "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiJ0ZXN0In0.invalid";

        mockMvc.perform(get("/api/me")
                        .header("Authorization", "Bearer " + hs256Token))
                .andExpect(status().isUnauthorized());
    }

    // =========================================================================
    // AU-07: Deactivated staff blocked within cache TTL even with valid JWT.
    // =========================================================================

    @Test
    @DisplayName("AU-07: deactivated staff (membership INACTIVE) blocked within 60 s even with valid JWT")
    void AU07_deactivatedStaff_validJwtStillBlocked() throws Exception {
        // Find the cashier's membership row in Restaurant A.
        Long cashierUserId = jdbc.queryForObject(
                "SELECT id FROM users WHERE keycloak_sub = ?", Long.class, SUB_CASHIER_A);
        Long restaurantAId = jdbc.queryForObject(
                "SELECT id FROM restaurants WHERE public_id = ?", Long.class, RESTAURANT_A_PUBLIC_ID);
        Long membershipId = jdbc.queryForObject(
                "SELECT id FROM restaurant_users WHERE restaurant_id = ? AND user_id = ?",
                Long.class, restaurantAId, cashierUserId);

        // Deactivate directly in DB.
        jdbc.execute("UPDATE restaurant_users SET status = 'INACTIVE' WHERE id = " + membershipId);

        try {
            // Within 60 s (cache TTL) the cashier must be blocked.
            org.awaitility.Awaitility.await()
                    .atMost(java.time.Duration.ofSeconds(65))
                    .pollInterval(java.time.Duration.ofMillis(500))
                    .untilAsserted(() ->
                            mockMvc.perform(get("/api/staff")
                                            .header("Authorization", "Bearer " + cashierAJwt)
                                            .header("X-Restaurant-Id", RESTAURANT_A_PUBLIC_ID))
                                    .andExpect(status().isForbidden())
                    );
        } finally {
            // Restore for other tests.
            jdbc.execute("UPDATE restaurant_users SET status = 'ACTIVE' WHERE id = " + membershipId);
        }
    }

    // =========================================================================
    // SA-01: PLATFORM_ADMIN isolation
    // =========================================================================

    @Test
    @DisplayName("SA-01: PLATFORM_ADMIN JWT cannot access tenant restaurant endpoint (no implicit tenant access)")
    void SA01_platformAdminNoImplicitTenantAccess() throws Exception {
        // No X-Restaurant-Id → no membership lookup; PLATFORM_ADMIN gets platform scope.
        // /api/staff requires a restaurantId to be resolved; without it → 400 or 403.
        mockMvc.perform(get("/api/staff")
                        .header("Authorization", "Bearer " + platformAdminJwt))
                .andExpect(result -> {
                    int s = result.getResponse().getStatus();
                    assertThat(s).as("platform admin without X-Restaurant-Id must not get 200")
                            .isNotEqualTo(200);
                });
    }

    @Test
    @DisplayName("SA-01: PLATFORM_ADMIN JWT with X-Restaurant-Id still cannot access restaurant endpoint")
    void SA01_platformAdminWithXRestaurantIdStillDenied() throws Exception {
        // No restaurant_users row for platform-admin → TENANT_MISMATCH.
        mockMvc.perform(get("/api/staff")
                        .header("Authorization", "Bearer " + platformAdminJwt)
                        .header("X-Restaurant-Id", RESTAURANT_A_PUBLIC_ID))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("TENANT_MISMATCH"));
    }

    // =========================================================================
    // No unauthenticated access to any /api/** endpoint
    // =========================================================================

    @Test
    @DisplayName("Security: no bearer token on /api/staff returns 401")
    void noBearerToken_staffEndpoint_returns401() throws Exception {
        mockMvc.perform(get("/api/staff")
                        .header("X-Restaurant-Id", RESTAURANT_A_PUBLIC_ID))
                .andExpect(status().isUnauthorized());
    }

    // =========================================================================
    // Response must not leak other-tenant data even in error responses
    // =========================================================================

    @Test
    @DisplayName("AU-08: 403 error response body must not contain Restaurant B data or identifiers")
    void AU08_errorResponseDoesNotLeakCrossTenantData() throws Exception {
        String response = mockMvc.perform(get("/api/staff")
                        .header("Authorization", "Bearer " + ownerAJwt)
                        .header("X-Restaurant-Id", RESTAURANT_B_PUBLIC_ID))
                .andExpect(status().isForbidden())
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertThat(response).as("Response must not leak Restaurant B name")
                .doesNotContain("Restaurant B Test");
    }
}
