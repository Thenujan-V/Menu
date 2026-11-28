package lk.qrmenu.shared.config;

import lk.qrmenu.auth.config.KeycloakProperties;
import lk.qrmenu.auth.service.RegistrationProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * Enables type-safe binding for the Phase-2 configuration properties records. Living in
 * {@code shared.config} so a single @EnableConfigurationProperties keeps classpath scanning cheap.
 */
@Configuration
@EnableConfigurationProperties({
        KeycloakProperties.class,
        RegistrationProperties.class
})
public class AppPropertiesConfig {
}
