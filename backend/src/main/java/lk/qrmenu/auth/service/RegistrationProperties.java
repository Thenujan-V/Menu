package lk.qrmenu.auth.service;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * D-11: when {@code requiresApproval=true}, newly registered restaurants land in
 * {@code PENDING_APPROVAL} after email verification; otherwise {@code PENDING_VERIFICATION}.
 */
@ConfigurationProperties(prefix = "app.registration")
public record RegistrationProperties(
        boolean requiresApproval,
        /** Whether to send the Keycloak VERIFY_EMAIL execute-actions email. Default true. */
        boolean sendVerifyEmail
) {
    public RegistrationProperties {
        // defaults applied by Spring when missing in yml
    }
}
