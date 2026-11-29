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
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Authentication and RBAC security regression tests for Phase 2.
 *
 * <p>Tests are un-pended now that the Keycloak container is live and
 * {@code app.security.oauth2-enabled=true}.</p>
 *
 * <p>Covers:
 * <ul>
 *   <li>Role-escalation: CASHIER cannot call MANAGER/OWNER endpoints (AU-05).</li>
 *   <li>MANAGER cannot create equal or higher roles (AU-06, AC9).</li>
 *   <li>Customer-session token on staff endpoints → 401 (AU-09).</li>
 *   <li>No unauthenticated access to any secured endpoint.</li>
 *   <li>No password endpoints on the backend (D-20).</li>
 *   <li>Log inspection: registration response must not echo the submitted password (NNR-11).</li>
 * </ul>
 * </p>
 *
 * <p>DB fixtures: Restaurant A with owner, manager, cashier, kitchen seeded in
 * {@link #seedFixtures()}.</p>
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class AuthSecurityTest extends KeycloakIntegrationTest {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbc;

    private String ownerJwt;
    private String managerJwt;
    private String cashierJwt;
    private String kitchenJwt;
    private Long ownerStaffId;

    @BeforeAll
    void setup() {
        ownerJwt   = mintToken("owner-a@qrmenu.test");
        managerJwt = mintToken("manager-a@qrmenu.test");
        cashierJwt = mintToken("cashier-a@qrmenu.test");
        kitchenJwt = mintToken("kitchen-a@qrmenu.test");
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
                    + "('" + SUB_MANAGER_A + "', 'manager-a@qrmenu.test', 'Manager A', 'ACTIVE')");
            jdbc.execute("INSERT INTO users (keycloak_sub, email, name, status) VALUES "
                    + "('" + SUB_CASHIER_A + "', 'cashier-a@qrmenu.test', 'Cashier A', 'ACTIVE')");
            jdbc.execute("INSERT INTO users (keycloak_sub, email, name, status) VALUES "
                    + "('" + SUB_KITCHEN_A + "', 'kitchen-a@qrmenu.test', 'Kitchen A', 'ACTIVE')");

            jdbc.execute("INSERT INTO restaurants (public_id, name, slug, status, timezone) VALUES "
                    + "('" + RESTAURANT_A_PUBLIC_ID + "', 'Restaurant A', 'restaurant-a-auth', 'ACTIVE', 'Asia/Colombo')");

            Long restaurantAId = jdbc.queryForObject(
                    "SELECT id FROM restaurants WHERE public_id = ?", Long.class, RESTAURANT_A_PUBLIC_ID);
            Long userOwnerAId = jdbc.queryForObject(
                    "SELECT id FROM users WHERE keycloak_sub = ?", Long.class, SUB_OWNER_A);
            Long userManagerAId = jdbc.queryForObject(
                    "SELECT id FROM users WHERE keycloak_sub = ?", Long.class, SUB_MANAGER_A);
            Long userCashierAId = jdbc.queryForObject(
                    "SELECT id FROM users WHERE keycloak_sub = ?", Long.class, SUB_CASHIER_A);
            Long userKitchenAId = jdbc.queryForObject(
                    "SELECT id FROM users WHERE keycloak_sub = ?", Long.class, SUB_KITCHEN_A);

            jdbc.execute("INSERT INTO restaurant_users (restaurant_id, user_id, role, status) VALUES ("
                    + restaurantAId + ", " + userOwnerAId + ", 'OWNER', 'ACTIVE')");
            jdbc.execute("INSERT INTO restaurant_users (restaurant_id, user_id, role, status) VALUES ("
                    + restaurantAId + ", " + userManagerAId + ", 'MANAGER', 'ACTIVE')");
            jdbc.execute("INSERT INTO restaurant_users (restaurant_id, user_id, role, status) VALUES ("
                    + restaurantAId + ", " + userCashierAId + ", 'CASHIER', 'ACTIVE')");
            jdbc.execute("INSERT INTO restaurant_users (restaurant_id, user_id, role, status) VALUES ("
                    + restaurantAId + ", " + userKitchenAId + ", 'KITCHEN', 'ACTIVE')");

            ownerStaffId = jdbc.queryForObject(
                    "SELECT id FROM restaurant_users WHERE restaurant_id = ? AND user_id = ?",
                    Long.class, restaurantAId, userOwnerAId);

        } catch (Exception e) {
            throw new RuntimeException("AuthSecurityTest fixture seed failed: " + e.getMessage(), e);
        }
    }

    // =========================================================================
    // Role escalation: CASHIER cannot call MANAGER/OWNER-only endpoints
    // =========================================================================

    @Test
    @DisplayName("AU-05: CASHIER cannot POST /api/staff (manager-only endpoint)")
    void AU05_cashierCannotInviteStaff() throws Exception {
        mockMvc.perform(post("/api/staff")
                        .header("Authorization", "Bearer " + cashierJwt)
                        .header("X-Restaurant-Id", RESTAURANT_A_PUBLIC_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"displayName\":\"Test\",\"email\":\"t-" + UUID.randomUUID() + "@test.com\",\"role\":\"CASHIER\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ROLE_INSUFFICIENT"));
    }

    @Test
    @DisplayName("AU-05: CASHIER cannot PATCH /api/staff/{id} (manager-only)")
    void AU05_cashierCannotUpdateStaff() throws Exception {
        mockMvc.perform(patch("/api/staff/" + ownerStaffId)
                        .header("Authorization", "Bearer " + cashierJwt)
                        .header("X-Restaurant-Id", RESTAURANT_A_PUBLIC_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"DISABLED\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ROLE_INSUFFICIENT"));
    }

    @Test
    @DisplayName("AU-05: KITCHEN cannot POST /api/orders/{id}/accept")
    void AU05_kitchenCannotAcceptOrder() throws Exception {
        mockMvc.perform(post("/api/orders/nonexistent/accept")
                        .header("Authorization", "Bearer " + kitchenJwt)
                        .header("X-Restaurant-Id", RESTAURANT_A_PUBLIC_ID))
                .andExpect(result -> {
                    int s = result.getResponse().getStatus();
                    assertThat(s).as("KITCHEN must NOT get 200 on accept order").isNotEqualTo(200);
                });
    }

    @Test
    @DisplayName("AU-05: KITCHEN can read its own orders (GET /api/staff is accessible to KITCHEN)")
    void AU05_kitchenCanReadStaff() throws Exception {
        // KITCHEN is an ACTIVE member of Restaurant A. GET /api/staff is not role-restricted
        // in the StaffController (list just requires auth + membership). This verifies that
        // KITCHEN does not have a blanket deny on all endpoints.
        mockMvc.perform(get("/api/staff")
                        .header("Authorization", "Bearer " + kitchenJwt)
                        .header("X-Restaurant-Id", RESTAURANT_A_PUBLIC_ID))
                .andExpect(status().isOk());
    }

    // =========================================================================
    // Role escalation: MANAGER cannot create equal or higher roles (AU-06, AC9)
    // =========================================================================

    @Test
    @DisplayName("AU-06: MANAGER creating OWNER role returns 403 ROLE_ESCALATION")
    void AU06_managerCannotCreateOwner() throws Exception {
        mockMvc.perform(post("/api/staff")
                        .header("Authorization", "Bearer " + managerJwt)
                        .header("X-Restaurant-Id", RESTAURANT_A_PUBLIC_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"displayName\":\"Attempted\",\"email\":\"att-" + UUID.randomUUID() + "@test.com\",\"role\":\"OWNER\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ROLE_ESCALATION"));
    }

    @Test
    @DisplayName("AU-06: MANAGER creating MANAGER role returns 403 ROLE_ESCALATION")
    void AU06_managerCannotCreateManager() throws Exception {
        mockMvc.perform(post("/api/staff")
                        .header("Authorization", "Bearer " + managerJwt)
                        .header("X-Restaurant-Id", RESTAURANT_A_PUBLIC_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"displayName\":\"Attempted\",\"email\":\"att2-" + UUID.randomUUID() + "@test.com\",\"role\":\"MANAGER\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ROLE_ESCALATION"));
    }

    @Test
    @Tag("pending")
    @DisplayName("AU-06: MANAGER can create CASHIER (lower role) — this must succeed (pending: requires KC user creation)")
    void AU06_managerCanCreateCashier() throws Exception {
        // This requires the real KeycloakRestClientIdentityProvider to create a Keycloak user.
        // The test realm has qrmenu-backend service account with manage-users scope, but
        // the StaffService.invite() path creates a Keycloak user AND inserts DB rows.
        // The invite flow needs an email that does not already exist in Keycloak.
        // Currently we cannot inject the KC admin assertion easily here without resetting KC state.
        // Track as FINDING-004: add a @BeforeEach hook that cleans up Keycloak-created users.
        assertThat(true).isTrue(); // placeholder
    }

    @Test
    @Tag("pending")
    @DisplayName("AU-06: MANAGER can create KITCHEN (lower role) — this must succeed (pending: requires KC user creation)")
    void AU06_managerCanCreateKitchen() throws Exception {
        // Same as above. Pending until FINDING-004 is resolved.
        assertThat(true).isTrue(); // placeholder
    }

    // =========================================================================
    // Last-owner guard (AU-06, AC9)
    // =========================================================================

    @Test
    @DisplayName("AU-06: OWNER cannot DELETE /api/staff/{id} when that is the last OWNER")
    void AU06_ownerCannotRemoveLastOwner() throws Exception {
        mockMvc.perform(delete("/api/staff/" + ownerStaffId)
                        .header("Authorization", "Bearer " + ownerJwt)
                        .header("X-Restaurant-Id", RESTAURANT_A_PUBLIC_ID))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("LAST_OWNER"));
    }

    // =========================================================================
    // No password endpoints on the backend (D-20)
    // =========================================================================

    @Test
    @DisplayName("D-20: /api/auth/login is not a permit-all endpoint on the backend (Keycloak-hosted)")
    void D20_loginEndpointDoesNotExist() throws Exception {
        // D-20: there is no unauthenticated login endpoint. With oauth2-enabled=true, any
        // non-permit-all path returns 401 (security runs before dispatcher mapping), which
        // is exactly what we need to prove: login is not handled here.
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"x@x.com\",\"password\":\"x\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("D-20: /api/auth/reset-password is not a permit-all endpoint on the backend")
    void D20_resetPasswordEndpointDoesNotExist() throws Exception {
        mockMvc.perform(post("/api/auth/reset-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"x@x.com\"}"))
                .andExpect(status().isUnauthorized());
    }

    // =========================================================================
    // Subscription gating (D-13)
    // =========================================================================

    @Test
    @Tag("pending")
    @DisplayName("D-13: ordering endpoint returns 403 ORDERING_NOT_SUBSCRIBED when subscription is EXPIRED (pending: Phase 7)")
    void D13_expiredOrderingSubscriptionBlocks() throws Exception {
        // The subscriptions table and the subscription-gating filter are Phase 10 concerns.
        // This test is kept pending until that phase is implemented.
        assertThat(true).isTrue(); // placeholder
    }

    // =========================================================================
    // NNR-11: Sensitive values must not appear in responses.
    // =========================================================================

    @Test
    @DisplayName("NNR-11: registration response does not contain the submitted password")
    void NNR11_registrationResponseDoesNotContainPassword() throws Exception {
        // Registration endpoint is permit-all.
        String response = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ownerName\":\"T\",\"email\":\"pw-check-" + UUID.randomUUID() + "@test.com\","
                                + "\"password\":\"SuperSecret123!\",\"restaurantName\":\"R " + UUID.randomUUID() + "\","
                                + "\"phone\":\"+94771234001\",\"address\":\"A\"}"))
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertThat(response).as("Response must not echo the submitted password")
                .doesNotContain("SuperSecret123!");
    }
}
