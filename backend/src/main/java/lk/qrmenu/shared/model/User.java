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
 * Local projection of a Keycloak staff/admin user. See docs/db/schema.md section 5 and
 * docs/db/handoff-phase-02.md.
 *
 * Passwords never live here (D-02). {@code keycloakSub} is the only trusted identity claim
 * and is the join key for every authenticated request.
 */
@Entity
@Table(name = "users")
public class User {

    public enum Status { ACTIVE, DISABLED }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "keycloak_sub", nullable = false, length = 64, unique = true)
    private String keycloakSub;

    @Column(name = "email", nullable = false, length = 255, unique = true)
    private String email;

    @Column(name = "name", length = 160)
    private String name;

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

    protected User() {}

    public static User create(String keycloakSub, String email, String name) {
        User u = new User();
        u.keycloakSub = keycloakSub;
        u.email = email;
        u.name = name;
        u.status = Status.ACTIVE;
        u.createdAt = Instant.now();
        u.updatedAt = u.createdAt;
        return u;
    }

    public void touch() { this.updatedAt = Instant.now(); }

    public void disable() { this.status = Status.DISABLED; touch(); }
    public void enable()  { this.status = Status.ACTIVE;   touch(); }

    public Long getId() { return id; }
    public String getKeycloakSub() { return keycloakSub; }
    public String getEmail() { return email; }
    public String getName() { return name; }
    public Status getStatus() { return status; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public Long getVersion() { return version; }

    public void setName(String name) { this.name = name; touch(); }
    public void setEmail(String email) { this.email = email; touch(); }
}
