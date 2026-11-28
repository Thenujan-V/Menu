package lk.qrmenu.shared.ratelimit;

import jakarta.servlet.http.HttpServletRequest;
import lk.qrmenu.shared.service.RateLimiterService;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * Enforces {@link RateLimit} on controller methods. Identity is the caller IP by default.
 * Services that want to limit on a smarter identity (customer-session public id, user sub)
 * call {@link RateLimiterService} directly.
 */
@Aspect
@Component
public class RateLimitAspect {

    private final RateLimiterService limiter;

    public RateLimitAspect(RateLimiterService limiter) {
        this.limiter = limiter;
    }

    @Around("@annotation(rl)")
    public Object around(ProceedingJoinPoint pjp, RateLimit rl) throws Throwable {
        String identity = resolveIdentity();
        if (rl.limit() > 0) {
            limiter.enforce(rl.name(), identity, rl.limit(), rl.periodSeconds());
        } else {
            limiter.enforce(rl.name(), identity);
        }
        return pjp.proceed();
    }

    private static String resolveIdentity() {
        var attrs = RequestContextHolder.getRequestAttributes();
        if (attrs instanceof ServletRequestAttributes sra) {
            HttpServletRequest req = sra.getRequest();
            String xff = req.getHeader("X-Forwarded-For");
            if (xff != null && !xff.isBlank()) {
                int comma = xff.indexOf(',');
                return comma > 0 ? xff.substring(0, comma).trim() : xff.trim();
            }
            return req.getRemoteAddr();
        }
        return "unknown";
    }
}
