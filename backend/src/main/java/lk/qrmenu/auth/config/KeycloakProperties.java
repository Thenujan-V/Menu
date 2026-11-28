package lk.qrmenu.auth.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configuration for Keycloak Admin REST access. Values live in {@code application.yml}
 * under the {@code app.keycloak.*} namespace. D-02: no {@code keycloak-admin-client} jar.
 */
@ConfigurationProperties(prefix = "app.keycloak")
public record KeycloakProperties(
        /** Base server URL, e.g. {@code http://localhost:8080} (Keycloak 18 has no /auth prefix). */
        String serverUrl,

        /** Realm name, e.g. {@code qrmenu}. */
        String realm,

        /** Client-credentials client id for the backend service account. */
        String clientId,

        /** Client-credentials secret. */
        String clientSecret,

        /** Whether to actually call Keycloak. When false, the no-op stub is used (local/dev without KC). */
        boolean enabled,

        /** HTTP timeout for admin calls (seconds). */
        int timeoutSeconds
) {
    public KeycloakProperties {
        if (timeoutSeconds <= 0) timeoutSeconds = 5;
    }
}
