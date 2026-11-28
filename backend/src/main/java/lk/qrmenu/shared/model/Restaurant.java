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
 * Minimal Phase-2 restaurant row — richer columns (tax/service charge, branding, etc.) come
 * in Phase 3. See docs/db/schema.md section 7.1 and docs/db/handoff-phase-02.md.
 */
@Entity
@Table(name = "restaurants")
public class Restaurant {

    public enum Status {
        PENDING_VERIFICATION,
        PENDING_APPROVAL,
        ACTIVE,
        SUSPENDED
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "public_id", nullable = false, length = 26, unique = true)
    private String publicId;                 // ULID (Crockford base32)

    @Column(name = "name", nullable = false, length = 160)
    private String name;

    @Column(name = "slug", nullable = false, length = 64, unique = true)
    private String slug;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 24)
    private Status status = Status.PENDING_VERIFICATION;

    @Column(name = "timezone", nullable = false, length = 64)
    private String timezone = "Asia/Colombo";

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    protected Restaurant() {}

    public static Restaurant create(String publicId, String name, String slug, Status status, String timezone) {
        Restaurant r = new Restaurant();
        r.publicId = publicId;
        r.name = name;
        r.slug = slug;
        r.status = status;
        r.timezone = timezone == null ? "Asia/Colombo" : timezone;
        r.createdAt = Instant.now();
        r.updatedAt = r.createdAt;
        return r;
    }

    public void activate() { this.status = Status.ACTIVE; this.updatedAt = Instant.now(); }

    public Long getId() { return id; }
    public String getPublicId() { return publicId; }
    public String getName() { return name; }
    public String getSlug() { return slug; }
    public Status getStatus() { return status; }
    public String getTimezone() { return timezone; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public Long getVersion() { return version; }

    public void setStatus(Status s) { this.status = s; this.updatedAt = Instant.now(); }
    public void setName(String n) { this.name = n; this.updatedAt = Instant.now(); }
}
