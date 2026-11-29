package lk.qrmenu.it;

import com.redis.testcontainers.RedisContainer;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.MySQLContainer;

/**
 * Base class for integration tests that need MySQL + Redis Testcontainers.
 *
 * <p>Containers are started in a static initialiser (not via {@code @Container} +
 * {@code @Testcontainers}) so they live for the JVM lifetime rather than being stopped
 * between test classes by the JUnit 5 Testcontainers extension. Cleanup relies on Ryuk
 * at JVM exit. This was necessary because subclass-per-feature IT classes each own their
 * own Spring context; if MySQL/Redis died with the first class, the next one failed with
 * "Failed to obtain JDBC Connection".</p>
 *
 * <p>Activates the "it" Spring profile which provides application-it.yml overrides
 * (Flyway enabled with MySQL, outbox scheduler disabled, rate-limit test policies).</p>
 */
@ActiveProfiles("it")
public abstract class AbstractIntegrationTest {

    protected static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.4")
            .withDatabaseName("qrmenu_test")
            .withUsername("qrmenu")
            .withPassword("qrmenu")
            .withReuse(false);

    protected static final RedisContainer REDIS = new RedisContainer(
            RedisContainer.DEFAULT_IMAGE_NAME.withTag("7-alpine"))
            .withReuse(false);

    static {
        MYSQL.start();
        REDIS.start();
    }

    @DynamicPropertySource
    static void configureProperties(DynamicPropertyRegistry registry) {
        // MySQL
        registry.add("spring.datasource.url", () ->
                MYSQL.getJdbcUrl()
                        + "?useSSL=false&serverTimezone=UTC&characterEncoding=utf8&allowPublicKeyRetrieval=true");
        registry.add("spring.datasource.username", MYSQL::getUsername);
        registry.add("spring.datasource.password", MYSQL::getPassword);

        // Redis
        registry.add("spring.data.redis.host", REDIS::getHost);
        registry.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
    }
}
