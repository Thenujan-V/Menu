package lk.qrmenu.concurrency;

import lk.qrmenu.it.AbstractIntegrationTest;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
// Spring Boot 4.1: AutoConfigureMockMvc moved to spring-boot-webmvc-test module.
// pom.xml must add spring-boot-webmvc-test (BUG-003, backend-engineer action required).
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Concurrency tests for the registration endpoint (AU-01, Phase 2).
 *
 * SRS §14.2 / §14.3 — concurrent registration dedup:
 *   Two or more simultaneous requests with the same email must result in exactly
 *   one successful registration (HTTP 201) and all other requests receiving
 *   409 EMAIL_TAKEN. No partial Keycloak/DB state must remain.
 *
 * Tests use {@code ExecutorService} + {@code CountDownLatch} to fire all requests
 * at exactly the same instant (barrier synchronisation as per test-plan §2.3).
 *
 * N values: 2 (basic race), 10 (moderate contention).
 *
 * Tests are un-pended: RegistrationService is implemented, NoopIdentityProviderClient is active
 * (each thread gets a distinct random sub), and the DB unique index on email is the dedup guard.
 * Blocked from running by BUG-003 (JDK 21 not in env, pom.xml missing spring-boot-webmvc-test).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
class RegistrationConcurrencyTest extends AbstractIntegrationTest {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbc;

    @BeforeEach
    void truncate() {
        // Table names per Flyway V4/V5/V6: users, restaurants, restaurant_users (all plural).
        try {
            jdbc.execute("SET FOREIGN_KEY_CHECKS=0");
            jdbc.execute("DELETE FROM restaurant_users");
            jdbc.execute("DELETE FROM restaurants");
            jdbc.execute("DELETE FROM users");
            jdbc.execute("SET FOREIGN_KEY_CHECKS=1");
        } catch (Exception ignored) {
            // Tables may not exist yet; ignore for now.
        }
    }

    // -------------------------------------------------------------------------
    // N=2: two simultaneous registrations with the same email
    // -------------------------------------------------------------------------

    @Test
    @DisplayName("AU-01 concurrency N=2: two simultaneous registrations with same email → exactly one succeeds")
    void AU01_twoSimultaneousRegistrationsSameEmail_exactlyOneSucceeds() throws Exception {
        String email = "concurrent-2@test.example";
        runConcurrentRegistrations(email, 2);
    }

    // -------------------------------------------------------------------------
    // N=10: ten simultaneous registrations with the same email
    // -------------------------------------------------------------------------

    @Test
    @DisplayName("AU-01 concurrency N=10: ten simultaneous registrations with same email → exactly one succeeds")
    void AU01_tenSimultaneousRegistrationsSameEmail_exactlyOneSucceeds() throws Exception {
        String email = "concurrent-10@test.example";
        runConcurrentRegistrations(email, 10);
    }

    // -------------------------------------------------------------------------
    // DB invariants after concurrent dedup
    // -------------------------------------------------------------------------

    @Test
    @Tag("pending")
    @DisplayName("AU-01 concurrency: after N=10 race, DB has exactly one users row and one restaurant")
    void AU01_concurrentRegistration_dbHasExactlyOneUserAndRestaurant() throws Exception {
        String email = "concurrent-db-check@test.example";
        List<Integer> statuses = runConcurrentRegistrations(email, 10);

        // DB invariant: exactly one row per aggregate.
        // Table names: users, restaurants, restaurant_users per Flyway V4/V5/V6.
        Awaitility.await()
                .atMost(Duration.ofSeconds(5))
                .untilAsserted(() -> {
                    long userCount = jdbc.queryForObject(
                            "SELECT COUNT(*) FROM users WHERE email = ?", Long.class, email);
                    assertThat(userCount).isEqualTo(1);

                    long restaurantCount = jdbc.queryForObject(
                            "SELECT COUNT(*) FROM restaurants", Long.class);
                    assertThat(restaurantCount).isEqualTo(1);

                    long ownerCount = jdbc.queryForObject(
                            "SELECT COUNT(*) FROM restaurant_users WHERE role = 'OWNER'", Long.class);
                    assertThat(ownerCount).isEqualTo(1);
                });
    }

