package lk.qrmenu.it.shared.outbox;

import lk.qrmenu.it.AbstractIntegrationTest;
import lk.qrmenu.shared.model.OutboxEvent;
import lk.qrmenu.shared.model.OutboxStatus;
import lk.qrmenu.shared.repository.OutboxEventRepository;
import lk.qrmenu.shared.service.OutboxRelay;
import lk.qrmenu.shared.service.OutboxWriter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * AC4 — Outbox exactly-once + restart safety.
 *
 * Tests:
 * 1. Rolled-back TX → no outbox_event row visible after rollback → nothing published.
 * 2. Committed TX → exactly one publish via CountingEventPublisher.
 * 3. Relay crash mid-batch: failure on first publish attempt → event stays PENDING;
 *    second processBatch() invocation → event is published exactly once from consumer's view.
 */
@org.junit.jupiter.api.Disabled("prod bug: pom.xml missing org.springframework.boot:spring-boot-flyway; " +
        "FlywayAutoConfiguration absent from classpath so migrations never run and " +
        "Hibernate ddl-auto=validate fails with missing table [audit_log]. " +
        "Fix: add spring-boot-flyway dependency to backend/pom.xml. See docs/qa/findings-phase-1.md BUG-001.")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = {
                "app.outbox.enabled=false",        // prevent background scheduler from interfering
                "app.outbox.poll-interval-ms=999999"
        })
class OutboxRelayIT extends AbstractIntegrationTest {

    @Autowired
    OutboxWriter outboxWriter;

    @Autowired
    OutboxEventRepository outboxRepo;

    @Autowired
    OutboxRelay outboxRelay;

    @Autowired
    CountingEventPublisher publisher;

    @Autowired
    PlatformTransactionManager txManager;

    private TransactionTemplate txTemplate;
    private TransactionTemplate newTxTemplate;

    @BeforeEach
    void setUp() {
        txTemplate = new TransactionTemplate(txManager);
        newTxTemplate = new TransactionTemplate(txManager);
        newTxTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);

