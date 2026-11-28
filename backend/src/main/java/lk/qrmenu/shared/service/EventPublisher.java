package lk.qrmenu.shared.service;

import lk.qrmenu.shared.model.OutboxEvent;

/**
 * Port used by {@link OutboxRelay} to actually dispatch an event to subscribers
 * (STOMP topic, Redis pub/sub, etc.). Phase 1 ships a {@link LoggingEventPublisher};
 * the real implementation lands in Phase 8 (notification module).
 */
public interface EventPublisher {

    /**
     * Publish an event. Must be idempotent on the consumer side (see {@link OutboxEvent#getPublicId()}
     * for a stable event id to dedupe on).
     *
     * @throws Exception when transient dispatch fails; the relay re-queues with backoff.
     */
    void publish(OutboxEvent event) throws Exception;
}
