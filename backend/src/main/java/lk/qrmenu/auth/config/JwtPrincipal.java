package lk.qrmenu.auth.config;

/**
 * Convenience wrapper around a validated JWT. Lives in {@code SecurityContextHolder} as the
 * {@code Authentication.getPrincipal()} via Spring's default {@code JwtAuthenticationToken}.
 * We don't subclass the token; this record is for carrying Keycloak claims through the stack.
 */
public record JwtPrincipal(
        String sub,
        String email,
        String name,
        boolean emailVerified,
        boolean platformAdmin
) {
    public static final String ATTR = "lk.qrmenu.jwtPrincipal";
}
