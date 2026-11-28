package lk.qrmenu.shared.exception;

import org.springframework.http.HttpStatus;

/**
 * 429. Carries {@code retryAfterSeconds} so the advice can set the {@code Retry-After} header.
 */
public class RateLimitExceededException extends AppException {

    private final long retryAfterSeconds;

    public RateLimitExceededException(long retryAfterSeconds) {
        super(ErrorCode.RATE_LIMIT_EXCEEDED, HttpStatus.TOO_MANY_REQUESTS,
                "Rate limit exceeded; retry in " + retryAfterSeconds + "s");
        this.retryAfterSeconds = retryAfterSeconds;
    }

    public long getRetryAfterSeconds() { return retryAfterSeconds; }
}
