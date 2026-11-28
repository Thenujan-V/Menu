package lk.qrmenu.auth.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.UUID;

/**
 * No-op Keycloak client for local dev / unit tests where no Keycloak is reachable.
 * Generates a random {@code sub} for created users and logs other operations.
 * <p>
 * Active when {@code app.keycloak.enabled=false} (the default outside prod/dev-with-kc).
 */
@Component
@ConditionalOnProperty(prefix = "app.keycloak", name = "enabled", havingValue = "false", matchIfMissing = true)
public class NoopIdentityProviderClient implements IdentityProviderClient {

    private static final Logger log = LoggerFactory.getLogger(NoopIdentityProviderClient.class);

    @Override
    public String createUser(CreateUserCommand cmd) {
        String sub = UUID.randomUUID().toString();
        log.info("noop-keycloak createUser email={} -> sub={}", cmd.email(), sub);
        return sub;
    }

    @Override
    public void sendExecuteActionsEmail(String keycloakSub, List<String> actions) {
        log.info("noop-keycloak execute-actions sub={} actions={}", keycloakSub, actions);
    }

    @Override
    public void disableUser(String keycloakSub) {
        log.info("noop-keycloak disable sub={}", keycloakSub);
    }

    @Override
    public void enableUser(String keycloakSub) {
        log.info("noop-keycloak enable sub={}", keycloakSub);
    }

    @Override
    public void deleteUser(String keycloakSub) {
        log.info("noop-keycloak delete sub={}", keycloakSub);
    }
}
