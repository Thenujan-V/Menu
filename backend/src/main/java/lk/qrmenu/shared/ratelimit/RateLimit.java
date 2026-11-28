package lk.qrmenu.shared.ratelimit;

import lk.qrmenu.shared.service.RateLimiterService;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Apply a per-endpoint rate limit. Keyed by remote IP by default; services can also
 * call {@link RateLimiterService#tryAcquire(String, String, int, int)} directly with a custom key
 * (customer session id, restaurant id, user sub, etc.).
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface RateLimit {
    /** Bucket name — identifies the policy block in {@code application.yml} if {@link #limit()} is 0. */
    String name();

    /** Requests per {@link #periodSeconds()}. If 0, resolved from {@code app.ratelimit.policies.<name>}. */
    int limit() default 0;

    /** Window length in seconds. */
    int periodSeconds() default 60;
}
