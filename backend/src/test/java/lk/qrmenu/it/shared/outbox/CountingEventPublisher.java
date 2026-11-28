package lk.qrmenu.it.shared.outbox;

import lk.qrmenu.shared.model.OutboxEvent;
import lk.qrmenu.shared.service.EventPublisher;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Test double for EventPublisher.
 * Counts total invocations and tracks distinct publicIds to detect duplicates.
 * Registered as @Primary so it overrides LoggingEventPublisher in the test context.
 */
@Primary
@Component
public class CountingEventPublisher implements EventPublisher {

    private final AtomicInteger callCount = new AtomicInteger(0);
    private final Set<String> seenPublicIds = Collections.synchronizedSet(new HashSet<>());
    private volatile boolean failOnNext = false;

    @Override
    public void publish(OutboxEvent event) throws Exception {
        if (failOnNext) {
            failOnNext = false;
            throw new RuntimeException("Simulated transient publish failure");
        }
        callCount.incrementAndGet();
        seenPublicIds.add(event.getPublicId());
    }

    public int getCallCount() { return callCount.get(); }
    public int getDistinctEventCount() { return seenPublicIds.size(); }
    public boolean hasSeen(String publicId) { return seenPublicIds.contains(publicId); }
    public Set<String> getSeenPublicIds() { return Collections.unmodifiableSet(seenPublicIds); }

    public void setFailOnNext(boolean fail) { this.failOnNext = fail; }

    public void reset() {
        callCount.set(0);
        seenPublicIds.clear();
        failOnNext = false;
    }
}
