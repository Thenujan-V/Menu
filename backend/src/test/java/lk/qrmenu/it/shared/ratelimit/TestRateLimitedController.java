package lk.qrmenu.it.shared.ratelimit;

import lk.qrmenu.shared.ratelimit.RateLimit;
import org.springframework.boot.test.context.TestComponent;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Test-only controller exposing a tightly rate-limited endpoint.
 * Registered only in the test Spring context via @TestComponent and Spring Boot's
 * test slice component scan.
 *
 * Limit: 3 requests per 60 seconds (intentionally low for testing).
 */
@RestController
@RequestMapping("/test/rate-limited")
public class TestRateLimitedController {

    @GetMapping
    @RateLimit(name = "test-low-limit", limit = 3, periodSeconds = 60)
    public String ping() {
        return "ok";
    }
}