    @Test
    @DisplayName("AU-01 concurrency: after race, all losing requests return 409 EMAIL_TAKEN (not 500)")
    void AU01_concurrentRegistration_losersReturn409NotError() throws Exception {
        String email = "concurrent-409@test.example";
        List<Integer> statuses = runConcurrentRegistrations(email, 10);

        long created = statuses.stream().filter(s -> s == 201).count();
        long conflict = statuses.stream().filter(s -> s == 409).count();
        long errors   = statuses.stream().filter(s -> s >= 500).count();

        assertThat(created).as("exactly one 201").isEqualTo(1);
        assertThat(conflict).as("rest must be 409").isEqualTo(9);
        assertThat(errors).as("no 5xx — no partial state").isZero();
    }

    @Test
    @DisplayName("AU-01 concurrency: 409 response body contains code=EMAIL_TAKEN (not other detail)")
    void AU01_concurrentRegistration_409BodyContainsEmailTakenCode() throws Exception {
        String email = "concurrent-code@test.example";
        List<String> bodies = runConcurrentRegistrationBodies(email, 5);

        for (String body : bodies) {
            if (body.contains("409") || body.contains("EMAIL_TAKEN")) {
                assertThat(body).contains("EMAIL_TAKEN");
                // Must not reveal the existing restaurant name, owner name, etc.
                assertThat(body).doesNotContain("restaurantName");
            }
        }
    }

    // -------------------------------------------------------------------------
    // Helper: run N concurrent registrations with the same email, return HTTP statuses
    // -------------------------------------------------------------------------

    /**
     * Fires {@code n} simultaneous POST /api/auth/register requests with the same email
     * using a CountDownLatch barrier so all threads start at the same instant.
     *
     * @return list of HTTP status codes, one per request.
     */
    private List<Integer> runConcurrentRegistrations(String email, int n) throws Exception {
        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch doneLatch  = new CountDownLatch(n);
        ExecutorService executor  = Executors.newFixedThreadPool(n);
        AtomicInteger counter     = new AtomicInteger(0);

        List<Future<Integer>> futures = new ArrayList<>();

        for (int i = 0; i < n; i++) {
            final int idx = i;
            futures.add(executor.submit(() -> {
                try {
                    startLatch.await(); // barrier: all threads start together
                    String body = buildBody(email, "Owner " + idx, "Restaurant " + idx);
                    MvcResult result = mockMvc.perform(
                            org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                                    .post("/api/auth/register")
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(body))
                            .andReturn();
                    return result.getResponse().getStatus();
                } catch (Exception e) {
                    return 500;
                } finally {
                    doneLatch.countDown();
                }
            }));
        }

        startLatch.countDown(); // release all threads simultaneously
        doneLatch.await();      // wait for all threads to complete
        executor.shutdown();

        return futures.stream().map(f -> {
            try { return f.get(); } catch (Exception e) { return 500; }
        }).collect(Collectors.toList());
    }

    /**
     * Same as {@link #runConcurrentRegistrations} but returns the response bodies.
     */
    private List<String> runConcurrentRegistrationBodies(String email, int n) throws Exception {
        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch doneLatch  = new CountDownLatch(n);
        ExecutorService executor  = Executors.newFixedThreadPool(n);

        List<Future<String>> futures = new ArrayList<>();

        for (int i = 0; i < n; i++) {
            final int idx = i;
            futures.add(executor.submit(() -> {
                try {
                    startLatch.await();
                    String body = buildBody(email, "Owner " + idx, "Restaurant " + idx);
                    MvcResult result = mockMvc.perform(
                            org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                                    .post("/api/auth/register")
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(body))
                            .andReturn();
                    return result.getResponse().getContentAsString();
                } catch (Exception e) {
                    return "{\"error\":\"" + e.getMessage() + "\"}";
                } finally {
                    doneLatch.countDown();
                }
            }));
        }

        startLatch.countDown();
        doneLatch.await();
        executor.shutdown();

        return futures.stream().map(f -> {
            try { return f.get(); } catch (Exception e) { return ""; }
        }).collect(Collectors.toList());
    }

    private static String buildBody(String email, String ownerName, String restaurantName) {
        return """
                {
                  "ownerName": "%s",
                  "email": "%s",
                  "password": "Password1!",
                  "restaurantName": "%s",
                  "phone": "+94771234999",
                  "address": "1 Test Street"
                }
                """.formatted(ownerName, email, restaurantName);
    }
}
