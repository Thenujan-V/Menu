package lk.qrmenu.shared.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;

/**
 * Append-only audit trail. See docs/db/schema.md section 4.3.
 *
 * NOT marked {@link org.hibernate.annotations.TenantId} because {@code restaurant_id} is
 * nullable here (platform-scope actions). Audit writes bypass the tenant filter by design —
 * see docs/db/schema.md section 1.5 whitelist.
 */
@Entity
@Table(name = "audit_log")
public class AuditLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "restaurant_id")
    private Long restaurantId;         // nullable for platform actions

    @Column(name = "actor_user_id")
    private Long actorUserId;

    @Column(name = "actor_type", nullable = false, length = 24)
    private String actorType;          // PLATFORM_ADMIN | STAFF | SYSTEM | CUSTOMER

    @Column(name = "action", nullable = false, length = 80)
    private String action;

    @Column(name = "target_type", nullable = false, length = 48)
    private String targetType;

    @Column(name = "target_id")
    private Long targetId;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "details_json", columnDefinition = "json")
    private String detailsJson;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    protected AuditLog() {}

    public static AuditLog create(Long restaurantId, Long actorUserId, String actorType,
                                  String action, String targetType, Long targetId, String detailsJson) {
        AuditLog a = new AuditLog();
        a.restaurantId = restaurantId;
        a.actorUserId = actorUserId;
        a.actorType = actorType;
        a.action = action;
        a.targetType = targetType;
        a.targetId = targetId;
        a.detailsJson = detailsJson;
        a.createdAt = Instant.now();
        return a;
    }

    public Long getId() { return id; }
    public Long getRestaurantId() { return restaurantId; }
    public Long getActorUserId() { return actorUserId; }
    public String getActorType() { return actorType; }
    public String getAction() { return action; }
    public String getTargetType() { return targetType; }
    public Long getTargetId() { return targetId; }
    public String getDetailsJson() { return detailsJson; }
    public Instant getCreatedAt() { return createdAt; }
}
