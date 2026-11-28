package lk.qrmenu.shared.repository;

import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;
import lk.qrmenu.shared.model.OutboxEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface OutboxEventRepository extends JpaRepository<OutboxEvent, Long> {

    Optional<OutboxEvent> findByPublicId(String publicId);

    Optional<OutboxEvent> findByIdempotencyKey(String idempotencyKey);

    /**
     * Relay batch query. {@code SKIP LOCKED} is set via a JPA hint; falls back
     * to plain FOR UPDATE on engines that don't support it.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints({
            @QueryHint(name = "jakarta.persistence.lock.timeout", value = "-2") // -2 = SKIP LOCKED in Hibernate
    })
    @Query("""
            SELECT e FROM OutboxEvent e
            WHERE e.status = lk.qrmenu.shared.model.OutboxStatus.PENDING
              AND e.availableAt <= :now
            ORDER BY e.id ASC
            """)
    List<OutboxEvent> pollBatch(@Param("now") Instant now,
                                org.springframework.data.domain.Pageable pageable);
}
