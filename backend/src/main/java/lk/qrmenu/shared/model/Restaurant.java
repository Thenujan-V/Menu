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

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Restaurant aggregate (RE-01..RE-10, D-05, D-08, D-17, D-24).
 * <p>
 * Phase 3 extends this with profile, branding, contact, localisation, ordering toggles,
 * service charge + tax configuration, party cap, and publication lifecycle. See
 * {@code docs/db/schema.md} section 7.1 and {@code docs/db/handoff-phase-03.md}.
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

    /** Storage backend that owns a logo/cover blob (D-17). Mirrors DB CHECK. */
    public enum StorageProvider { LOCAL, S3, AZURE_BLOB }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "public_id", nullable = false, length = 26, unique = true)
    private String publicId;                 // ULID (Crockford base32)

    @Column(name = "name", nullable = false, length = 160)
    private String name;

    @Column(name = "description", columnDefinition = "TEXT")
    private String description;

    @Column(name = "address", length = 500)
    private String address;

    @Column(name = "phone", length = 32)
    private String phone;

    @Column(name = "email", length = 255)
    private String email;

    @Column(name = "slug", nullable = false, length = 64, unique = true)
    private String slug;

    @Column(name = "currency", nullable = false, length = 3)
    private String currency = "LKR";

    @Column(name = "language", nullable = false, length = 16)
    private String language = "en";

    @Enumerated(EnumType.STRING)
    @Column(name = "logo_storage_provider", length = 16)
    private StorageProvider logoStorageProvider;

    @Column(name = "logo_storage_key", length = 300)
    private String logoStorageKey;

    @Enumerated(EnumType.STRING)
    @Column(name = "cover_storage_provider", length = 16)
    private StorageProvider coverStorageProvider;

    @Column(name = "cover_storage_key", length = 300)
    private String coverStorageKey;

    @Column(name = "service_charge_enabled", nullable = false)
    private boolean serviceChargeEnabled = true;

    @Column(name = "service_charge_rate", nullable = false, precision = 5, scale = 2)
    private BigDecimal serviceChargeRate = new BigDecimal("10.00");

    @Column(name = "tax_enabled", nullable = false)
    private boolean taxEnabled = true;

    @Column(name = "tax_rate", nullable = false, precision = 5, scale = 2)
    private BigDecimal taxRate = new BigDecimal("10.00");

    @Column(name = "tax_label", nullable = false, length = 40)
    private String taxLabel = "Tax";

    @Column(name = "max_parties_per_table", nullable = false)
    private int maxPartiesPerTable = 4;

    @Column(name = "ordering_enabled", nullable = false)
    private boolean orderingEnabled = true;

    @Column(name = "allow_orders_when_closed", nullable = false)
    private boolean allowOrdersWhenClosed = false;

    @Column(name = "published", nullable = false)
    private boolean published = false;

    @Column(name = "published_at")
    private Instant publishedAt;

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

    private void touch() { this.updatedAt = Instant.now(); }

    // --- Getters ---
    public Long getId() { return id; }
    public String getPublicId() { return publicId; }
    public String getName() { return name; }
    public String getDescription() { return description; }
    public String getAddress() { return address; }
    public String getPhone() { return phone; }
    public String getEmail() { return email; }
    public String getSlug() { return slug; }
    public String getCurrency() { return currency; }
    public String getLanguage() { return language; }
    public StorageProvider getLogoStorageProvider() { return logoStorageProvider; }
    public String getLogoStorageKey() { return logoStorageKey; }
    public StorageProvider getCoverStorageProvider() { return coverStorageProvider; }
    public String getCoverStorageKey() { return coverStorageKey; }
    public boolean isServiceChargeEnabled() { return serviceChargeEnabled; }
    public BigDecimal getServiceChargeRate() { return serviceChargeRate; }
    public boolean isTaxEnabled() { return taxEnabled; }
    public BigDecimal getTaxRate() { return taxRate; }
    public String getTaxLabel() { return taxLabel; }
    public int getMaxPartiesPerTable() { return maxPartiesPerTable; }
    public boolean isOrderingEnabled() { return orderingEnabled; }
    public boolean isAllowOrdersWhenClosed() { return allowOrdersWhenClosed; }
    public boolean isPublished() { return published; }
    public Instant getPublishedAt() { return publishedAt; }
    public Status getStatus() { return status; }
    public String getTimezone() { return timezone; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public Long getVersion() { return version; }

    // --- Mutators (profile) ---
    public void setStatus(Status s) { this.status = s; touch(); }
    public void setName(String n) { this.name = n; touch(); }
    public void setDescription(String d) { this.description = d; touch(); }
    public void setAddress(String a) { this.address = a; touch(); }
    public void setPhone(String p) { this.phone = p; touch(); }
    public void setEmail(String e) { this.email = e; touch(); }
    public void setSlug(String s) { this.slug = s; touch(); }
    public void setCurrency(String c) { this.currency = c; touch(); }
    public void setLanguage(String l) { this.language = l; touch(); }
    public void setTimezone(String tz) { this.timezone = tz; touch(); }
    public void setServiceChargeEnabled(boolean v) { this.serviceChargeEnabled = v; touch(); }
    public void setServiceChargeRate(BigDecimal r) { this.serviceChargeRate = r; touch(); }
    public void setTaxEnabled(boolean v) { this.taxEnabled = v; touch(); }
    public void setTaxRate(BigDecimal r) { this.taxRate = r; touch(); }
    public void setTaxLabel(String l) { this.taxLabel = l; touch(); }
    public void setMaxPartiesPerTable(int n) { this.maxPartiesPerTable = n; touch(); }
    public void setOrderingEnabled(boolean v) { this.orderingEnabled = v; touch(); }
    public void setAllowOrdersWhenClosed(boolean v) { this.allowOrdersWhenClosed = v; touch(); }

    /** Sets (provider, key) pair atomically — either both non-null or both null (DB CHECK). */
    public void setLogo(StorageProvider provider, String key) {
        this.logoStorageProvider = provider;
        this.logoStorageKey = key;
        touch();
    }

    public void setCover(StorageProvider provider, String key) {
        this.coverStorageProvider = provider;
        this.coverStorageKey = key;
        touch();
    }

    /** Publish: both flag and timestamp are set atomically (DB CHECK enforces the pair). */
    public void publish() {
        this.published = true;
        this.publishedAt = Instant.now();
        touch();
    }

    /** Unpublish clears both — the CHECK allows published=0 with published_at NULL. */
    public void unpublish() {
        this.published = false;
        this.publishedAt = null;
        touch();
    }
}
