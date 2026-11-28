package lk.qrmenu.shared.service;

import lk.qrmenu.shared.exception.RateLimitExceededException;
import lk.qrmenu.shared.ratelimit.RateLimitProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;

/**
 * Redis-backed fixed-window counter. Simple, deterministic, horizontally safe.
 * For token-bucket semantics (burst smoothing) the project also bundles bucket4j-redis;
 * we keep this simple counter for Phase 1 — it's enough for AC6 and lets qa-engineer
 * swap in bucket4j without changing the public API.
 */
@Service
public class RateLimiterService {

    private static final Logger log = LoggerFactory.getLogger(RateLimiterService.class);

    private final StringRedisTemplate redis;
    private final RateLimitProperties props;

    public RateLimiterService(StringRedisTemplate redis, RateLimitProperties props) {
        this.redis = redis;
        this.props = props;
    }

    public void enforce(String bucketName, String identity) {
        RateLimitProperties.Policy p = props.getPolicies().get(bucketName);
        if (p == null) {
            log.warn("rate-limit policy '{}' not configured — allowing", bucketName);
            return;
        }
        enforce(bucketName, identity, p.getLimit(), p.getPeriodSeconds());
    }

    /**
     * @throws RateLimitExceededException when the limit is exceeded, with a Retry-After hint.
     */
    public void enforce(String bucketName, String identity, int limit, int periodSeconds) {
        if (!props.isEnabled()) return;
        if (!tryAcquire(bucketName, identity, limit, periodSeconds)) {
            throw new RateLimitExceededException(periodSeconds);
        }
    }

    public boolean tryAcquire(String bucketName, String identity, int limit, int periodSeconds) {
        String key = "rl:" + bucketName + ":" + identity;
        Long count = redis.opsForValue().increment(key);
        if (count == null) {
            // Redis unavailable — fail OPEN rather than DoS'ing ourselves.
            return true;
        }
        if (count == 1L) {
            redis.expire(key, Duration.ofSeconds(periodSeconds));
        }
        return count <= limit;
    }
}
