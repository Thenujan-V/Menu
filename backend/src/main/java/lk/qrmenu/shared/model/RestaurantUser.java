package lk.qrmenu.shared.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.time.Instant;

/**
 * Many-to-many membership (D-15) linking a {@link User} to a {@link Restaurant} with a role.
 * Role lives in the DB, never in the Keycloak token (D-15).
 *
 * Phase-2 note: {@code restaurantId} is NOT yet annotated with {@code @TenantId}. The Phase-2
 * reads are explicit by (restaurantId, userId) and run outside any tenant context (e.g. {@code /api/me}
 * lists a user's restaurants across tenants). The annotation is added in Phase 3 when the first
 * {@code @TenantId}-filtered repository arrives (see docs/db/handoff-phase-02.md point 3).
 */
@Entity
@Table(name = "restaurant_users")
public class RestaurantUser {

    public enum Role {
        OWNER, MANAGER, CASHIER, KITCHEN;

        /** Ordinal: lower = higher privilege. Used by the role-escalation guard (AC9). */
        public int level() {
            return switch (this) {
                case OWNER -> 0;
                case MANAGER -> 1;
                case CASHIER -> 2;
                case KITCHEN -> 2;
            };
        }
    }

    public enum Status { ACTIVE, INACTIVE }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "restaurant_id", nullable = false)
    private Long restaurantId;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Enumerated(EnumType.STRING)
    @Column(name = "role", nullable = false, length = 16)
    private Role role;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 16)
    private Status status = Status.ACTIVE;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    protected RestaurantUser() {}

    public static RestaurantUser create(Long restaurantId, Long userId, Role role, Status status) {
        RestaurantUser m = new RestaurantUser();
        m.restaurantId = restaurantId;
        m.userId = userId;
        m.role = role;
        m.status = status;
        m.createdAt = Instant.now();
        m.updatedAt = m.createdAt;
        return m;
    }

    public void setRole(Role role) { this.role = role; this.updatedAt = Instant.now(); }
    public void setStatus(Status status) { this.status = status; this.updatedAt = Instant.now(); }

    public Long getId() { return id; }
    public Long getRestaurantId() { return restaurantId; }
    public Long getUserId() { return userId; }
    public Role getRole() { return role; }
    public Status getStatus() { return status; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public Long getVersion() { return version; }
}
