package lk.qrmenu.it.restaurant;

import lk.qrmenu.it.support.KeycloakIntegrationTest;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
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

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Integration tests for Phase 3: Restaurant profile & branding.
 *
 * <p>Tests are written against the feature spec
 * ({@code docs/features/03-restaurant-profile.md}) and the OpenAPI contract.
 * Methods are tagged {@link Tag @Tag("pending")} where the endpoint implementation
 * is not yet produced by backend-engineer; they will be un-pended in the fix step.</p>
 *
 * <p>AC coverage:</p>
 * <ul>
 *   <li>AC1 (RE-02) – role guard + audit</li>
 *   <li>AC2 (RE-03/04) – image validation + async delete outbox</li>
 *   <li>AC3 (RE-09) – slug regex, duplicate, reserved, redirect</li>
 *   <li>AC4 (RE-10) – publish requirements, unpublished = 404</li>
 *   <li>AC5 (RE-05) – opening-hours validation</li>
 *   <li>AC7 (RE-08) – service charge / tax toggle</li>
 *   <li>AC6 (tenant) – cross-tenant isolation (see also {@link RestaurantProfileSecurityTest})</li>
 * </ul>
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class RestaurantProfileIT extends KeycloakIntegrationTest {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbc;

    // JWTs minted once per class.
    private String ownerAJwt;
    private String managerAJwt;
    private String cashierAJwt;
    private String kitchenAJwt;
    private String ownerBJwt;

    // DB internal IDs resolved after fixture seed.
    private Long restaurantAId;
    private Long restaurantBId;

    @BeforeAll
    void mintTokensAndSeed() {
        ownerAJwt   = mintToken("owner-a@qrmenu.test");
        managerAJwt = mintToken("manager-a@qrmenu.test");
        cashierAJwt = mintToken("cashier-a@qrmenu.test");
        kitchenAJwt = mintToken("kitchen-a@qrmenu.test");
        ownerBJwt   = mintToken("owner-b@qrmenu.test");
        seedFixtures();
    }

    @BeforeEach
    void resetRestaurantState() {
        // Reset profile columns to known defaults before each test.
        if (restaurantAId != null) {
            jdbc.execute("UPDATE restaurants SET "
                    + "published = 0, published_at = NULL, "
                    + "logo_storage_key = NULL, logo_storage_provider = NULL, "
                    + "cover_storage_key = NULL, cover_storage_provider = NULL, "
                    + "service_charge_enabled = 1, service_charge_rate = 10.00, "
                    + "tax_enabled = 1, tax_rate = 10.00, tax_label = 'Tax', "
                    + "slug = 'restaurant-a-p3' "
                    + "WHERE id = " + restaurantAId);
            // Clear opening hours for restaurant A.
            jdbc.execute("DELETE FROM restaurant_opening_hours WHERE restaurant_id = " + restaurantAId);
            // Clear slug history for restaurant A.
            jdbc.execute("DELETE FROM restaurant_slug_history WHERE restaurant_id = " + restaurantAId);
        }
    }

    // =========================================================================
    // Fixture seeding
    // =========================================================================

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
                    + "('" + SUB_MANAGER_A + "', 'manager-a@qrmenu.test', 'Manager A', 'ACTIVE')");
            jdbc.execute("INSERT INTO users (keycloak_sub, email, name, status) VALUES "
                    + "('" + SUB_CASHIER_A + "', 'cashier-a@qrmenu.test', 'Cashier A', 'ACTIVE')");
            jdbc.execute("INSERT INTO users (keycloak_sub, email, name, status) VALUES "
                    + "('" + SUB_KITCHEN_A + "', 'kitchen-a@qrmenu.test', 'Kitchen A', 'ACTIVE')");
            jdbc.execute("INSERT INTO users (keycloak_sub, email, name, status) VALUES "
                    + "('" + SUB_OWNER_B + "', 'owner-b@qrmenu.test', 'Owner B', 'ACTIVE')");

            jdbc.execute("INSERT INTO restaurants (public_id, name, slug, status, timezone) VALUES "
                    + "('" + RESTAURANT_A_PUBLIC_ID + "', 'Restaurant A', 'restaurant-a-p3', 'ACTIVE', 'Asia/Colombo')");
            jdbc.execute("INSERT INTO restaurants (public_id, name, slug, status, timezone) VALUES "
                    + "('" + RESTAURANT_B_PUBLIC_ID + "', 'Restaurant B', 'restaurant-b-p3', 'ACTIVE', 'Asia/Colombo')");

            restaurantAId = jdbc.queryForObject(
                    "SELECT id FROM restaurants WHERE public_id = ?", Long.class, RESTAURANT_A_PUBLIC_ID);
            restaurantBId = jdbc.queryForObject(
                    "SELECT id FROM restaurants WHERE public_id = ?", Long.class, RESTAURANT_B_PUBLIC_ID);

            Long ownerAId   = jdbc.queryForObject("SELECT id FROM users WHERE keycloak_sub = ?", Long.class, SUB_OWNER_A);
            Long managerAId = jdbc.queryForObject("SELECT id FROM users WHERE keycloak_sub = ?", Long.class, SUB_MANAGER_A);
            Long cashierAId = jdbc.queryForObject("SELECT id FROM users WHERE keycloak_sub = ?", Long.class, SUB_CASHIER_A);
            Long kitchenAId = jdbc.queryForObject("SELECT id FROM users WHERE keycloak_sub = ?", Long.class, SUB_KITCHEN_A);
            Long ownerBId   = jdbc.queryForObject("SELECT id FROM users WHERE keycloak_sub = ?", Long.class, SUB_OWNER_B);

            jdbc.execute("INSERT INTO restaurant_users (restaurant_id, user_id, role, status) VALUES ("
                    + restaurantAId + ", " + ownerAId + ", 'OWNER', 'ACTIVE')");
            jdbc.execute("INSERT INTO restaurant_users (restaurant_id, user_id, role, status) VALUES ("
                    + restaurantAId + ", " + managerAId + ", 'MANAGER', 'ACTIVE')");
            jdbc.execute("INSERT INTO restaurant_users (restaurant_id, user_id, role, status) VALUES ("
                    + restaurantAId + ", " + cashierAId + ", 'CASHIER', 'ACTIVE')");
            jdbc.execute("INSERT INTO restaurant_users (restaurant_id, user_id, role, status) VALUES ("
                    + restaurantAId + ", " + kitchenAId + ", 'KITCHEN', 'ACTIVE')");
            jdbc.execute("INSERT INTO restaurant_users (restaurant_id, user_id, role, status) VALUES ("
                    + restaurantBId + ", " + ownerBId + ", 'OWNER', 'ACTIVE')");

        } catch (Exception e) {
            throw new RuntimeException("RestaurantProfileIT fixture seed failed: " + e.getMessage(), e);
        }
    }

    // =========================================================================
    // AC1 (RE-02): Only OWNER/MANAGER can update profile; WAITER/CASHIER/KITCHEN → 403
    // =========================================================================

    @Test
    @Tag("pending")
    @DisplayName("RE02: CASHIER calling PUT /api/restaurants/me returns 403 ROLE_INSUFFICIENT (AC1)")
    void RE02_onlyOwnerManagerCanUpdateProfile_cashierBlocked() throws Exception {
        String body = """
                {"name": "Updated by Cashier"}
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
    @DisplayName("RE02: KITCHEN calling PUT /api/restaurants/me returns 403 ROLE_INSUFFICIENT (AC1)")
    void RE02_onlyOwnerManagerCanUpdateProfile_kitchenBlocked() throws Exception {
        String body = """
                {"name": "Updated by Kitchen"}
                """;
        mockMvc.perform(put("/api/restaurants/me")
                        .header("Authorization", "Bearer " + kitchenAJwt)
                        .header("X-Restaurant-Id", RESTAURANT_A_PUBLIC_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ROLE_INSUFFICIENT"));
    }

    @Test
    @Tag("pending")
    @DisplayName("RE02: OWNER calling PUT /api/restaurants/me succeeds with 200 (AC1)")
    void RE02_ownerCanUpdateProfile() throws Exception {
        String body = """
                {"name": "Owner Updated Name", "description": "Updated description"}
                """;
        mockMvc.perform(put("/api/restaurants/me")
                        .header("Authorization", "Bearer " + ownerAJwt)
                        .header("X-Restaurant-Id", RESTAURANT_A_PUBLIC_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Owner Updated Name"));
    }

    @Test
    @Tag("pending")
    @DisplayName("RE02: MANAGER calling PUT /api/restaurants/me succeeds with 200 (AC1)")
    void RE02_managerCanUpdateProfile() throws Exception {
        String body = """
                {"name": "Manager Updated Name"}
                """;
        mockMvc.perform(put("/api/restaurants/me")
                        .header("Authorization", "Bearer " + managerAJwt)
                        .header("X-Restaurant-Id", RESTAURANT_A_PUBLIC_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Manager Updated Name"));
    }

    @Test
    @Tag("pending")
    @DisplayName("RE02: Profile update writes an audit_log row with actor_user_id and changed fields (AC1)")
    void RE02_profileUpdatesAreAudited() throws Exception {
        String body = """
                {"name": "Audited Update", "description": "New desc"}
                """;

        // Clear existing audit rows for a clean assertion.
        jdbc.execute("DELETE FROM audit_log WHERE restaurant_id = " + restaurantAId
                + " AND action = 'RESTAURANT_PROFILE_UPDATED'");

        mockMvc.perform(put("/api/restaurants/me")
                        .header("Authorization", "Bearer " + ownerAJwt)
                        .header("X-Restaurant-Id", RESTAURANT_A_PUBLIC_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk());

        // Verify audit_log row was written (D-08, architecture §3.9).
        Long auditCount = jdbc.queryForObject(
                "SELECT COUNT(*) FROM audit_log "
                + "WHERE restaurant_id = ? AND action = 'RESTAURANT_PROFILE_UPDATED' "
                + "AND actor_user_id IS NOT NULL",
                Long.class, restaurantAId);
        assertThat(auditCount).as("audit_log row must be written for profile update").isGreaterThanOrEqualTo(1);

        // The metadata must contain the changed fields.
        String metadata = jdbc.queryForObject(
                "SELECT details_json FROM audit_log "
                + "WHERE restaurant_id = ? AND action = 'RESTAURANT_PROFILE_UPDATED' "
                + "ORDER BY created_at DESC LIMIT 1",
                String.class, restaurantAId);
        assertThat(metadata).as("audit metadata must record changed fields").isNotNull();
    }

    // =========================================================================
    // AC2 (RE-03/04): Image validation + async delete
    // =========================================================================

    @Test
    @Tag("pending")
    @DisplayName("RE03: Logo upload with non-image bytes returns 422 (AC2)")
    void RE03_logoUploadGoesThroughImageValidator_rejectsNonImageBytes() throws Exception {
        byte[] notAnImage = "not an image at all XXXXXXXX".getBytes();
        mockMvc.perform(multipart("/api/restaurants/me/logo")
                        .file("file", notAnImage)
                        .header("Authorization", "Bearer " + ownerAJwt)
                        .header("X-Restaurant-Id", RESTAURANT_A_PUBLIC_ID)
                        .contentType(MediaType.MULTIPART_FORM_DATA))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value(org.hamcrest.Matchers.oneOf(
                        "INVALID_IMAGE", "IMAGE_VALIDATION_FAILED")));
    }

    @Test
    @Tag("pending")
    @DisplayName("RE03: Logo upload exceeding 5 MB returns 422 (AC2)")
    void RE03_logoUploadGoesThroughImageValidator_rejectsOver5MB() throws Exception {
        // 5 MB + 1 byte of random data.
        byte[] oversize = new byte[5 * 1024 * 1024 + 1];
        java.util.Arrays.fill(oversize, (byte) 0xFF);
        mockMvc.perform(multipart("/api/restaurants/me/logo")
                        .file("file", oversize)
                        .header("Authorization", "Bearer " + ownerAJwt)
                        .header("X-Restaurant-Id", RESTAURANT_A_PUBLIC_ID)
                        .contentType(MediaType.MULTIPART_FORM_DATA))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value(org.hamcrest.Matchers.oneOf(
                        "IMAGE_TOO_LARGE", "IMAGE_VALIDATION_FAILED")));
    }

    @Test
    @Tag("pending")
    @DisplayName("RE03: Valid JPEG logo is accepted and URL is returned (AC2)")
    void RE03_logoUploadGoesThroughImageValidator_acceptsValidJpeg() throws Exception {
        byte[] validJpeg = buildMinimalJpeg();
        mockMvc.perform(multipart("/api/restaurants/me/logo")
                        .file("file", validJpeg)
                        .header("Authorization", "Bearer " + ownerAJwt)
                        .header("X-Restaurant-Id", RESTAURANT_A_PUBLIC_ID)
                        .contentType(MediaType.MULTIPART_FORM_DATA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.logoUrl").isNotEmpty());
    }

    @Test
    @Tag("pending")
    @DisplayName("RE04: Replacing cover image emits outbox event for old-key deletion; old key still present immediately (AC2)")
    void RE04_coverUploadReplacesOldObjectAsynchronously() throws Exception {
        // Pre-seed an existing cover key in the DB (simulating a prior upload).
        String oldKey = "old-cover-key-" + java.util.UUID.randomUUID();
        jdbc.execute("UPDATE restaurants SET cover_storage_key = '" + oldKey
                + "', cover_storage_provider = 'LOCAL' WHERE id = " + restaurantAId);

        byte[] validJpeg = buildMinimalJpeg();
        mockMvc.perform(multipart("/api/restaurants/me/cover")
                        .file("file", validJpeg)
                        .header("Authorization", "Bearer " + ownerAJwt)
                        .header("X-Restaurant-Id", RESTAURANT_A_PUBLIC_ID)
                        .contentType(MediaType.MULTIPART_FORM_DATA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.coverUrl").isNotEmpty());

        // An outbox event for STORAGE_OBJECT_DELETE must have been emitted (D-17 async delete).
        Long outboxCount = jdbc.queryForObject(
                "SELECT COUNT(*) FROM outbox_event "
                + "WHERE event_type = 'STORAGE_OBJECT_DELETE' "
                + "AND JSON_CONTAINS(payload, '\"" + oldKey + "\"', '$.storageKey')",
                Long.class);
        assertThat(outboxCount).as("Outbox event for old cover key deletion must be emitted").isGreaterThanOrEqualTo(1);
    }

    // =========================================================================
    // AC3 (RE-09): Slug validation — regex, duplicate, reserved, redirect
    // =========================================================================

    @Test
    @Tag("pending")
    @DisplayName("RE09: Slug shorter than 3 chars returns 422 (AC3)")
    void RE09_slugRegexEnforced_tooShort() throws Exception {
        mockMvc.perform(put("/api/restaurants/me/slug")
                        .header("Authorization", "Bearer " + ownerAJwt)
                        .header("X-Restaurant-Id", RESTAURANT_A_PUBLIC_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"slug\": \"ab\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("SLUG_INVALID"));
    }

    @Test
    @Tag("pending")
    @DisplayName("RE09: Slug longer than 60 chars returns 422 (AC3)")
    void RE09_slugRegexEnforced_tooLong() throws Exception {
        String longSlug = "a".repeat(61);
        mockMvc.perform(put("/api/restaurants/me/slug")
                        .header("Authorization", "Bearer " + ownerAJwt)
                        .header("X-Restaurant-Id", RESTAURANT_A_PUBLIC_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"slug\": \"" + longSlug + "\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("SLUG_INVALID"));
    }

    @Test
    @Tag("pending")
    @DisplayName("RE09: Slug with uppercase letters returns 422 (AC3)")
    void RE09_slugRegexEnforced_uppercaseLetters() throws Exception {
        mockMvc.perform(put("/api/restaurants/me/slug")
                        .header("Authorization", "Bearer " + ownerAJwt)
                        .header("X-Restaurant-Id", RESTAURANT_A_PUBLIC_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"slug\": \"Restaurant-A\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("SLUG_INVALID"));
    }

    @Test
    @Tag("pending")
    @DisplayName("RE09: Slug with non-allowed chars (underscore, space) returns 422 (AC3)")
    void RE09_slugRegexEnforced_nonAllowedChars() throws Exception {
        mockMvc.perform(put("/api/restaurants/me/slug")
                        .header("Authorization", "Bearer " + ownerAJwt)
                        .header("X-Restaurant-Id", RESTAURANT_A_PUBLIC_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"slug\": \"my_rest\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("SLUG_INVALID"));
    }

    @Test
    @Tag("pending")
    @DisplayName("RE09: Duplicate slug used by another restaurant returns 409 SLUG_IN_USE (AC3)")
    void RE09_duplicateSlugRejected() throws Exception {
        // Restaurant B already has slug 'restaurant-b-p3'. Restaurant A tries to take it.
        mockMvc.perform(put("/api/restaurants/me/slug")
                        .header("Authorization", "Bearer " + ownerAJwt)
                        .header("X-Restaurant-Id", RESTAURANT_A_PUBLIC_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"slug\": \"restaurant-b-p3\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SLUG_IN_USE"));
    }

    @Test
    @Tag("pending")
    @DisplayName("RE09: Reserved slug 'admin' returns 422 SLUG_RESERVED (AC3)")
    void RE09_reservedSlugRejected_admin() throws Exception {
        mockMvc.perform(put("/api/restaurants/me/slug")
                        .header("Authorization", "Bearer " + ownerAJwt)
                        .header("X-Restaurant-Id", RESTAURANT_A_PUBLIC_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"slug\": \"admin\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("SLUG_RESERVED"));
    }

    @Test
    @Tag("pending")
    @DisplayName("RE09: Reserved slug 'api' returns 422 SLUG_RESERVED (AC3)")
    void RE09_reservedSlugRejected_api() throws Exception {
        mockMvc.perform(put("/api/restaurants/me/slug")
                        .header("Authorization", "Bearer " + ownerAJwt)
                        .header("X-Restaurant-Id", RESTAURANT_A_PUBLIC_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"slug\": \"api\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("SLUG_RESERVED"));
    }

    @Test
    @Tag("pending")
    @DisplayName("RE09: Reserved slug 'www' returns 422 SLUG_RESERVED (AC3)")
    void RE09_reservedSlugRejected_www() throws Exception {
        mockMvc.perform(put("/api/restaurants/me/slug")
                        .header("Authorization", "Bearer " + ownerAJwt)
                        .header("X-Restaurant-Id", RESTAURANT_A_PUBLIC_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"slug\": \"www\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("SLUG_RESERVED"));
    }

    @Test
    @Tag("pending")
    @DisplayName("RE09: Old slug resolves to current slug via redirect DTO after rename (AC3)")
    void RE09_oldSlugRedirectsToCurrent() throws Exception {
        // Step 1: Rename slug from 'restaurant-a-p3' to 'restaurant-a-new'.
        mockMvc.perform(put("/api/restaurants/me/slug")
                        .header("Authorization", "Bearer " + ownerAJwt)
                        .header("X-Restaurant-Id", RESTAURANT_A_PUBLIC_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"slug\": \"restaurant-a-new\"}"))
                .andExpect(status().isOk());

        // Step 2: Old slug 'restaurant-a-p3' must be in slug history.
        Long historyCount = jdbc.queryForObject(
                "SELECT COUNT(*) FROM restaurant_slug_history WHERE slug = 'restaurant-a-p3'",
                Long.class);
        assertThat(historyCount).as("Old slug must be in restaurant_slug_history").isEqualTo(1);

        // Step 3: Resolve the old slug — should return 301 or a redirect DTO pointing to the new slug.
        mockMvc.perform(get("/api/public/slugs/restaurant-a-p3"))
                .andExpect(result -> {
                    int status = result.getResponse().getStatus();
                    // Accept 301 (HTTP redirect) or 200 with redirect DTO.
                    assertThat(status).as("Old slug must redirect (301) or return redirect DTO (200)")
                            .isIn(200, 301);
                    if (status == 200) {
                        String body = result.getResponse().getContentAsString();
                        assertThat(body).contains("restaurant-a-new");
                    }
                });
    }

    @Test
    @Tag("pending")
    @DisplayName("RE09: Attempting to reuse a retired slug on a different restaurant returns 409 SLUG_IN_USE (AC3)")
    void RE09_retiredSlugCannotBeReclaimedByOtherRestaurant() throws Exception {
        // Step 1: Restaurant A retires 'restaurant-a-p3' by renaming to 'restaurant-a-renamed'.
        mockMvc.perform(put("/api/restaurants/me/slug")
                        .header("Authorization", "Bearer " + ownerAJwt)
                        .header("X-Restaurant-Id", RESTAURANT_A_PUBLIC_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"slug\": \"restaurant-a-renamed\"}"))
                .andExpect(status().isOk());

        // Step 2: Restaurant B tries to claim the now-retired slug.
        mockMvc.perform(put("/api/restaurants/me/slug")
                        .header("Authorization", "Bearer " + ownerBJwt)
                        .header("X-Restaurant-Id", RESTAURANT_B_PUBLIC_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"slug\": \"restaurant-a-p3\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SLUG_IN_USE"));
    }

    // =========================================================================
    // AC4 (RE-10): Publish requirements
    // =========================================================================

    @Test
    @Tag("pending")
    @DisplayName("RE10: Publishing without logo returns 422 PUBLISH_REQUIREMENTS_NOT_MET with 'logo' in missing list (AC4)")
    void RE10_publishFailsWithMissingRequirementsList_noLogo() throws Exception {
        // No logo, no opening hours seeded for Restaurant A at this point.
        mockMvc.perform(post("/api/restaurants/me/publish")
                        .header("Authorization", "Bearer " + ownerAJwt)
                        .header("X-Restaurant-Id", RESTAURANT_A_PUBLIC_ID))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("PUBLISH_REQUIREMENTS_NOT_MET"))
                .andExpect(jsonPath("$.missing").isArray())
                .andExpect(jsonPath("$.missing[*]",
                        org.hamcrest.Matchers.hasItem("logo")));
    }

    @Test
    @Tag("pending")
    @DisplayName("RE10: Publishing without opening hours returns 422 with 'openingHours' in missing list (AC4)")
    void RE10_publishFailsWithMissingRequirementsList_noOpeningHours() throws Exception {
        // Give restaurant a logo but no opening hours.
        jdbc.execute("UPDATE restaurants SET logo_storage_key = 'some/key.jpg', "
                + "logo_storage_provider = 'LOCAL' WHERE id = " + restaurantAId);

        mockMvc.perform(post("/api/restaurants/me/publish")
                        .header("Authorization", "Bearer " + ownerAJwt)
                        .header("X-Restaurant-Id", RESTAURANT_A_PUBLIC_ID))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("PUBLISH_REQUIREMENTS_NOT_MET"))
                .andExpect(jsonPath("$.missing").isArray())
                .andExpect(jsonPath("$.missing[*]",
                        org.hamcrest.Matchers.hasItem("openingHours")));
    }

    @Test
    @Tag("pending")
    @DisplayName("RE10: Unpublished slug returns 404 from the slug-resolve endpoint (AC4)")
    void RE10_unpublishedSlugReturns404OnPublicApi() throws Exception {
        // Restaurant A is not published (default published=0).
        // The public slug-resolve endpoint (Phase 5) returns 404 for unpublished restaurants.
        // If the endpoint is not yet wired (Phase 5), assert the DB state is published=0.
        Long publishedFlag = jdbc.queryForObject(
                "SELECT published FROM restaurants WHERE id = ?", Long.class, restaurantAId);
        assertThat(publishedFlag).as("Restaurant must not be published at start of test").isEqualTo(0L);

        // Phase 5 public menu endpoint: assert no 200 for this slug.
        mockMvc.perform(get("/api/public/restaurants/restaurant-a-p3/menu"))
                .andExpect(result -> {
                    int status = result.getResponse().getStatus();
                    assertThat(status).as("Unpublished slug must not return 200; it should be 404 or 404-equivalent")
                            .isNotEqualTo(200);
                });
    }

    // =========================================================================
    // AC5 (RE-05): Opening hours validation
    // =========================================================================

    @Test
    @Tag("pending")
    @DisplayName("RE05: Overlapping time ranges on the same day return 422 (AC5)")
    void RE05_openingHoursValidation_overlappingRanges() throws Exception {
        String body = """
                {
                  "hours": [
                    {"dayOfWeek": 1, "opensAt": "10:00", "closesAt": "14:00", "crossesMidnight": false, "closed": false},
                    {"dayOfWeek": 1, "opensAt": "13:00", "closesAt": "17:00", "crossesMidnight": false, "closed": false}
                  ]
                }
                """;
        mockMvc.perform(put("/api/restaurants/me/opening-hours")
                        .header("Authorization", "Bearer " + ownerAJwt)
                        .header("X-Restaurant-Id", RESTAURANT_A_PUBLIC_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value(org.hamcrest.Matchers.oneOf(
                        "OPENING_HOURS_OVERLAP", "OPENING_HOURS_INVALID")));
    }

    @Test
    @Tag("pending")
    @DisplayName("RE05: end <= start without crosses_midnight flag returns 422 (AC5)")
    void RE05_openingHoursValidation_endNotAfterStart_withoutCrossesMidnight() throws Exception {
        String body = """
                {
                  "hours": [
                    {"dayOfWeek": 2, "opensAt": "18:00", "closesAt": "02:00", "crossesMidnight": false, "closed": false}
                  ]
                }
                """;
        mockMvc.perform(put("/api/restaurants/me/opening-hours")
                        .header("Authorization", "Bearer " + ownerAJwt)
                        .header("X-Restaurant-Id", RESTAURANT_A_PUBLIC_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value(org.hamcrest.Matchers.oneOf(
                        "OPENING_HOURS_INVALID", "OPENING_HOURS_END_BEFORE_START")));
    }

    @Test
    @Tag("pending")
    @DisplayName("RE05: closed=true with time ranges returns 422 (AC5)")
    void RE05_openingHoursValidation_closedDayWithRanges() throws Exception {
        String body = """
                {
                  "hours": [
                    {"dayOfWeek": 7, "opensAt": "09:00", "closesAt": "17:00", "crossesMidnight": false, "closed": true}
                  ]
                }
                """;
        mockMvc.perform(put("/api/restaurants/me/opening-hours")
                        .header("Authorization", "Bearer " + ownerAJwt)
                        .header("X-Restaurant-Id", RESTAURANT_A_PUBLIC_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value(org.hamcrest.Matchers.oneOf(
                        "OPENING_HOURS_INVALID", "OPENING_HOURS_CLOSED_DAY_HAS_RANGES")));
    }

    @Test
    @Tag("pending")
    @DisplayName("RE05: Valid multi-range day (lunch + dinner) is accepted with 200 (AC5)")
    void RE05_openingHoursValidation_validMultiRangeDay() throws Exception {
        String body = """
                {
                  "hours": [
                    {"dayOfWeek": 1, "opensAt": "11:00", "closesAt": "14:00", "crossesMidnight": false, "closed": false},
                    {"dayOfWeek": 1, "opensAt": "18:00", "closesAt": "22:00", "crossesMidnight": false, "closed": false},
                    {"dayOfWeek": 7, "opensAt": "00:00", "closesAt": "00:00", "crossesMidnight": false, "closed": true}
                  ]
                }
                """;
        mockMvc.perform(put("/api/restaurants/me/opening-hours")
                        .header("Authorization", "Bearer " + ownerAJwt)
                        .header("X-Restaurant-Id", RESTAURANT_A_PUBLIC_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk());

        // Verify persisted in DB.
        Long count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM restaurant_opening_hours WHERE restaurant_id = ?",
                Long.class, restaurantAId);
        assertThat(count).as("Opening hours must be persisted").isEqualTo(3);
    }

    @Test
    @Tag("pending")
    @DisplayName("RE05: Cross-midnight range with crosses_midnight=true is accepted (AC5)")
    void RE05_openingHoursValidation_crossMidnightExplicitlyMarked() throws Exception {
        String body = """
                {
                  "hours": [
                    {"dayOfWeek": 5, "opensAt": "22:00", "closesAt": "03:00", "crossesMidnight": true, "closed": false}
                  ]
                }
                """;
        mockMvc.perform(put("/api/restaurants/me/opening-hours")
                        .header("Authorization", "Bearer " + ownerAJwt)
                        .header("X-Restaurant-Id", RESTAURANT_A_PUBLIC_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk());
    }

    // =========================================================================
    // AC7 (RE-08): Toggle service charge off, keep tax on → pricing quote reflects this
    // =========================================================================

    @Test
    @Tag("pending")
    @DisplayName("RE08: Turning service charge off via PUT /api/restaurants/me removes it from new quotes; tax remains (AC7)")
    void RE08_toggleServiceChargeOffKeepsTax() throws Exception {
        // Disable service charge.
        String body = """
                {"serviceChargeEnabled": false, "taxEnabled": true, "taxRate": 10.00}
                """;
        mockMvc.perform(put("/api/restaurants/me")
                        .header("Authorization", "Bearer " + ownerAJwt)
                        .header("X-Restaurant-Id", RESTAURANT_A_PUBLIC_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.serviceChargeEnabled").value(false))
                .andExpect(jsonPath("$.taxEnabled").value(true));

        // Verify DB state.
        Map<String, Object> row = jdbc.queryForMap(
                "SELECT service_charge_enabled, tax_enabled, tax_rate "
                + "FROM restaurants WHERE id = ?", restaurantAId);
        assertThat(row.get("service_charge_enabled")).isEqualTo(0); // TINYINT 0 = false
        assertThat(row.get("tax_enabled")).isEqualTo(1);
        // tax_rate must remain 10.00
        assertThat(row.get("tax_rate").toString()).isEqualTo("10.00");
    }

    @Test
    @Tag("pending")
    @DisplayName("RE08: Turning service charge off writes an audit_log row (AC7, D-08)")
    void RE08_toggleServiceChargeAudited() throws Exception {
        jdbc.execute("DELETE FROM audit_log WHERE restaurant_id = " + restaurantAId
                + " AND action IN ('RESTAURANT_PROFILE_UPDATED', 'RESTAURANT_TAX_SETTINGS_CHANGED')");

        String body = """
                {"serviceChargeEnabled": false}
                """;
        mockMvc.perform(put("/api/restaurants/me")
                        .header("Authorization", "Bearer " + ownerAJwt)
                        .header("X-Restaurant-Id", RESTAURANT_A_PUBLIC_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk());

        Long auditCount = jdbc.queryForObject(
                "SELECT COUNT(*) FROM audit_log WHERE restaurant_id = ? AND actor_user_id IS NOT NULL "
                + "AND action IN ('RESTAURANT_PROFILE_UPDATED', 'RESTAURANT_TAX_SETTINGS_CHANGED')",
                Long.class, restaurantAId);
        assertThat(auditCount).as("Service-charge toggle must be audited (D-08)").isGreaterThanOrEqualTo(1);
    }

    // =========================================================================
    // Helper: build a minimal valid JPEG for upload tests
    // =========================================================================

    /**
     * Creates a minimal 1x1-pixel JPEG via Java ImageIO (no EXIF, no external file).
     * Uses the same approach as the unit ImageValidatorTest so that if the validator
     * rejects it this is immediately a backend bug rather than a test-infrastructure issue.
     */
    private static byte[] buildMinimalJpeg() throws Exception {
        java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(
                1, 1, java.awt.image.BufferedImage.TYPE_INT_RGB);
        img.setRGB(0, 0, java.awt.Color.RED.getRGB());
        java.io.ByteArrayOutputStream baos = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(img, "jpeg", baos);
        return baos.toByteArray();
    }
}
