package lk.qrmenu.shared.config;

import lk.qrmenu.auth.config.KeycloakJwtAuthenticationConverter;
import lk.qrmenu.auth.config.StaffMembershipFilter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

/**
 * Two Spring Security filter chains per docs/architecture.md section 4.
 * <ul>
 *   <li>Chain A: {@code /api/public/**} — customer traffic, no JWT. Phase 4 adds the customer-session
 *       filter and rate-limit integration; here we just permit traffic through.</li>
 *   <li>Chain B: {@code /api/**} (staff) — OAuth2 resource server + JWT, then the
 *       {@link StaffMembershipFilter} resolves the local user, validates {@code X-Restaurant-Id}
 *       against membership and sets the {@code TenantContext}.</li>
 * </ul>
 * JWT validation activates when {@code app.security.oauth2-enabled=true} AND a real
 * {@code issuer-uri} is configured. In dev/test without Keycloak, every staff endpoint is
 * permit-all so the backend still boots.
 */
@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

    /** Chain A: public customer API. Permissive here — tenant resolution happens in Phase 4. */
    @Bean
    @Order(1)
    SecurityFilterChain publicChain(HttpSecurity http) throws Exception {
        http
                .securityMatcher("/api/public/**")
                .csrf(csrf -> csrf.disable())
                .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(a -> a.anyRequest().permitAll());
        return http.build();
    }

    /** Chain B: staff API — JWT + membership + tenant. */
    @Bean
    @Order(2)
    SecurityFilterChain staffChain(HttpSecurity http,
                                   KeycloakJwtAuthenticationConverter jwtConverter,
                                   StaffMembershipFilter staffMembershipFilter,
                                   @Value("${app.security.oauth2-enabled:false}") boolean oauth2Enabled) throws Exception {
        http
                .securityMatcher("/api/**")
                .csrf(csrf -> csrf.disable())
                .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(a -> {
                    if (oauth2Enabled) {
                        a.requestMatchers("/api/auth/register", "/api/auth/verify-email/resend").permitAll()
                                .anyRequest().authenticated();
                    } else {
                        // Dev / unit-test mode: allow everything through so endpoints can be exercised
                        // without a real Keycloak. Integration tests flip oauth2-enabled=true.
                        a.anyRequest().permitAll();
                    }
                });

        if (oauth2Enabled) {
            http.oauth2ResourceServer(o -> o.jwt(j -> j.jwtAuthenticationConverter(jwtConverter)));
            // Must run AFTER BearerTokenAuthenticationFilter so the JWT is in the SecurityContext
            // when we read it to resolve local user + membership.
            http.addFilterAfter(staffMembershipFilter, BearerTokenAuthenticationFilter.class);
        } else {
            // No JWT filter in this chain; place after the usual anonymous filter position.
            http.addFilterAfter(staffMembershipFilter, AnonymousAuthenticationFilter.class);
        }
        return http.build();
    }

    /** Chain C: catch-all — actuator, swagger, media, error pages. */
    @Bean
    @Order(10)
    SecurityFilterChain defaultChain(HttpSecurity http) throws Exception {
        http
                .csrf(csrf -> csrf.disable())
                .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(a -> a
                        .requestMatchers(
                                "/actuator/**",
                                "/media/**",
                                "/v3/api-docs/**",
                                "/swagger-ui/**",
                                "/swagger-ui.html",
                                "/error"
                        ).permitAll()
                        .anyRequest().permitAll()
                );
        return http.build();
    }
}
