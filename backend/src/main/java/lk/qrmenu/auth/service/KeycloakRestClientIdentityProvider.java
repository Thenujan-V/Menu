package lk.qrmenu.auth.service;

import lk.qrmenu.auth.config.KeycloakProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Spring {@code RestClient}-based implementation of {@link IdentityProviderClient} (D-02).
 * <p>
 * Active only when {@code app.keycloak.enabled=true}. In dev/test without a real Keycloak,
 * {@link NoopIdentityProviderClient} is used instead.
 */
@Component
@ConditionalOnProperty(prefix = "app.keycloak", name = "enabled", havingValue = "true")
public class KeycloakRestClientIdentityProvider implements IdentityProviderClient {

    private static final Logger log = LoggerFactory.getLogger(KeycloakRestClientIdentityProvider.class);

    private final KeycloakProperties props;
    private final RestClient restClient;

    // Client-credentials token cache
    private final ReentrantLock tokenLock = new ReentrantLock();
    private volatile String cachedToken;
    private volatile Instant tokenExpiresAt = Instant.EPOCH;

    public KeycloakRestClientIdentityProvider(KeycloakProperties props) {
        this.props = props;
        this.restClient = RestClient.builder()
                .baseUrl(props.serverUrl())
                .build();
    }

    @Override
    public String createUser(CreateUserCommand cmd) {
        Map<String, Object> body = new HashMap<>();
        body.put("username", cmd.email());
        body.put("email", cmd.email());
        body.put("firstName", cmd.firstName());
        body.put("lastName", cmd.lastName());
        body.put("enabled", true);
        body.put("emailVerified", cmd.emailVerified());
        if (cmd.requiredActions() != null && !cmd.requiredActions().isEmpty()) {
            body.put("requiredActions", cmd.requiredActions());
        }
        if (cmd.password() != null && !cmd.password().isBlank()) {
            body.put("credentials", List.of(Map.of(
                    "type", "password",
                    "value", cmd.password(),
                    "temporary", cmd.temporaryPassword()
            )));
        }

        try {
            var resp = restClient.post()
                    .uri(adminUsersPath())
                    .headers(h -> h.setBearerAuth(serviceAccountToken()))
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .toBodilessEntity();

            URI location = resp.getHeaders().getLocation();
            if (location == null) {
                throw new IdentityProviderUnavailableException("Keycloak did not return Location header");
            }
            String path = location.getPath();
            return path.substring(path.lastIndexOf('/') + 1);
        } catch (HttpClientErrorException.Conflict e) {
            throw new EmailAlreadyExistsException("Email already exists in Keycloak");
        } catch (HttpStatusCodeException e) {
            // 4xx other than 409 — treat as upstream; never leak details
            log.warn("Keycloak createUser failed status={} body={}", e.getStatusCode(), e.getResponseBodyAsString());
            if (e.getStatusCode() == HttpStatus.CONFLICT) {
                throw new EmailAlreadyExistsException("Email already exists");
            }
            throw new IdentityProviderUnavailableException("Keycloak createUser failed: " + e.getStatusCode());
        } catch (ResourceAccessException e) {
            throw new IdentityProviderUnavailableException("Keycloak unreachable", e);
        }
    }

    @Override
    public void sendExecuteActionsEmail(String keycloakSub, List<String> actions) {
        try {
            restClient.put()
                    .uri(adminUsersPath() + "/" + keycloakSub + "/execute-actions-email")
                    .headers(h -> h.setBearerAuth(serviceAccountToken()))
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(actions == null ? Collections.emptyList() : actions)
                    .retrieve()
                    .toBodilessEntity();
        } catch (HttpStatusCodeException | ResourceAccessException e) {
            log.warn("Keycloak execute-actions-email failed sub={} err={}", keycloakSub, e.getMessage());
            // Non-fatal; caller may retry via resend-invite
        }
    }

    @Override
    public void disableUser(String keycloakSub) {
        updateEnabled(keycloakSub, false);
    }

    @Override
    public void enableUser(String keycloakSub) {
        updateEnabled(keycloakSub, true);
    }

    private void updateEnabled(String keycloakSub, boolean enabled) {
        try {
            restClient.put()
                    .uri(adminUsersPath() + "/" + keycloakSub)
                    .headers(h -> h.setBearerAuth(serviceAccountToken()))
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("enabled", enabled))
                    .retrieve()
                    .toBodilessEntity();
        } catch (HttpClientErrorException.NotFound e) {
            log.warn("Keycloak user {} not found when setting enabled={}", keycloakSub, enabled);
        } catch (HttpStatusCodeException | ResourceAccessException e) {
            log.warn("Keycloak setEnabled sub={} enabled={} failed: {}", keycloakSub, enabled, e.getMessage());
            throw new IdentityProviderUnavailableException("Keycloak setEnabled failed");
        }
    }

    @Override
    public void deleteUser(String keycloakSub) {
        try {
            restClient.delete()
                    .uri(adminUsersPath() + "/" + keycloakSub)
                    .headers(h -> h.setBearerAuth(serviceAccountToken()))
                    .retrieve()
                    .toBodilessEntity();
        } catch (HttpClientErrorException.NotFound e) {
            log.info("Keycloak user {} already gone during delete", keycloakSub);
        } catch (HttpStatusCodeException | ResourceAccessException e) {
            // Compensation path — log loudly, do not throw. Orphan sweeper picks it up.
            log.error("Keycloak deleteUser compensation failed sub={} err={}", keycloakSub, e.getMessage());
        }
    }

    // --- internal ---

    private String adminUsersPath() {
        return "/admin/realms/" + props.realm() + "/users";
    }

    private String serviceAccountToken() {
        Instant now = Instant.now();
        if (cachedToken != null && now.isBefore(tokenExpiresAt.minus(Duration.ofSeconds(30)))) {
            return cachedToken;
        }
        tokenLock.lock();
        try {
            if (cachedToken != null && now.isBefore(tokenExpiresAt.minus(Duration.ofSeconds(30)))) {
                return cachedToken;
            }
            MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
            form.add("grant_type", "client_credentials");
            form.add("client_id", props.clientId());
            form.add("client_secret", props.clientSecret());

            try {
                @SuppressWarnings("unchecked")
                Map<String, Object> resp = restClient.post()
                        .uri("/realms/" + props.realm() + "/protocol/openid-connect/token")
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .body(form)
                        .retrieve()
                        .body(Map.class);
                if (resp == null || !resp.containsKey("access_token")) {
                    throw new IdentityProviderUnavailableException("Keycloak token response missing access_token");
                }
                this.cachedToken = (String) resp.get("access_token");
                Number expiresIn = (Number) resp.getOrDefault("expires_in", 60);
                this.tokenExpiresAt = Instant.now().plusSeconds(expiresIn.longValue());
                return cachedToken;
            } catch (HttpStatusCodeException | ResourceAccessException e) {
                throw new IdentityProviderUnavailableException("Keycloak token endpoint failed", e);
            }
        } finally {
            tokenLock.unlock();
        }
    }
}
