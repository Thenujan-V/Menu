package lk.qrmenu.shared.service;

import com.github.f4b6a3.ulid.UlidCreator;
import lk.qrmenu.shared.model.OutboxEvent;
import lk.qrmenu.shared.repository.OutboxEventRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Convenience API used by business services to append an outbox row in the current transaction.
 * Rule 5: "persist first, then publish through the outbox" — this writer is the "then" side,
 * which commits together with the business INSERT/UPDATE.
 */
@Component
public class OutboxWriter {

    private final OutboxEventRepository repo;

    public OutboxWriter(OutboxEventRepository repo) {
        this.repo = repo;
    }

    /** Must be called from inside a transaction. */
    @Transactional(propagation = Propagation.MANDATORY)
    public OutboxEvent write(Long restaurantId, String aggregateType, String aggregateId,
                             String eventType, String payloadJson) {
        return write(restaurantId, aggregateType, aggregateId, eventType, payloadJson, null);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public OutboxEvent write(Long restaurantId, String aggregateType, String aggregateId,
                             String eventType, String payloadJson, String idempotencyKey) {
        String publicId = UlidCreator.getUlid().toString();
        OutboxEvent event = OutboxEvent.create(publicId, restaurantId, aggregateType,
                aggregateId, eventType, payloadJson, idempotencyKey);
        return repo.save(event);
    }
}
