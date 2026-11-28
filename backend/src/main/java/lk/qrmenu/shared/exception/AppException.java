package lk.qrmenu.shared.exception;

import org.springframework.http.HttpStatus;

/**
 * Base for all application errors surfaced as {@code application/problem+json}.
 * Carries a stable {@link ErrorCode} string so clients branch on {@code code}, not message.
 */
public class AppException extends RuntimeException {

    private final String code;
    private final HttpStatus status;

    public AppException(String code, HttpStatus status, String detail) {
        super(detail);
        this.code = code;
        this.status = status;
    }

    public AppException(String code, HttpStatus status, String detail, Throwable cause) {
        super(detail, cause);
        this.code = code;
        this.status = status;
    }

    public String getCode() { return code; }
    public HttpStatus getStatus() { return status; }
}
