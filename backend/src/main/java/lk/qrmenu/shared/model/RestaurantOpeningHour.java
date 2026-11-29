package lk.qrmenu.shared.model;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Converter;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import org.hibernate.annotations.TenantId;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalTime;

/**
 * Opening-hour interval for a restaurant (RE-05, D-24). Multiple intervals per day are allowed.
 * Non-overlap is a service-layer invariant (see {@code OpeningHoursService}).
 *
 * <p>Tenant-scoped via Hibernate 7 {@link TenantId} on {@code restaurant_id} (D-22).
 */
@Entity
@Table(name = "restaurant_opening_hours")
public class RestaurantOpeningHour {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @TenantId
    @Column(name = "restaurant_id", nullable = false, updatable = false)
    private Long restaurantId;

    /** ISO day of week (Mon=1..Sun=7); persisted as TINYINT UNSIGNED. */
    @Convert(converter = DayOfWeekIsoConverter.class)
    @Column(name = "day_of_week", nullable = false)
    private DayOfWeek dayOfWeek;

    @Column(name = "opens_at", nullable = false)
    private LocalTime opensAt = LocalTime.MIDNIGHT;

    @Column(name = "closes_at", nullable = false)
    private LocalTime closesAt = LocalTime.MIDNIGHT;

    @Column(name = "crosses_midnight", nullable = false)
    private boolean crossesMidnight = false;

    @Column(name = "closed", nullable = false)
    private boolean closed = false;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    protected RestaurantOpeningHour() {}

    public static RestaurantOpeningHour create(Long restaurantId, DayOfWeek day,
                                               LocalTime opensAt, LocalTime closesAt,
                                               boolean crossesMidnight, boolean closed) {
        RestaurantOpeningHour h = new RestaurantOpeningHour();
        h.restaurantId = restaurantId;
        h.dayOfWeek = day;
        h.opensAt = opensAt == null ? LocalTime.MIDNIGHT : opensAt;
        h.closesAt = closesAt == null ? LocalTime.MIDNIGHT : closesAt;
        h.crossesMidnight = crossesMidnight;
        h.closed = closed;
        h.createdAt = Instant.now();
        h.updatedAt = h.createdAt;
        return h;
    }

    public Long getId() { return id; }
    public Long getRestaurantId() { return restaurantId; }
    public DayOfWeek getDayOfWeek() { return dayOfWeek; }
    public LocalTime getOpensAt() { return opensAt; }
    public LocalTime getClosesAt() { return closesAt; }
    public boolean isCrossesMidnight() { return crossesMidnight; }
    public boolean isClosed() { return closed; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public Long getVersion() { return version; }

    /** JPA converter: {@link DayOfWeek} ↔ ISO int (Mon=1..Sun=7). */
    @Converter(autoApply = false)
    public static class DayOfWeekIsoConverter implements AttributeConverter<DayOfWeek, Byte> {
        @Override
        public Byte convertToDatabaseColumn(DayOfWeek attribute) {
            return attribute == null ? null : (byte) attribute.getValue();
        }
        @Override
        public DayOfWeek convertToEntityAttribute(Byte dbData) {
            return dbData == null ? null : DayOfWeek.of(dbData.intValue());
        }
    }
}
