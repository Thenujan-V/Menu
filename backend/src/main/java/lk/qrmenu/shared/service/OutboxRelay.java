package lk.qrmenu.shared.service;

import lk.qrmenu.shared.model.OutboxEvent;
import lk.qrmenu.shared.repository.OutboxEventRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

/**
 * Picks pending outbox rows, dispatches them, marks the row {@code SENT} or re-schedules on failure.
 * Uses {@code FOR UPDATE SKIP LOCKED} (MySQL 8+) via the repository hint so multiple instances
 * can poll safely (D-18).
 *
 * At-least-once delivery. Consumers must dedupe by {@link OutboxEvent#getPublicId()}.
 */
@Component
public class OutboxRelay {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);

    private static final int MAX_ATTEMPTS = 20;      // then move to FAILED
    private static final long BASE_BACKOFF_SECONDS = 2L;
    private static final long MAX_BACKOFF_SECONDS = 600L;

    private final OutboxEventRepository repo;
    private final EventPublisher publisher;

    @Value("${app.outbox.batch-size:100}")
    private int batchSize = 100;

    @Value("${app.outbox.enabled:true}")
    private boolean enabled = true;

    public OutboxRelay(OutboxEventRepository repo, EventPublisher publisher) {
        this.repo = repo;
        this.publisher = publisher;
    }

    @Scheduled(fixedDelayString = "${app.outbox.poll-interval-ms:500}")
    public void poll() {
        if (!enabled) return;
        try {
            int processed = processBatch();
            if (processed == batchSize) {
                // Drain queue faster when busy.
                processBatch();
            }
        } catch (Exception e) {
            log.error("outbox-relay-batch-failed", e);
        }
    }

    @Transactional
    public int processBatch() {
        List<OutboxEvent> batch = repo.pollBatch(Instant.now(), PageRequest.of(0, batchSize));
        if (batch.isEmpty()) return 0;

        for (OutboxEvent event : batch) {
            try {
                publisher.publish(event);
                event.markSent();
            } catch (Exception e) {
                int attempts = event.getAttempts() + 1;
                if (attempts >= MAX_ATTEMPTS) {
                    log.error("outbox-terminal-failure id={} publicId={} attempts={}",
                            event.getId(), event.getPublicId(), attempts, e);
                    event.markTerminalFailure(e.getMessage());
                } else {
                    long backoff = Math.min(MAX_BACKOFF_SECONDS,
                            BASE_BACKOFF_SECONDS * (1L << Math.min(10, attempts)));
                    log.warn("outbox-dispatch-failed id={} attempts={} nextInSec={}: {}",
                            event.getId(), attempts, backoff, e.getMessage());
                    event.markFailed(e.getMessage(), backoff);
                }
            }
        }
        return batch.size();
    }
}
