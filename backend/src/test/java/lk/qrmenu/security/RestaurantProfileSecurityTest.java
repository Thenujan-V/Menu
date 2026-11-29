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

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Phase 3 security regression tests for the restaurant profile endpoints.
 *
 * <p>Covers:</p>
 * <ul>
 *   <li>AC6 (feature 03): cross-tenant isolation — Restaurant B's owner cannot read or modify
 *       Restaurant A's profile, opening hours, slug or publish state via any header trick
 *       (D-22, D-15, SRS §13).</li>
 *   <li>WAITER-role attempt on mutation endpoints.</li>
 *   <li>JWT with WAITER role attempting profile mutation.</li>
 *   <li>TenantContext enforcement via X-Restaurant-Id tampering.</li>
 * </ul>
 *
 * <p>All tests are {@link Tag @Tag("pending")} until the Phase-3 endpoints exist.</p>
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class RestaurantProfileSecurityTest extends KeycloakIntegrationTest {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbc;

    private String ownerAJwt;
    private String ownerBJwt;
    private String cashierAJwt;

    private Long restaurantAId;
    private Long restaurantBId;

    @BeforeAll
    void setup() {
        ownerAJwt   = mintToken("owner-a@qrmenu.test");
        ownerBJwt   = mintToken("owner-b@qrmenu.test");
        cashierAJwt = mintToken("cashier-a@qrmenu.test");
        seedFixtures();
    }

    private void seedFixtures() {
        try {
            jdbc.execute("SET FOREIGN_KEY_CHECKS=0");
            jdbc.execute("DELETE FROM restaurant_opening_hours");
            jdbc.execute("DELETE FROM restaurant_slug_history");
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

            jdbc.execute("INSERT INTO restaurants (public_id, name, slug, status, timezone) VALUES "
                    + "('" + RESTAURANT_A_PUBLIC_ID + "', 'Restaurant A', 'rest-a-sec', 'ACTIVE', 'Asia/Colombo')");
            jdbc.execute("INSERT INTO restaurants (public_id, name, slug, status, timezone) VALUES "
                    + "('" + RESTAURANT_B_PUBLIC_ID + "', 'Restaurant B', 'rest-b-sec', 'ACTIVE', 'Asia/Colombo')");

            restaurantAId = jdbc.queryForObject(
                    "SELECT id FROM restaurants WHERE public_id = ?", Long.class, RESTAURANT_A_PUBLIC_ID);
            restaurantBId = jdbc.queryForObject(
                    "SELECT id FROM restaurants WHERE public_id = ?", Long.class, RESTAURANT_B_PUBLIC_ID);

            Long ownerAId   = jdbc.queryForObject("SELECT id FROM users WHERE keycloak_sub = ?", Long.class, SUB_OWNER_A);
            Long cashierAId = jdbc.queryForObject("SELECT id FROM users WHERE keycloak_sub = ?", Long.class, SUB_CASHIER_A);
            Long ownerBId   = jdbc.queryForObject("SELECT id FROM users WHERE keycloak_sub = ?", Long.class, SUB_OWNER_B);

            jdbc.execute("INSERT INTO restaurant_users (restaurant_id, user_id, role, status) VALUES ("
                    + restaurantAId + ", " + ownerAId + ", 'OWNER', 'ACTIVE')");
            jdbc.execute("INSERT INTO restaurant_users (restaurant_id, user_id, role, status) VALUES ("
                    + restaurantAId + ", " + cashierAId + ", 'CASHIER', 'ACTIVE')");
            jdbc.execute("INSERT INTO restaurant_users (restaurant_id, user_id, role, status) VALUES ("
                    + restaurantBId + ", " + ownerBId + ", 'OWNER', 'ACTIVE')");
        } catch (Exception e) {
            throw new RuntimeException("RestaurantProfileSecurityTest seed failed: " + e.getMessage(), e);
        }
    }

    // =========================================================================
    // AC6: Restaurant B owner cannot read Restaurant A's profile
    // =========================================================================

    @Test
    @Tag("pending")
    @DisplayName("AC6: Restaurant B owner cannot GET Restaurant A profile via X-Restaurant-Id tampering")
    void RestaurantA_cannotReadOrModifyRestaurantB_profile_getBlocked() throws Exception {
        mockMvc.perform(get("/api/restaurants/me")
                        .header("Authorization", "Bearer " + ownerBJwt)
                        .header("X-Restaurant-Id", RESTAURANT_A_PUBLIC_ID))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("TENANT_MISMATCH"))
                // Must not leak Restaurant A's data.
                .andExpect(content().string(org.hamcrest.Matchers.not(
                        org.hamcrest.Matchers.containsString("Restaurant A"))));
    }

    @Test
    @Tag("pending")
    @DisplayName("AC6: Restaurant B owner cannot PUT Restaurant A profile via X-Restaurant-Id tampering")
    void RestaurantA_cannotReadOrModifyRestaurantB_profile_putBlocked() throws Exception {
        String body = """
                {"name": "Hacked by B"}
                """;
        mockMvc.perform(put("/api/restaurants/me")
                        .header("Authorization", "Bearer " + ownerBJwt)
                        .header("X-Restaurant-Id", RESTAURANT_A_PUBLIC_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("TENANT_MISMATCH"));

        // Verify Restaurant A's name was not changed.
        String nameInDb = jdbc.queryForObject(
                "SELECT name FROM restaurants WHERE id = ?", String.class, restaurantAId);
        assertThat(nameInDb).as("Restaurant A name must not be mutated by Restaurant B's owner")
                .doesNotContain("Hacked by B");
    }

    @Test
    @Tag("pending")
    @DisplayName("AC6: Restaurant B owner cannot PUT Restaurant A opening hours via X-Restaurant-Id")
    void RestaurantA_cannotReadOrModifyRestaurantB_openingHours_putBlocked() throws Exception {
        String body = """
                {
                  "hours": [
                    {"dayOfWeek": 1, "opensAt": "08:00", "closesAt": "20:00", "crossesMidnight": false, "closed": false}
                  ]
                }
                """;
        mockMvc.perform(put("/api/restaurants/me/opening-hours")
                        .header("Authorization", "Bearer " + ownerBJwt)
                        .header("X-Restaurant-Id", RESTAURANT_A_PUBLIC_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("TENANT_MISMATCH"));

        // Restaurant A must have no opening hours inserted.
        Long count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM restaurant_opening_hours WHERE restaurant_id = ?",
                Long.class, restaurantAId);
        assertThat(count).as("Restaurant A opening hours must not be touched").isEqualTo(0);
    }

    @Test
    @Tag("pending")
    @DisplayName("AC6: Restaurant B owner cannot PUT Restaurant A slug via X-Restaurant-Id")
    void RestaurantA_cannotReadOrModifyRestaurantB_slug_putBlocked() throws Exception {
        mockMvc.perform(put("/api/restaurants/me/slug")
                        .header("Authorization", "Bearer " + ownerBJwt)
                        .header("X-Restaurant-Id", RESTAURANT_A_PUBLIC_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"slug\": \"stolen-slug\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("TENANT_MISMATCH"));

        // Slug must not have changed.
        String slugInDb = jdbc.queryForObject(
                "SELECT slug FROM restaurants WHERE id = ?", String.class, restaurantAId);
        assertThat(slugInDb).as("Restaurant A slug must not be changed").isEqualTo("rest-a-sec");
    }

    @Test
    @Tag("pending")
    @DisplayName("AC6: Restaurant B owner cannot publish Restaurant A via X-Restaurant-Id")
    void RestaurantA_cannotReadOrModifyRestaurantB_publish_blocked() throws Exception {
        mockMvc.perform(post("/api/restaurants/me/publish")
                        .header("Authorization", "Bearer " + ownerBJwt)
                        .header("X-Restaurant-Id", RESTAURANT_A_PUBLIC_ID))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("TENANT_MISMATCH"));

        // Restaurant A must still be unpublished.
        Long published = jdbc.queryForObject(
                "SELECT published FROM restaurants WHERE id = ?", Long.class, restaurantAId);
        assertThat(published).as("Restaurant A must remain unpublished").isEqualTo(0L);
    }

    // =========================================================================
    // X-Restaurant-Id tampering: TenantContext enforcement
    // =========================================================================

    @Test
    @Tag("pending")
    @DisplayName("Security: CASHIER using X-Restaurant-Id of Restaurant B cannot access B's profile (no membership)")
    void security_cashierA_cannotAccessRestaurantB_viaXRestaurantId() throws Exception {
        // cashier-a has no membership in Restaurant B.
        mockMvc.perform(get("/api/restaurants/me")
                        .header("Authorization", "Bearer " + cashierAJwt)
                        .header("X-Restaurant-Id", RESTAURANT_B_PUBLIC_ID))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("TENANT_MISMATCH"));
    }

    @Test
    @Tag("pending")
    @DisplayName("Security: CASHIER (WAITER-equivalent role) cannot mutate profile even within own restaurant")
    void security_cashierRole_cannotMutateProfile() throws Exception {
        String body = """
                {"name": "Cashier Mutation Attempt"}
                """;
        mockMvc.perform(put("/api/restaurants/me")
                        .header("Authorization", "Bearer " + cashierAJwt)
                        .header("X-Restaurant-Id", RESTAURANT_A_PUBLIC_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ROLE_INSUFFICIENT"));
    }

    @Test
    @Tag("pending")
    @DisplayName("Security: Unauthenticated request to PUT /api/restaurants/me returns 401")
    void security_unauthenticated_putProfile_returns401() throws Exception {
        mockMvc.perform(put("/api/restaurants/me")
                        .header("X-Restaurant-Id", RESTAURANT_A_PUBLIC_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"Anonymous Mutation\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @Tag("pending")
    @DisplayName("Security: Unauthenticated request to POST /api/restaurants/me/publish returns 401")
    void security_unauthenticated_publish_returns401() throws Exception {
        mockMvc.perform(post("/api/restaurants/me/publish")
                        .header("X-Restaurant-Id", RESTAURANT_A_PUBLIC_ID))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @Tag("pending")
    @DisplayName("Security: 403 response body for cross-tenant profile access must not leak Restaurant A data")
    void security_crossTenant_errorBodyDoesNotLeakRestaurantAData() throws Exception {
        String responseBody = mockMvc.perform(get("/api/restaurants/me")
                        .header("Authorization", "Bearer " + ownerBJwt)
                        .header("X-Restaurant-Id", RESTAURANT_A_PUBLIC_ID))
                .andExpect(status().isForbidden())
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertThat(responseBody).as("Error response must not leak Restaurant A name")
                .doesNotContain("Restaurant A");
        // Match the id only when it appears as a JSON field value or embedded reference, not
        // when the same digit coincidentally appears in a status code (403) or timestamp.
        assertThat(responseBody).as("Error response must not leak internal restaurant id")
                .doesNotContain("\"restaurantId\":" + restaurantAId)
                .doesNotContain("restaurant_id=" + restaurantAId)
                .doesNotContain(RESTAURANT_A_PUBLIC_ID);
    }

    // =========================================================================
    // DB-level constraint regression (from docs/db/handoff-phase-03.md §6)
    // These test the DB constraints directly — the backend must not bypass them.
    // =========================================================================

    @Test
    @DisplayName("DB constraint: service_charge_rate > 100 is rejected by CHECK constraint at DB level")
    void dbConstraint_serviceChargeRateOver100_rejectedByDb() {
        // Directly attempts a violating INSERT via JDBC to verify the DB-level CHECK fires.
        org.assertj.core.api.Assertions.assertThatThrownBy(() ->
                jdbc.execute("UPDATE restaurants SET service_charge_rate = 101.00 WHERE id = " + restaurantAId)
        ).isInstanceOf(Exception.class)
                .hasMessageContainingAll("heck", "constraint");
    }

    @Test
    @DisplayName("DB constraint: published=1 without published_at is rejected by CHECK constraint")
    void dbConstraint_publishedWithoutPublishedAt_rejectedByDb() {
        org.assertj.core.api.Assertions.assertThatThrownBy(() ->
                jdbc.execute("UPDATE restaurants SET published = 1, published_at = NULL WHERE id = " + restaurantAId)
        ).isInstanceOf(Exception.class)
                .hasMessageContainingAll("heck", "constraint");
    }

    @Test
    @DisplayName("DB constraint: logo_storage_provider without logo_storage_key is rejected by CHECK constraint")
    void dbConstraint_logoProviderWithoutKey_rejectedByDb() {
        org.assertj.core.api.Assertions.assertThatThrownBy(() ->
                jdbc.execute("UPDATE restaurants SET logo_storage_provider = 'LOCAL', logo_storage_key = NULL "
                        + "WHERE id = " + restaurantAId)
        ).isInstanceOf(Exception.class)
                .hasMessageContainingAll("heck", "constraint");
    }

    @Test
    @DisplayName("DB constraint: restaurant_opening_hours day_of_week=0 is rejected by CHECK constraint")
    void dbConstraint_openingHoursDayOfWeekZero_rejectedByDb() {
        org.assertj.core.api.Assertions.assertThatThrownBy(() ->
                jdbc.execute("INSERT INTO restaurant_opening_hours "
                        + "(restaurant_id, day_of_week, opens_at, closes_at) VALUES ("
                        + restaurantAId + ", 0, '09:00:00', '17:00:00')")
        ).isInstanceOf(Exception.class)
                .hasMessageContainingAll("heck", "constraint");
    }

    @Test
    @DisplayName("DB constraint: restaurant_opening_hours day_of_week=8 is rejected by CHECK constraint")
    void dbConstraint_openingHoursDayOfWeekEight_rejectedByDb() {
        org.assertj.core.api.Assertions.assertThatThrownBy(() ->
                jdbc.execute("INSERT INTO restaurant_opening_hours "
                        + "(restaurant_id, day_of_week, opens_at, closes_at) VALUES ("
                        + restaurantAId + ", 8, '09:00:00', '17:00:00')")
        ).isInstanceOf(Exception.class)
                .hasMessageContainingAll("heck", "constraint");
    }

    @Test
    @DisplayName("DB constraint: max_parties_per_table=0 is rejected by CHECK constraint")
    void dbConstraint_maxPartiesZero_rejectedByDb() {
        org.assertj.core.api.Assertions.assertThatThrownBy(() ->
                jdbc.execute("UPDATE restaurants SET max_parties_per_table = 0 WHERE id = " + restaurantAId)
        ).isInstanceOf(Exception.class)
                .hasMessageContainingAll("heck", "constraint");
    }

    @Test
    @DisplayName("DB constraint: restaurant_slug_history UNIQUE(slug) prevents reuse of old slug by another restaurant")
    void dbConstraint_slugHistoryUniquePreventsDuplication() {
        // Insert an old slug for Restaurant A into slug history.
        jdbc.execute("INSERT INTO restaurant_slug_history (restaurant_id, slug) VALUES ("
                + restaurantAId + ", 'old-slug-collision')");

        // Attempting to insert the same slug for Restaurant B must fail on the UNIQUE(slug).
        org.assertj.core.api.Assertions.assertThatThrownBy(() ->
                jdbc.execute("INSERT INTO restaurant_slug_history (restaurant_id, slug) VALUES ("
                        + restaurantBId + ", 'old-slug-collision')")
        ).isInstanceOf(Exception.class);

        // Clean up.
        jdbc.execute("DELETE FROM restaurant_slug_history WHERE slug = 'old-slug-collision'");
    }
}
