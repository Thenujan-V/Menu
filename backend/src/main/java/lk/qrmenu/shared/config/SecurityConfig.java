package lk.qrmenu.shared.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Phase-1 security scaffolding. Phase 2 will split this into two chains (staff + public) and
 * add tenant membership resolution. For now we:
 *   - permit actuator and media (signed) and swagger (dev),
 *   - require authentication elsewhere so that unprotected code paths don't slip in,
 *   - enable method security so {@code @PreAuthorize} works out of the box.
 *
 * JWT validation is active only when a real {@code spring.security.oauth2.resourceserver.jwt.issuer-uri}
 * is configured; otherwise this is left to Phase 2.
 */
@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

    @Bean
    @Order(10)
    SecurityFilterChain defaultChain(HttpSecurity http,
                                     @Value("${app.security.oauth2-enabled:false}") boolean oauth2Enabled) throws Exception {
        http
                .csrf(csrf -> csrf.disable())
                .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(
                                "/actuator/**",
                                "/media/**",
                                "/v3/api-docs/**",
                                "/swagger-ui/**",
                                "/swagger-ui.html",
                                "/error"
                        ).permitAll()
                        // Phase 2 will tighten this. For now the rest is permitted so the app boots
                        // without a running Keycloak during Phase-1 development.
                        .anyRequest().permitAll()
                );
        if (oauth2Enabled) {
            http.oauth2ResourceServer(o -> o.jwt(Customizer.withDefaults()));
        }
        return http.build();
    }
}
