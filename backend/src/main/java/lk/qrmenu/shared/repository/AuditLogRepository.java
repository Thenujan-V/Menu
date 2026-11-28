package lk.qrmenu.shared.repository;

import lk.qrmenu.shared.model.AuditLog;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AuditLogRepository extends JpaRepository<AuditLog, Long> {
}
