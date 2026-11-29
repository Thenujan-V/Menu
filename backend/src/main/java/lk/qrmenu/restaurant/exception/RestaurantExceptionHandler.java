package lk.qrmenu.restaurant.exception;

import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.net.URI;
import java.time.Instant;

/**
 * Module-local {@code @RestControllerAdvice} that attaches the {@code missing[]} property to
 * the {@link PublishRequirementsNotMetException} ProblemDetail. Ordered BEFORE the shared
 * {@code GlobalExceptionHandler} so our richer response wins over the generic AppException
 * handler.
 */
@RestControllerAdvice(basePackages = "lk.qrmenu.restaurant")
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RestaurantExceptionHandler {

    @ExceptionHandler(PublishRequirementsNotMetException.class)
    public ResponseEntity<ProblemDetail> handlePublishRequirements(
            PublishRequirementsNotMetException ex, HttpServletRequest req) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.UNPROCESSABLE_ENTITY, ex.getMessage());
        pd.setTitle(HttpStatus.UNPROCESSABLE_ENTITY.getReasonPhrase());
        pd.setType(URI.create("about:blank"));
        pd.setProperty("code", PublishRequirementsNotMetException.CODE);
        pd.setProperty("missing", ex.getMissing());
        pd.setProperty("timestamp", Instant.now().toString());
        String traceId = MDC.get("correlationId");
        if (traceId != null) pd.setProperty("traceId", traceId);
        if (req != null) pd.setInstance(URI.create(req.getRequestURI()));
        return new ResponseEntity<>(pd, HttpStatus.UNPROCESSABLE_ENTITY);
    }
}
