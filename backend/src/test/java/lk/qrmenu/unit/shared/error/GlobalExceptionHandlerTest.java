package lk.qrmenu.unit.shared.error;

import jakarta.servlet.http.HttpServletRequest;
import lk.qrmenu.shared.exception.AppException;
import lk.qrmenu.shared.exception.ErrorCode;
import lk.qrmenu.shared.exception.GlobalExceptionHandler;
import lk.qrmenu.shared.exception.RateLimitExceededException;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler advice = new GlobalExceptionHandler();

    @Test
    void appException_producesProblemDetailWithStableCode() {
        HttpServletRequest req = mock(HttpServletRequest.class);
        when(req.getRequestURI()).thenReturn("/api/x");
        var ex = new AppException(ErrorCode.RESOURCE_NOT_FOUND, HttpStatus.NOT_FOUND, "missing");
        var res = advice.handleApp(ex, req);
        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(res.getBody()).isNotNull();
        assertThat(res.getBody().getProperties()).containsEntry("code", ErrorCode.RESOURCE_NOT_FOUND);
        assertThat(res.getBody().getDetail()).isEqualTo("missing");
    }

    @Test
    void rateLimit_setsRetryAfterHeader() {
        HttpServletRequest req = mock(HttpServletRequest.class);
        when(req.getRequestURI()).thenReturn("/api/public/x");
        var res = advice.handleApp(new RateLimitExceededException(42), req);
        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(res.getHeaders().getFirst("Retry-After")).isEqualTo("42");
        assertThat(res.getBody().getProperties()).containsEntry("code", ErrorCode.RATE_LIMIT_EXCEEDED);
    }
}
