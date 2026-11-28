package lk.qrmenu.shared.model;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;

/**
 * Transactional outbox row (D-18). Written in the same tx as the business change;
 * picked up by the outbox relay after commit.
 *
 * Deliberately tenant-less at JPA level: {@code restaurant_id} is nullable for
 * platform events (see docs/db/schema.md section 4.1).
 */
@Entity
@Table(name = "outbox_event")
public class OutboxEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "public_id", nullable = false, length = 26, unique = true)
    private String publicId;                  // ULID

    @Column(name = "restaurant_id")
    private Long restaurantId;                // nullable for platform events

    @Column(name = "aggregate_type", nullable = false, length = 64)
    private String aggregateType;

    @Column(name = "aggregate_id", nullable = false, length = 64)
    private String aggregateId;

    @Column(name = "event_type", nullable = false, length = 80)
    private String eventType;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "payload", columnDefinition = "json", nullable = false)
    private String payload;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 16)
    private OutboxStatus status = OutboxStatus.PENDING;

    @Column(name = "attempts", nullable = false)
    private int attempts = 0;

    @Column(name = "available_at", nullable = false)
    private Instant availableAt = Instant.now();

    @Column(name = "sent_at")
    private Instant sentAt;

    @Column(name = "last_error", length = 500)
    private String lastError;

    @Column(name = "idempotency_key", length = 128, unique = true)
    private String idempotencyKey;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    protected OutboxEvent() {}

    public static OutboxEvent create(String publicId, Long restaurantId, String aggregateType,
                                     String aggregateId, String eventType, String payload,
                                     String idempotencyKey) {
        OutboxEvent e = new OutboxEvent();
        e.publicId = publicId;
        e.restaurantId = restaurantId;
        e.aggregateType = aggregateType;
        e.aggregateId = aggregateId;
        e.eventType = eventType;
        e.payload = payload;
        e.idempotencyKey = idempotencyKey;
        e.status = OutboxStatus.PENDING;
        e.availableAt = Instant.now();
        e.createdAt = e.availableAt;
        return e;
    }

    public void markSent() {
        this.status = OutboxStatus.SENT;
        this.sentAt = Instant.now();
        this.lastError = null;
    }

    /** Schedule a retry with the provided delay. */
    public void markFailed(String error, long backoffSeconds) {
        this.attempts++;
        this.lastError = error == null ? null : (error.length() > 500 ? error.substring(0, 500) : error);
        this.availableAt = Instant.now().plusSeconds(backoffSeconds);
        // Status stays PENDING so the relay retries. Only move to FAILED on terminal give-up.
    }

    public void markTerminalFailure(String error) {
        this.attempts++;
        this.status = OutboxStatus.FAILED;
        this.lastError = error == null ? null : (error.length() > 500 ? error.substring(0, 500) : error);
    }

    public Long getId() { return id; }
    public String getPublicId() { return publicId; }
    public Long getRestaurantId() { return restaurantId; }
    public String getAggregateType() { return aggregateType; }
    public String getAggregateId() { return aggregateId; }
    public String getEventType() { return eventType; }
    public String getPayload() { return payload; }
    public OutboxStatus getStatus() { return status; }
    public int getAttempts() { return attempts; }
    public Instant getAvailableAt() { return availableAt; }
    public Instant getSentAt() { return sentAt; }
    public String getLastError() { return lastError; }
    public String getIdempotencyKey() { return idempotencyKey; }
    public Instant getCreatedAt() { return createdAt; }
}
