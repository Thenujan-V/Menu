package lk.qrmenu.auth.config;

/**
 * Per-request context populated by {@link StaffMembershipFilter}. Exposed as a request attribute
 * so controllers / services can read the resolved local user id, membership and role without
 * re-hitting the DB.
 */
public record StaffAuthenticationContext(
        Long localUserId,
        String keycloakSub,
        String email,
        boolean emailVerified,
        boolean platformAdmin,
        Long restaurantId,            // null when no X-Restaurant-Id (e.g. /api/me)
        String restaurantPublicId,    // null when no X-Restaurant-Id
        String role,                  // null when no membership context
        Long membershipId
) {
    public static final String ATTR = "lk.qrmenu.staffContext";
}
