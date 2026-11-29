package lk.qrmenu.it.support;

import com.redis.testcontainers.RedisContainer;
import dasniko.testcontainers.keycloak.KeycloakContainer;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestTemplate;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.Map;

/**
 * Base class for integration tests that need MySQL + Redis + a live Keycloak 18.0.2 container.
 *
 * <p>All three containers are static and shared across all extending test classes within
 * one JVM run to avoid repeated startup costs.</p>
 *
 * <p>Keycloak is loaded with the test realm export at
 * {@code classpath:keycloak/qrmenu-test-realm.json}. This realm includes:</p>
 * <ul>
 *   <li>{@code qrmenu-test-cli} (direct-access grants) for password-grant JWT minting.</li>
 *   <li>{@code qrmenu-backend} (service-account) for Admin REST API calls and JWT validation.</li>
 *   <li>All test users: owner-a, owner-unverified, manager-a, cashier-a, kitchen-a, owner-b,
 *       platform-admin. Password for all: {@code pw}.</li>
 * </ul>
 *
 * <p>Spring security properties are set via {@link DynamicPropertySource} so that
 * {@code app.security.oauth2-enabled=true} activates the real RS256 JWT validator pointing at
 * the container-local issuer.</p>
 */
@Testcontainers
@ActiveProfiles("it")
public abstract class KeycloakIntegrationTest {

    // -------------------------------------------------------------------------
    // Static containers — shared across all subclasses in the JVM.
    // -------------------------------------------------------------------------

    @Container
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.4")
            .withDatabaseName("qrmenu_test")
            .withUsername("qrmenu")
            .withPassword("qrmenu")
            .withReuse(false);

    @Container
    static final RedisContainer REDIS = new RedisContainer(
            RedisContainer.DEFAULT_IMAGE_NAME.withTag("7-alpine"))
            .withReuse(false);

    /**
     * Keycloak 18.0.2 Quarkus distribution. No {@code /auth} prefix (D-02).
     * The realm JSON is at {@code classpath:keycloak/qrmenu-test-realm.json}.
     * Note: withRealmImportFile expects just the classpath-relative path without leading /.
     * Declared {@code protected} so subclasses in other packages can call Admin REST API helpers.
     * Startup timeout is set to 3 minutes to accommodate the initial Quarkus augmentation step
     * which can take 15–30 s on first run.
     */
    @Container
    protected static final KeycloakContainer KEYCLOAK = new KeycloakContainer("quay.io/keycloak/keycloak:18.0.2")
            .withRealmImportFile("keycloak/qrmenu-test-realm.json")
            // Keycloak 18 start-dev does NOT expose /health/ready (only start --health-enabled does).
            // /realms/master only returns 200 once Keycloak's master realm is fully initialized,
            // which is a reliable readiness signal.
            .waitingFor(Wait.forHttp("/")
                    .forStatusCode(200)
                    .withStartupTimeout(java.time.Duration.ofMinutes(3)))
            .withStartupTimeout(java.time.Duration.ofMinutes(5));

    // -------------------------------------------------------------------------
    // Property registration
    // -------------------------------------------------------------------------

    // Static initialiser: start containers immediately at class-load time so that the
    // @DynamicPropertySource lambdas can safely call getMappedPort() / getJdbcUrl() etc.
    // This avoids the "Mapped port can only be obtained after the container is started"
    // IllegalStateException that occurs when the Spring test context is bootstrapped before
    // the JUnit 5 Testcontainers extension has had a chance to run BeforeAllCallback.
    static {
        MYSQL.start();
        REDIS.start();
        KEYCLOAK.start();
    }

