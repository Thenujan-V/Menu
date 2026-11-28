package lk.qrmenu.shared.model;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;

/**
 * One row per (scope, key) idempotent request. Rule 3.
 * See docs/db/schema.md section 4.2 and docs/architecture.md section 3.8.
 *
 * NB: the schema doc keeps this table tenant-scoped (unique per restaurant). For Phase 1
 * we expose a simpler (scope, key) uniqueness; the Phase 6 migration can extend to add
 * {@code restaurant_id} without rewriting the service API.
 */
@Entity
@Table(name = "idempotency_record",
        uniqueConstraints = @UniqueConstraint(name = "uk_idem_scope_key", columnNames = {"scope", "key_value"}))
public class IdempotencyRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "key_value", nullable = false, length = 128)
    private String key;

    @Column(name = "scope", nullable = false, length = 40)
    private String scope;

    @Column(name = "request_hash", nullable = false, length = 64)
    private String requestHash;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "response_json", columnDefinition = "json")
    private String responseJson;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    protected IdempotencyRecord() {}

    public static IdempotencyRecord create(String scope, String key, String requestHash) {
        IdempotencyRecord r = new IdempotencyRecord();
        r.scope = scope;
        r.key = key;
        r.requestHash = requestHash;
        r.createdAt = Instant.now();
        return r;
    }

    public void setResponseJson(String responseJson) { this.responseJson = responseJson; }

    public Long getId() { return id; }
    public String getKey() { return key; }
    public String getScope() { return scope; }
    public String getRequestHash() { return requestHash; }
    public String getResponseJson() { return responseJson; }
    public Instant getCreatedAt() { return createdAt; }
}