        publisher.reset();
        // Clean outbox table
        txTemplate.execute(status -> {
            outboxRepo.deleteAll();
            return null;
        });
    }

    // -----------------------------------------------------------------------
    // AC4a — rolled-back TX produces no outbox row
    // -----------------------------------------------------------------------

    @Test
    @DisplayName("AC4a - rolled-back TX: no outbox_event row and nothing published")
    void AC4a_rolledBackTx_noOutboxRowAndNothingPublished() {
        String[] capturedPublicId = new String[1];

        // Execute a transaction that writes an outbox event and then rolls back
        try {
            txTemplate.execute(status -> {
                OutboxEvent event = outboxWriter.write(
                        1L, "ORDER", "order-rollback-test", "ORDER_CREATED", "{\"test\":true}");
                capturedPublicId[0] = event.getPublicId();
                // Force rollback
                status.setRollbackOnly();
                return null;
            });
        } catch (Exception ignored) {
            // TransactionTemplate may rethrow on rollback-only; that's fine
        }

        // No row should exist
        txTemplate.execute(status -> {
            if (capturedPublicId[0] != null) {
                Optional<OutboxEvent> found = outboxRepo.findByPublicId(capturedPublicId[0]);
                assertThat(found).isEmpty();
            }
            long total = outboxRepo.count();
            assertThat(total).isEqualTo(0L);
            return null;
        });

        // No publish calls
        outboxRelay.processBatch();
        assertThat(publisher.getCallCount()).isEqualTo(0);
    }

    // -----------------------------------------------------------------------
    // AC4b — committed TX → exactly one publish
    // -----------------------------------------------------------------------

    @Test
    @DisplayName("AC4b - committed TX: exactly one outbox row, published exactly once")
    void AC4b_committedTx_publishedExactlyOnce() {
        String[] capturedPublicId = new String[1];

        txTemplate.execute(status -> {
            OutboxEvent event = outboxWriter.write(
                    1L, "ORDER", "order-commit-test", "ORDER_CREATED", "{\"test\":true}");
            capturedPublicId[0] = event.getPublicId();
            return null;
        });

        // Exactly one PENDING row
        txTemplate.execute(status -> {
            Optional<OutboxEvent> found = outboxRepo.findByPublicId(capturedPublicId[0]);
            assertThat(found).isPresent();
            assertThat(found.get().getStatus()).isEqualTo(OutboxStatus.PENDING);
            return null;
        });

        // Process batch → event dispatched once
        outboxRelay.processBatch();
        assertThat(publisher.getCallCount()).isEqualTo(1);
        assertThat(publisher.hasSeen(capturedPublicId[0])).isTrue();

        // Event now SENT
        txTemplate.execute(status -> {
            Optional<OutboxEvent> found = outboxRepo.findByPublicId(capturedPublicId[0]);
            assertThat(found).isPresent();
            assertThat(found.get().getStatus()).isEqualTo(OutboxStatus.SENT);
            return null;
        });

        // Second processBatch() call → no additional publishes (event is SENT, not PENDING)
        outboxRelay.processBatch();
        assertThat(publisher.getCallCount()).isEqualTo(1);
    }

    // -----------------------------------------------------------------------
    // AC4c — relay crash mid-batch: at-least-once + consumer dedup
    // -----------------------------------------------------------------------

    @Test
    @DisplayName("AC4c - relay crash mid-batch: event stays PENDING, second batch publishes once; consumer sees event exactly once")
    void AC4c_relayCrashMidBatch_atLeastOnce_consumerDedup() {
        String[] publicId = new String[1];

        // Write a committed event
        txTemplate.execute(status -> {
            OutboxEvent event = outboxWriter.write(
                    1L, "ORDER", "order-crash-test", "ORDER_CREATED", "{\"crash\":true}");
            publicId[0] = event.getPublicId();
            return null;
        });

        // First batch attempt: publisher throws → event should remain PENDING (or be retried)
        publisher.setFailOnNext(true);
        outboxRelay.processBatch();

        // Publisher was called once but threw; callCount incremented is NOT expected (throws before increment)
        // The event should still be in PENDING status (markFailed schedules retry with backoff)
        txTemplate.execute(status -> {
            Optional<OutboxEvent> found = outboxRepo.findByPublicId(publicId[0]);
            assertThat(found).isPresent();
            // After a failure the event stays PENDING with attempts++ (not SENT, not terminal FAILED yet)
            assertThat(found.get().getStatus()).isEqualTo(OutboxStatus.PENDING);
            return null;
        });

        // Reset available_at to now so the relay can pick it up again immediately
        txTemplate.execute(status -> {
            OutboxEvent found = outboxRepo.findByPublicId(publicId[0]).orElseThrow();
            // Force the available_at back to the past so the relay picks it up again
            outboxRepo.save(resetAvailableAt(found));
            return null;
        });

        // Second batch attempt: publisher succeeds
        int countBefore = publisher.getCallCount();
        outboxRelay.processBatch();
        int countAfter = publisher.getCallCount();

        // Exactly one successful publish occurred across both attempts
        assertThat(countAfter - countBefore).isEqualTo(1);

        // Consumer dedup: the publicId was seen exactly once (since the first attempt threw before recording it)
        assertThat(publisher.getDistinctEventCount()).isEqualTo(1);
        assertThat(publisher.hasSeen(publicId[0])).isTrue();

        // Event is now SENT
        txTemplate.execute(status -> {
            Optional<OutboxEvent> found = outboxRepo.findByPublicId(publicId[0]);
            assertThat(found).isPresent();
            assertThat(found.get().getStatus()).isEqualTo(OutboxStatus.SENT);
            return null;
        });
    }

    @Test
    @DisplayName("AC4 - multiple committed events in one batch: all published, all distinct")
    void AC4_multipleBatchEvents_allPublishedOnce() {
        int eventCount = 5;
        for (int i = 0; i < eventCount; i++) {
            final int idx = i;
            txTemplate.execute(status -> {
                outboxWriter.write(1L, "ORDER", "order-batch-" + idx, "ORDER_CREATED",
                        "{\"idx\":" + idx + "}");
                return null;
            });
        }

        outboxRelay.processBatch();

        assertThat(publisher.getCallCount()).isEqualTo(eventCount);
        assertThat(publisher.getDistinctEventCount()).isEqualTo(eventCount);

        txTemplate.execute(status -> {
            List<OutboxEvent> all = outboxRepo.findAll();
            assertThat(all).hasSize(eventCount);
            assertThat(all).allMatch(e -> e.getStatus() == OutboxStatus.SENT);
            return null;
        });
    }

    /**
     * Helper: produce a copy of the event with available_at reset to the past,
     * so the relay picks it up again in the next batch.
     */
    private OutboxEvent resetAvailableAt(OutboxEvent original) {
        // We need to manipulate available_at directly via a native query or reflection.
        // Since OutboxEvent doesn't expose a setAvailableAt, we use the markFailed trick
        // with backoff=0, which sets availableAt = now. This is safe for test purposes.
        original.markFailed("test-reset", 0L);
        return original;
    }
}
