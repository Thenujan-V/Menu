package lk.qrmenu.auth.service;

import java.util.List;

/**
 * Port for the external identity provider (Keycloak 18.0.2 by D-02). The implementation
 * in this package uses Spring {@code RestClient} against Keycloak's Admin REST API.
 * <p>
 * Never implement with {@code keycloak-admin-client}: its 18.x line is Jakarta-incompatible
 * with Spring Boot 4 (D-02).
 */
public interface IdentityProviderClient {

    /**
     * Create a Keycloak user. Returns the newly-assigned subject (uuid string).
     * Throws {@link EmailAlreadyExistsException} on 409, {@link IdentityProviderUnavailableException}
     * for 5xx / network errors.
     */
    String createUser(CreateUserCommand cmd);

    /** Send the Keycloak execute-actions email (VERIFY_EMAIL, UPDATE_PASSWORD, ...). Best effort. */
    void sendExecuteActionsEmail(String keycloakSub, List<String> actions);

    /** Disable a Keycloak user (AU-07). Best effort; logs on failure, does not throw for 404. */
    void disableUser(String keycloakSub);

    /** Enable a Keycloak user. */
    void enableUser(String keycloakSub);

    /** Hard delete (used only as registration compensation when the DB tx fails). */
    void deleteUser(String keycloakSub);

    record CreateUserCommand(
            String email,
            String firstName,
            String lastName,
            String password,       // nullable -> no credential, user must reset via actions email
            boolean temporaryPassword,
            boolean emailVerified,
            List<String> requiredActions
    ) {}

    class EmailAlreadyExistsException extends RuntimeException {
        public EmailAlreadyExistsException(String msg) { super(msg); }
    }

    class IdentityProviderUnavailableException extends RuntimeException {
        public IdentityProviderUnavailableException(String msg, Throwable cause) { super(msg, cause); }
        public IdentityProviderUnavailableException(String msg) { super(msg); }
    }
}
