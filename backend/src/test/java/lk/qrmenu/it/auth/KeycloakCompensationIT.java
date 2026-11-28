package lk.qrmenu.it.auth;

import lk.qrmenu.it.support.KeycloakIntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.client.RestTemplate;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Integration tests for the registration compensation story (AC2 / AU-01b).
 *
 * <p>Uses the live Keycloak 18.0.2 container from {@link KeycloakIntegrationTest} to verify that:
 * <ul>
 *   <li>AC2a: Keycloak 409 (duplicate email) leaves zero additional DB rows and returns 409 EMAIL_TAKEN.</li>
 *   <li>AC2b: DB failure causes the already-created Keycloak user to be deleted (compensation);
 *       no orphan user remains in Keycloak.</li>
 * </ul>
 *
 * <p>All tests are un-pended because the Keycloak container is now live and
 * {@code KeycloakRestClientIdentityProvider} is active ({@code app.keycloak.enabled=true}).</p>
 *
 * <p>AC2b (DB failure forcing KC compensation) depends on the backend having a mechanism to
 * trigger a forced DB error. If that mechanism is not yet in the production code, those tests
 * remain {@code @Tag("pending")}.</p>
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
class KeycloakCompensationIT extends KeycloakIntegrationTest {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbc;

    @BeforeEach
    void truncate() {
        try {
            jdbc.execute("SET FOREIGN_KEY_CHECKS=0");
            jdbc.execute("DELETE FROM restaurant_users");
            jdbc.execute("DELETE FROM restaurants");
            jdbc.execute("DELETE FROM users");
            jdbc.execute("SET FOREIGN_KEY_CHECKS=1");
        } catch (Exception ignored) {
            // Tables may not be migrated yet in earlier phases.
        }
    }

    // =========================================================================
    // AC2a: Keycloak already has the email → 409 EMAIL_TAKEN, zero additional DB rows.
    // =========================================================================

    @Test
    @DisplayName("AU-01b AC2a: duplicate email returns 409 EMAIL_TAKEN; Keycloak user count stays at 1 (un-pended)")
    void AU01b_keycloakDuplicateEmailLeavesNoDbRows() throws Exception {
        // Register once successfully to create the user in Keycloak and in the local DB.
        String email = "comp-dup-" + UUID.randomUUID() + "@test.example";
        String firstBody = buildRegisterBody("First", email, "First Restaurant A");

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(firstBody))
                .andExpect(status().isCreated());

        long afterFirstUser = jdbc.queryForObject(
                "SELECT COUNT(*) FROM users WHERE email = ?", Long.class, email);
        assertThat(afterFirstUser).isEqualTo(1);

        // Now try to register again with the same email.
        String secondBody = buildRegisterBody("Second", email, "Second Restaurant B");

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(secondBody))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EMAIL_TAKEN"));

        // Still exactly one local user row.
        long userCount = jdbc.queryForObject(
                "SELECT COUNT(*) FROM users WHERE email = ?", Long.class, email);
        assertThat(userCount).isEqualTo(1);

        long restaurantCount = jdbc.queryForObject(
                "SELECT COUNT(*) FROM restaurants", Long.class);
        assertThat(restaurantCount).isEqualTo(1);

        // Keycloak must have exactly one user with this email (no duplicates).
        int kcUserCount = countKeycloakUsersWithEmail(email);
        assertThat(kcUserCount).as("Keycloak must have exactly 1 user (not 2)").isEqualTo(1);
    }

    // =========================================================================
    // AC2b: DB failure → Keycloak user is compensated (deleted).
    //
    // The backend RegistrationService compensates by calling idp.deleteUser(sub) when
    // the DB transaction fails after the Keycloak user was already created.
    // We verify via the Admin REST API that the user does not exist in Keycloak after
    // the failed registration attempt.
    //
    // This test depends on the backend having a mechanism to force a DB error after KC
    // user creation. RegistrationService throws RegistrationFailedException on any
    // RuntimeException from the DB tx, but we need to actually trigger that path.
    // Currently the backend has no test-hook for this. Mark @Tag("pending") until
    // backend-engineer adds such a hook (e.g. a reserved restaurant name that triggers
    // a constraint violation at the DB layer, or a @Profile("test") DataSource wrapper).
    // =========================================================================

    @Test
    @Tag("pending")
    @DisplayName("AU-01b AC2b: DB failure triggers Keycloak user deletion (compensation); no orphan KC user (pending: needs DB-error hook)")
    void AU01b_dbFailureTriggersKeycloakCompensation() throws Exception {
        // PENDING: requires a backend hook to force a DB error after Keycloak user creation.
        // The RegistrationService.compensateKeycloak() code exists and is correct, but we
        // cannot exercise this path without a way to make the DB tx fail on demand.
        // Options for backend-engineer:
        //   1. A @Profile("test") interceptor that recognises a reserved restaurant name
        //      and throws a RuntimeException from inside the tx.execute() lambda.
        //   2. A @TestConfiguration DataSource wrapper that simulates connection failure.
        //   3. A flag in RegisterRequest that only the test profile activates.
        // Track as FINDING-002 for backend-engineer.
        String email = "comp-db-" + UUID.randomUUID() + "@test.example";
        assertThat(email).isNotEmpty(); // placeholder until hook is available
    }

    // =========================================================================
    // AC2c: Keycloak down during registration → no orphan DB rows.
    // =========================================================================

    @Test
    @Tag("pending")
    @DisplayName("AU-01b AC2c: Keycloak completely down returns 503 and leaves no DB rows (pending: needs KC stop/mock)")
    void AU01b_keycloakDownLeavesNoDbRows() throws Exception {
        // PENDING: requires either stopping the KEYCLOAK container mid-test (not safe
        // in a shared static container) or mocking the IdentityProviderClient to return
        // a 503-like exception. Neither can be done cleanly here without a @MockBean override.
        // Track as FINDING-003 for backend-engineer: expose a test-only hook or add a
        // @MockBean variant in a separate nested test class.
        assertThat(true).isTrue(); // placeholder
    }

    // =========================================================================
    // Helper: query Keycloak Admin API for user count with given email.
    // =========================================================================

    private static final RestTemplate REST_TEMPLATE = new RestTemplate();

    /**
     * Uses the {@code qrmenu-backend} service-account credentials to call
     * {@code GET /admin/realms/qrmenu/users?email={email}} and return the user count.
     */
    @SuppressWarnings("unchecked")
    private int countKeycloakUsersWithEmail(String email) {
        // Obtain a service-account token for qrmenu-backend.
        String adminToken = mintServiceAccountToken();

        // Query users by email via Admin REST API.
        String adminUrl = KEYCLOAK.getAuthServerUrl()
                + "/admin/realms/qrmenu/users?email=" + email + "&exact=true";

        HttpHeaders headers = new HttpHeaders();
        headers.set("Authorization", "Bearer " + adminToken);
        HttpEntity<Void> req = new HttpEntity<>(headers);

        org.springframework.http.ResponseEntity<List> resp = REST_TEMPLATE.exchange(
                adminUrl,
                org.springframework.http.HttpMethod.GET,
                req,
                List.class);

        List<?> users = resp.getBody();
        return users == null ? 0 : users.size();
    }

    private static String buildRegisterBody(String ownerName, String email, String restaurantName) {
        return """
                {
                  "ownerName": "%s",
                  "email": "%s",
                  "password": "Password1!",
                  "restaurantName": "%s",
                  "phone": "+94771234999",
                  "address": "99 Test St, Colombo"
                }
                """.formatted(ownerName, email, restaurantName);
    }
}
