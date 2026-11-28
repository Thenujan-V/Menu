package lk.qrmenu.shared.service;

import lk.qrmenu.shared.model.AuditLog;
import lk.qrmenu.shared.repository.AuditLogRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Append-only audit writer. CLAUDE.md rule 10: sensitive actions get one row here.
 * {@code REQUIRES_NEW} so an audit row survives rollback of the surrounding business tx
 * only when callers explicitly need it (default usage keeps the current tx — pass the
 * "within same tx" overload).
 */
@Service
public class AuditService {

    private final AuditLogRepository repo;

    public AuditService(AuditLogRepository repo) {
        this.repo = repo;
    }

    /** Record within the current transaction. CLAUDE.md rule 11: never pass tokens or secrets in details. */
    @Transactional(propagation = Propagation.MANDATORY)
    public AuditLog record(Long restaurantId, Long actorUserId, String actorType,
                           String action, String targetType, Long targetId, String detailsJson) {
        return repo.save(AuditLog.create(restaurantId, actorUserId, actorType,
                action, targetType, targetId, detailsJson));
    }

    /** Record in a brand-new transaction — survives business-tx rollback (use sparingly). */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public AuditLog recordOutOfBand(Long restaurantId, Long actorUserId, String actorType,
                                    String action, String targetType, Long targetId, String detailsJson) {
        return repo.save(AuditLog.create(restaurantId, actorUserId, actorType,
                action, targetType, targetId, detailsJson));
    }
}
