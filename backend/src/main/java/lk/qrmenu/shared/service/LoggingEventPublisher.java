package lk.qrmenu.shared.service;

import lk.qrmenu.shared.model.OutboxEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.stereotype.Component;

/**
 * Phase-1 placeholder. Logs the event id + type so integration tests can observe dispatch
 * without wiring STOMP / Redis. Replaced by {@code NotificationPublisher} in Phase 8.
 */
@Component
@ConditionalOnMissingBean(EventPublisher.class)
public class LoggingEventPublisher implements EventPublisher {

    private static final Logger log = LoggerFactory.getLogger(LoggingEventPublisher.class);

    @Override
    public void publish(OutboxEvent event) {
        log.info("outbox-dispatch id={} publicId={} type={} aggregate={}/{} tenant={}",
                event.getId(), event.getPublicId(), event.getEventType(),
                event.getAggregateType(), event.getAggregateId(), event.getRestaurantId());
    }
}
