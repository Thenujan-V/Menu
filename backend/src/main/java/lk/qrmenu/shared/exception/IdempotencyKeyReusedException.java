package lk.qrmenu.shared.exception;

import org.springframework.http.HttpStatus;

/**
 * 409 — an {@code Idempotency-Key} was reused with a different request payload.
 * Rule 3 (CLAUDE.md): same key must mean same request, never a duplicate order.
 */
public class IdempotencyKeyReusedException extends AppException {
    public IdempotencyKeyReusedException(String detail) {
        super(ErrorCode.IDEMPOTENCY_KEY_REUSED, HttpStatus.CONFLICT, detail);
    }
}
