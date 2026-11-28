package lk.qrmenu.auth.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lk.qrmenu.shared.exception.ErrorCode;
import lk.qrmenu.shared.model.User;
import lk.qrmenu.shared.tenancy.TenantContext;
import lk.qrmenu.tenant.service.MembershipService;
import lk.qrmenu.tenant.service.MembershipView;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.net.URI;
import java.time.Instant;
import java.util.Optional;

/**
 * Runs after Spring's JWT authentication on staff endpoints ({@code /api/**} except public).
 * <p>
 * Responsibilities:
 * <ol>
 *   <li>Project (lazily) the Keycloak user into the local {@code users} table on first sight.</li>
 *   <li>Reject customer-session tokens on staff endpoints (AC8): if {@code X-Customer-Session}
 *       is present and no JWT is set, respond 401.</li>
 *   <li>Enforce {@code email_verified} on restaurant-scoped endpoints (AC3). Endpoints under
 *       {@code /api/auth/**} and {@code /api/me} are exempt.</li>
 *   <li>If {@code X-Restaurant-Id} is present, validate the membership (D-15), set
 *       {@link TenantContext}, and expose a {@link StaffAuthenticationContext} on the request.</li>
 *   <li>Platform admins: platform-scoped {@code /api/admin/**} endpoints get the PLATFORM
 *       tenant sentinel; restaurant endpoints without a matching membership still return 403
 *       (AC7, no implicit tenant access).</li>
 * </ol>
 */
@Component
public class StaffMembershipFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(StaffMembershipFilter.class);

    public static final String RESTAURANT_HEADER = "X-Restaurant-Id";
    public static final String CUSTOMER_SESSION_HEADER = "X-Customer-Session";

    private final MembershipService membershipService;
    private final UserAutoProvisioner userAutoProvisioner;
    private final ObjectMapper objectMapper;

    public StaffMembershipFilter(MembershipService membershipService,
                                 UserAutoProvisioner userAutoProvisioner,
                                 ObjectMapper objectMapper) {
        this.membershipService = membershipService;
        this.userAutoProvisioner = userAutoProvisioner;
        this.objectMapper = objectMapper;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        // Only staff API surface. Public API, actuator, swagger, media are skipped.
        if (!path.startsWith("/api/")) return true;
        if (path.startsWith("/api/public/")) return true;
        return false;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        try {
            // AC8: customer-session token presented against a staff endpoint → 401.
            String customerSession = request.getHeader(CUSTOMER_SESSION_HEADER);
            Authentication auth = SecurityContextHolder.getContext().getAuthentication();
            boolean authenticated = auth != null && auth.isAuthenticated()
                    && auth instanceof JwtAuthenticationToken;

            if (!authenticated) {
                if (customerSession != null && !customerSession.isBlank()) {
                    writeProblem(response, HttpStatus.UNAUTHORIZED,
                            ErrorCode.CUSTOMER_TOKEN_ON_STAFF,
                            "Customer-session tokens are not accepted on staff endpoints", request);
                    return;
                }
                // Not our concern — the OAuth2 resource-server chain will reject if auth was required.
                chain.doFilter(request, response);
                return;
            }

            JwtAuthenticationToken jwtAuth = (JwtAuthenticationToken) auth;
            JwtPrincipal principal = extractPrincipal(jwtAuth);

            // AC3: enforce email_verified except on /api/auth/** and /api/me.
            String path = request.getRequestURI();
            boolean exempt = path.startsWith("/api/auth/") || path.equals("/api/me");
            if (!exempt && !principal.emailVerified()) {
                writeProblem(response, HttpStatus.FORBIDDEN,
                        ErrorCode.EMAIL_NOT_VERIFIED,
                        "Email address not verified", request);
                return;
            }

            // Project to local user row.
            User localUser = userAutoProvisioner.projectOnFirstSight(principal);

            String restaurantHeader = request.getHeader(RESTAURANT_HEADER);
            MembershipView membership = null;

            if (restaurantHeader != null && !restaurantHeader.isBlank()) {
                Optional<MembershipView> m = membershipService.resolveActiveMembership(
                        localUser.getId(), restaurantHeader);
                if (m.isEmpty()) {
                    // AC6 / AC7: user has no active membership at that restaurant.
                    log.info("tenant-mismatch sub={} restaurantHeader={}",
                            principal.sub(), restaurantHeader);
                    writeProblem(response, HttpStatus.FORBIDDEN,
                            ErrorCode.TENANT_MISMATCH,
                            "No active membership at the requested restaurant", request);
                    return;
                }
                membership = m.get();
                TenantContext.set(membership.restaurantId());
            } else if (principal.platformAdmin()) {
                // AC7: platform admin with no X-Restaurant-Id → platform scope.
                TenantContext.set(TenantContext.PLATFORM);
            }

            StaffAuthenticationContext ctx = new StaffAuthenticationContext(
                    localUser.getId(),
                    principal.sub(),
                    principal.email(),
                    principal.emailVerified(),
                    principal.platformAdmin(),
                    membership == null ? null : membership.restaurantId(),
                    membership == null ? null : membership.restaurantPublicId(),
                    membership == null ? null : membership.role(),
                    membership == null ? null : membership.membershipId()
            );
            request.setAttribute(StaffAuthenticationContext.ATTR, ctx);

            chain.doFilter(request, response);
        } finally {
            TenantContext.clear();
        }
    }

    private static JwtPrincipal extractPrincipal(JwtAuthenticationToken token) {
        Object details = token.getDetails();
        if (details instanceof JwtPrincipal p) return p;
        // Fallback (shouldn't happen with our converter wired): rebuild from claims.
        var jwt = token.getToken();
        Boolean ev = jwt.getClaim("email_verified");
        return new JwtPrincipal(jwt.getSubject(),
                jwt.getClaimAsString("email"),
                jwt.getClaimAsString("name"),
                Boolean.TRUE.equals(ev),
                token.getAuthorities().stream().anyMatch(a -> "ROLE_PLATFORM_ADMIN".equals(a.getAuthority())));
    }

    private void writeProblem(HttpServletResponse response, HttpStatus status, String code,
                              String detail, HttpServletRequest req) throws IOException {
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(status, detail);
        pd.setTitle(status.getReasonPhrase());
        pd.setType(URI.create("about:blank"));
        pd.setProperty("code", code);
        pd.setProperty("timestamp", Instant.now().toString());
        pd.setInstance(URI.create(req.getRequestURI()));
        objectMapper.writeValue(response.getOutputStream(), pd);
    }
}
