package lk.qrmenu.auth.dto;

import java.time.Instant;

/**
 * Staff member projection returned by /api/staff endpoints.
 * <p>
 * Phase-2 note: the OpenAPI spec lists statuses {@code [ACTIVE, DISABLED, INVITED]}, but the
 * DB CHECK constraint in V6 only permits {@code ACTIVE | INACTIVE}. In this phase we use the DB
 * values verbatim; the richer vocabulary arrives in Phase 3 together with the invite-token
 * columns. Clients should treat {@code INACTIVE} as equivalent to {@code DISABLED}.
 */
public record StaffDto(
        String id,              // RestaurantUser row id (stringified)
        String userPublicId,    // Keycloak sub for now (no public id on users table in Phase 2)
        String email,
        String displayName,
        String role,
        String status,
        Instant createdAt
) {}