    @DynamicPropertySource
    static void registerProperties(DynamicPropertyRegistry registry) {
        // MySQL
        registry.add("spring.datasource.url", () ->
                MYSQL.getJdbcUrl()
                        + "?useSSL=false&serverTimezone=UTC&characterEncoding=utf8&allowPublicKeyRetrieval=true");
        registry.add("spring.datasource.username", MYSQL::getUsername);
        registry.add("spring.datasource.password", MYSQL::getPassword);

        // Redis
        registry.add("spring.data.redis.host", REDIS::getHost);
        registry.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));

        // Keycloak — Quarkus distribution, no /auth prefix (D-02).
        registry.add("spring.security.oauth2.resourceserver.jwt.issuer-uri",
                () -> KEYCLOAK.getAuthServerUrl() + "/realms/qrmenu");

        // Enable the real OAuth2 resource server validation (RS256 JWT from Keycloak).
        registry.add("app.security.oauth2-enabled", () -> "true");

        // Keycloak Admin REST API client (KeycloakRestClientIdentityProvider).
        registry.add("app.keycloak.enabled", () -> "true");
        registry.add("app.keycloak.server-url", KEYCLOAK::getAuthServerUrl);
        registry.add("app.keycloak.realm", () -> "qrmenu");
        registry.add("app.keycloak.client-id", () -> "qrmenu-backend");
        registry.add("app.keycloak.client-secret", () -> "qrmenu-backend-test-secret");
        registry.add("app.keycloak.timeout-seconds", () -> "15");
    }

    // -------------------------------------------------------------------------
    // Token helpers
    // -------------------------------------------------------------------------

    // Reuse a single RestTemplate for token minting (no RestAssured dependency needed).
    private static final RestTemplate REST_TEMPLATE = new RestTemplate();

    /**
     * Mint a JWT for the given user email via the {@code qrmenu-test-cli} client's
     * password-grant flow. Uses Spring's {@link RestTemplate} to avoid adding a
     * RestAssured compile dependency to the test classpath.
     *
     * @param email    user email, e.g. {@code "owner-a@qrmenu.test"}
     * @param password user password — in the test realm this is always {@code "pw"}
     * @return the raw access_token string ready for the {@code Authorization: Bearer} header
     */
    @SuppressWarnings("unchecked")
    protected static String mintToken(String email, String password) {
        String tokenUrl = KEYCLOAK.getAuthServerUrl()
                + "/realms/qrmenu/protocol/openid-connect/token";

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);

        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type",    "password");
        form.add("client_id",     "qrmenu-test-cli");
        form.add("client_secret", "qrmenu-test-cli-secret");
        form.add("username",      email);
        form.add("password",      password);

        HttpEntity<MultiValueMap<String, String>> request = new HttpEntity<>(form, headers);
        Map<String, Object> response = REST_TEMPLATE.postForObject(tokenUrl, request, Map.class);
        if (response == null || !response.containsKey("access_token")) {
            throw new IllegalStateException(
                    "Failed to mint token for " + email + ": response=" + response);
        }
        return (String) response.get("access_token");
    }

    /**
     * Convenience overload — all test-realm users share the password {@code "pw"}.
     */
    protected static String mintToken(String email) {
        return mintToken(email, "pw");
    }

    /**
     * Obtain a service-account access token for {@code qrmenu-backend} using
     * the client-credentials grant. Used for Keycloak Admin REST API calls.
     */
    @SuppressWarnings("unchecked")
    protected static String mintServiceAccountToken() {
        String tokenUrl = KEYCLOAK.getAuthServerUrl()
                + "/realms/qrmenu/protocol/openid-connect/token";

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);

        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type",    "client_credentials");
        form.add("client_id",     "qrmenu-backend");
        form.add("client_secret", "qrmenu-backend-test-secret");

        HttpEntity<MultiValueMap<String, String>> request = new HttpEntity<>(form, headers);
        Map<String, Object> response = REST_TEMPLATE.postForObject(tokenUrl, request, Map.class);
        if (response == null || !response.containsKey("access_token")) {
            throw new IllegalStateException(
                    "Failed to mint service-account token: response=" + response);
        }
        return (String) response.get("access_token");
    }

    // -------------------------------------------------------------------------
    // User sub constants (from the realm JSON — stable UUIDs)
    // -------------------------------------------------------------------------

    /** Keycloak sub for {@code owner-a@qrmenu.test} */
    public static final String SUB_OWNER_A        = "11111111-1111-1111-1111-111111111111";
    /** Keycloak sub for {@code owner-unverified@qrmenu.test} */
    public static final String SUB_OWNER_UNVERIFIED = "22222222-2222-2222-2222-222222222222";
    /** Keycloak sub for {@code manager-a@qrmenu.test} */
    public static final String SUB_MANAGER_A      = "33333333-3333-3333-3333-333333333333";
    /** Keycloak sub for {@code cashier-a@qrmenu.test} */
    public static final String SUB_CASHIER_A      = "44444444-4444-4444-4444-444444444444";
    /** Keycloak sub for {@code kitchen-a@qrmenu.test} */
    public static final String SUB_KITCHEN_A      = "55555555-5555-5555-5555-555555555555";
    /** Keycloak sub for {@code owner-b@qrmenu.test} */
    public static final String SUB_OWNER_B        = "66666666-6666-6666-6666-666666666666";
    /** Keycloak sub for {@code platform-admin@qrmenu.test} */
    public static final String SUB_PLATFORM_ADMIN = "77777777-7777-7777-7777-777777777777";

    // -------------------------------------------------------------------------
    // DB fixture constants (public IDs used for X-Restaurant-Id headers etc.)
    // -------------------------------------------------------------------------

    /** Public ID for Restaurant A (owner: owner-a@qrmenu.test) */
    public static final String RESTAURANT_A_PUBLIC_ID = "01KC2TEST0RESTAURANT0000A1";
    /** Public ID for Restaurant B (owner: owner-b@qrmenu.test) */
    public static final String RESTAURANT_B_PUBLIC_ID = "01KC2TEST0RESTAURANT0000B2";
}
