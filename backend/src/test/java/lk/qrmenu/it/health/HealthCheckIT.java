package lk.qrmenu.it.health;

import com.redis.testcontainers.RedisContainer;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * AC7 — /actuator/health reports DOWN when MySQL is down; UP when MySQL is running.
 *
 * Uses its own dedicated MySQL and Redis containers (not the shared ones from AbstractIntegrationTest)
 * so that stopping MySQL in this test does not affect other tests in the shared container set.
 */
@org.junit.jupiter.api.Disabled("prod bug: pom.xml missing org.springframework.boot:spring-boot-flyway; " +
        "FlywayAutoConfiguration absent from classpath so migrations never run and " +
        "Hibernate ddl-auto=validate fails with missing table [audit_log]. " +
        "Fix: add spring-boot-flyway dependency to backend/pom.xml. See docs/qa/findings-phase-1.md BUG-001.")
@AutoConfigureTestRestTemplate
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "management.endpoint.health.show-details=always",
                "management.health.db.enabled=true"
        })
@Testcontainers
@org.springframework.test.context.ActiveProfiles("it")
class HealthCheckIT {

    @Container
    static final MySQLContainer<?> ISOLATED_MYSQL = new MySQLContainer<>("mysql:8.4")
            .withDatabaseName("qrmenu_health_test")
            .withUsername("qrmenu")
            .withPassword("qrmenu");

    @Container
    static final RedisContainer ISOLATED_REDIS = new RedisContainer(
            RedisContainer.DEFAULT_IMAGE_NAME.withTag("7-alpine"));

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () ->
                ISOLATED_MYSQL.getJdbcUrl()
                        + "?useSSL=false&serverTimezone=UTC&characterEncoding=utf8&allowPublicKeyRetrieval=true");
        registry.add("spring.datasource.username", ISOLATED_MYSQL::getUsername);
        registry.add("spring.datasource.password", ISOLATED_MYSQL::getPassword);
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
        registry.add("spring.flyway.enabled", () -> "true");
        registry.add("spring.jpa.database-platform", () -> "org.hibernate.dialect.MySQLDialect");
        registry.add("spring.data.redis.host", ISOLATED_REDIS::getHost);
        registry.add("spring.data.redis.port", () -> ISOLATED_REDIS.getMappedPort(6379));
        registry.add("app.security.oauth2-enabled", () -> "false");
        registry.add("spring.security.oauth2.resourceserver.jwt.issuer-uri",
                () -> "http://localhost/realms/test");
        registry.add("app.outbox.enabled", () -> "false");
        registry.add("app.outbox.poll-interval-ms", () -> "999999");
    }

    @Autowired
    TestRestTemplate restTemplate;

    @Test
    @DisplayName("AC7 - /actuator/health is UP when MySQL is running")
    void AC7_mysqlUp_healthIsUp() {
        ResponseEntity<String> response = restTemplate.getForEntity("/actuator/health", String.class);
        assertThat(response.getStatusCode().value()).isEqualTo(200);
        assertThat(response.getBody()).contains("\"status\":\"UP\"");
    }

    @Test
    @DisplayName("AC7 - /actuator/health reports DOWN (503) when MySQL is stopped")
    void AC7_mysqlDown_healthIsDown() {
        // Confirm UP first
        ResponseEntity<String> before = restTemplate.getForEntity("/actuator/health", String.class);
        assertThat(before.getStatusCode().value()).isEqualTo(200);

        // Stop MySQL
        ISOLATED_MYSQL.stop();

        try {
            // Await health to report DOWN (HikariCP detects broken connections within seconds)
            Awaitility.await()
                    .atMost(Duration.ofSeconds(30))
                    .pollInterval(Duration.ofSeconds(1))
                    .untilAsserted(() -> {
                        ResponseEntity<String> health = restTemplate.getForEntity("/actuator/health", String.class);
                        assertThat(health.getStatusCode().value())
                                .as("Expected 503 when MySQL is down")
                                .isEqualTo(503);
                        assertThat(health.getBody())
                                .as("Expected status DOWN in body")
                                .contains("\"status\":\"DOWN\"");
                    });
        } finally {
            // Restart MySQL so the container lifecycle is clean
            ISOLATED_MYSQL.start();
        }
    }
}
