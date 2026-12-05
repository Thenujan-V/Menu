package lk.qrmenu.shared.exception;

import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.net.URI;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * RFC 9457 ProblemDetail with a stable {@code code} field.
 * Correlation id is read from MDC (populated by {@code CorrelationIdFilter}).
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(AppException.class)
    public ResponseEntity<ProblemDetail> handleApp(AppException ex, HttpServletRequest req) {
        ProblemDetail pd = problem(ex.getStatus(), ex.getCode(), ex.getMessage(), req);
        log.info("app-error code={} status={} path={}",
                ex.getCode(), ex.getStatus().value(), req.getRequestURI());
        HttpHeaders h = new HttpHeaders();
        if (ex instanceof RateLimitExceededException rle) {
            h.add(HttpHeaders.RETRY_AFTER, Long.toString(rle.getRetryAfterSeconds()));
        }
        return new ResponseEntity<>(pd, h, ex.getStatus());
    }

    @ExceptionHandler(TenantNotResolvedException.class)
    public ResponseEntity<ProblemDetail> handleTenant(TenantNotResolvedException ex, HttpServletRequest req) {
        ProblemDetail pd = problem(HttpStatus.FORBIDDEN, ErrorCode.TENANT_NOT_RESOLVED, ex.getMessage(), req);
        log.warn("tenant-not-resolved path={}", req.getRequestURI());
        return new ResponseEntity<>(pd, HttpStatus.FORBIDDEN);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ProblemDetail> handleValidation(MethodArgumentNotValidException ex, HttpServletRequest req) {
        // Spec: bean-validation failures on request bodies are "semantically invalid request"
        // — 422 Unprocessable Entity. 400 is reserved for truly malformed requests
        // (unparseable JSON, missing required body, etc. — handled elsewhere by Spring).
        ProblemDetail pd = problem(HttpStatus.UNPROCESSABLE_ENTITY, ErrorCode.VALIDATION_FAILED,
                "Request validation failed", req);
        List<Map<String, String>> errors = new ArrayList<>();
        for (FieldError fe : ex.getBindingResult().getFieldErrors()) {
            errors.add(Map.of(
                    "field", fe.getField(),
                    "message", fe.getDefaultMessage() == null ? "invalid" : fe.getDefaultMessage()
            ));
        }
        pd.setProperty("errors", errors);
        return new ResponseEntity<>(pd, HttpStatus.UNPROCESSABLE_ENTITY);
    }

    @ExceptionHandler(org.springframework.orm.ObjectOptimisticLockingFailureException.class)
    public ResponseEntity<ProblemDetail> handleOptimisticLock(
            org.springframework.orm.ObjectOptimisticLockingFailureException ex, HttpServletRequest req) {
        ProblemDetail pd = problem(HttpStatus.CONFLICT, ErrorCode.CONCURRENT_UPDATE,
                "Concurrent modification detected; retry", req);
        log.info("optimistic-lock path={} err={}", req.getRequestURI(), ex.getMessage());
        return new ResponseEntity<>(pd, HttpStatus.CONFLICT);
    }

    /** Uploads over the servlet-level cap (application.yml spring.servlet.multipart.max-file-size).
     *  Spring surfaces this as 413 by default; feature spec AC2 says 422 with IMAGE_TOO_LARGE. */
    @ExceptionHandler(org.springframework.web.multipart.MaxUploadSizeExceededException.class)
    public ResponseEntity<ProblemDetail> handleUploadTooLarge(
            org.springframework.web.multipart.MaxUploadSizeExceededException ex, HttpServletRequest req) {
        ProblemDetail pd = problem(HttpStatus.UNPROCESSABLE_ENTITY, ErrorCode.IMAGE_TOO_LARGE,
                "Uploaded file exceeds the 5 MB limit", req);
        log.info("upload-too-large path={} limit={}", req.getRequestURI(), ex.getMaxUploadSize());
        return new ResponseEntity<>(pd, HttpStatus.UNPROCESSABLE_ENTITY);
    }

    /** Wrong Content-Type on upload. Spring surfaces 415; feature spec AC2 says 422 so clients
     *  can rely on a single rejection code for "this upload was unprocessable". */
    @ExceptionHandler(org.springframework.web.HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<ProblemDetail> handleUnsupportedMediaType(
            org.springframework.web.HttpMediaTypeNotSupportedException ex, HttpServletRequest req) {
        ProblemDetail pd = problem(HttpStatus.UNPROCESSABLE_ENTITY, ErrorCode.IMAGE_FORMAT_UNSUPPORTED,
                "Unsupported upload content type: " + ex.getContentType(), req);
        return new ResponseEntity<>(pd, HttpStatus.UNPROCESSABLE_ENTITY);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ProblemDetail> handleAny(Exception ex, HttpServletRequest req) {
        log.error("unhandled exception path={}", req.getRequestURI(), ex);
        ProblemDetail pd = problem(HttpStatus.INTERNAL_SERVER_ERROR,
                ErrorCode.INTERNAL_ERROR, "Internal server error", req);
        return new ResponseEntity<>(pd, HttpStatus.INTERNAL_SERVER_ERROR);
    }

    private static ProblemDetail problem(HttpStatus status, String code, String detail, HttpServletRequest req) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(status, detail);
        pd.setTitle(status.getReasonPhrase());
        pd.setType(URI.create("about:blank"));
        pd.setProperty("code", code);
        pd.setProperty("timestamp", Instant.now().toString());
        String traceId = MDC.get("correlationId");
        if (traceId != null) pd.setProperty("traceId", traceId);
        if (req != null) pd.setInstance(URI.create(req.getRequestURI()));
        return pd;
    }
}
