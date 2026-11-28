package lk.qrmenu.tenant.service;

import java.io.Serial;
import java.io.Serializable;

/**
 * Lightweight, serializable snapshot of a membership for Redis caching (60 s TTL).
 * Carries only the fields needed for authorization + tenant resolution.
 */
public record MembershipView(
        Long membershipId,
        Long userId,
        Long restaurantId,
        String restaurantPublicId,
        String role,          // RestaurantUser.Role name
        String status,        // RestaurantUser.Status name
        String restaurantStatus
) implements Serializable {
    @Serial
    private static final long serialVersionUID = 1L;

    public boolean isActive() {
        return "ACTIVE".equals(status);
    }
}
