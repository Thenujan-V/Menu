package lk.qrmenu.auth.config;

import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * Translates a validated Keycloak JWT into a {@link JwtAuthenticationToken} carrying:
 * <ul>
 *   <li>{@code ROLE_PLATFORM_ADMIN} when the realm role is present (SA-01),</li>
 *   <li>a {@link JwtPrincipal} attribute for cheap claim access downstream.</li>
 * </ul>
 * Restaurant roles are NOT read from the JWT (D-15) — they are resolved per request from
 * the active {@code RestaurantUser} row.
 */
@Component
public class KeycloakJwtAuthenticationConverter implements Converter<Jwt, AbstractAuthenticationToken> {

    private static final String REALM_ADMIN_ROLE = "PLATFORM_ADMIN";

    @Override
    public AbstractAuthenticationToken convert(Jwt jwt) {
        Collection<GrantedAuthority> authorities = new ArrayList<>();
        boolean platformAdmin = false;

        Object realmAccess = jwt.getClaims().get("realm_access");
        if (realmAccess instanceof Map<?, ?> m) {
            Object roles = m.get("roles");
            if (roles instanceof List<?> list) {
                for (Object r : list) {
                    if (r == null) continue;
                    String role = r.toString();
                    if (REALM_ADMIN_ROLE.equals(role)) {
                        platformAdmin = true;
                        authorities.add(new SimpleGrantedAuthority("ROLE_" + REALM_ADMIN_ROLE));
                    }
                }
            }
        }

        String sub = jwt.getSubject();
        String email = jwt.getClaimAsString("email");
        String name = jwt.getClaimAsString("name");
        Boolean emailVerified = jwt.getClaim("email_verified");

        JwtAuthenticationToken token = new JwtAuthenticationToken(jwt, authorities, sub);
        token.setDetails(new JwtPrincipal(
                sub,
                email,
                name,
                Boolean.TRUE.equals(emailVerified),
                platformAdmin
        ));
        return token;
    }
}
