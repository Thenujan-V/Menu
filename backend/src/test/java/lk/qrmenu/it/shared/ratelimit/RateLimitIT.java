package lk.qrmenu.it.shared.ratelimit;

import lk.qrmenu.it.AbstractIntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * AC6 — Rate limiter returns 429 with Retry-After header after the configured limit.
 *
 * Uses the TestRateLimitedController (limit: 3/min) registered in the test context.
 * Redis Testcontainer is used as the backing store.
 */
@org.junit.jupiter.api.Disabled("prod bug: pom.xml missing org.springframework.boot:spring-boot-flyway; " +
        "FlywayAutoConfiguration absent from classpath so migrations never run and " +
        "Hibernate ddl-auto=validate fails with missing table [audit_log]. " +
        "Fix: add spring-boot-flyway dependency to backend/pom.xml. See docs/qa/findings-phase-1.md BUG-001.")
@AutoConfigureTestRestTemplate
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "app.ratelimit.enabled=true"
        }
)
class RateLimitIT extends AbstractIntegrationTest {

    @Autowired
    TestRestTemplate restTemplate;

    @Autowired
    StringRedisTemplate redis;

    @BeforeEach
    void setup() {
        // Flush all rate limit keys to avoid inter-test interference
        redis.getConnectionFactory().getConnection().serverCommands().flushAll();
    }

    @Test
    @DisplayName("AC6 - first 3 requests succeed, 4th returns 429 with Retry-After header and RFC 9457 ProblemDetail")
    void AC6_rateLimitExceeded_returns429WithRetryAfterAndProblemDetail() {
        // Requests 1–3 should succeed (using the same client IP via TestRestTemplate)
        for (int i = 1; i <= 3; i++) {
            ResponseEntity<String> ok = restTemplate.getForEntity("/test/rate-limited", String.class);
            assertThat(ok.getStatusCode().value())
                    .as("Request %d should succeed", i)
                    .isEqualTo(200);
        }

        // Request 4 must return 429
        ResponseEntity<String> tooMany = restTemplate.getForEntity("/test/rate-limited", String.class);
        assertThat(tooMany.getStatusCode().value()).isEqualTo(429);

        // Retry-After header must be present and positive
        String retryAfter = tooMany.getHeaders().getFirst("Retry-After");
        assertThat(retryAfter)
                .as("Retry-After header must be present on 429")
                .isNotNull();
        assertThat(Long.parseLong(retryAfter)).isGreaterThan(0L);

        // Body must be RFC 9457 ProblemDetail with stable code
        String body = tooMany.getBody();
        assertThat(body)
                .as("Response body must contain code RATE_LIMIT_EXCEEDED")
                .contains("RATE_LIMIT_EXCEEDED");
    }
}
