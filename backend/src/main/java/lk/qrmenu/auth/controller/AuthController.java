package lk.qrmenu.auth.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lk.qrmenu.auth.config.StaffAuthenticationContext;
import lk.qrmenu.auth.dto.MeResponse;
import lk.qrmenu.auth.dto.RegisterRequest;
import lk.qrmenu.auth.dto.RegisterResponse;
import lk.qrmenu.auth.service.MeService;
import lk.qrmenu.auth.service.RegistrationService;
import lk.qrmenu.shared.exception.AppException;
import lk.qrmenu.shared.exception.ErrorCode;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api")
public class AuthController {

    private final RegistrationService registrationService;
    private final MeService meService;

    public AuthController(RegistrationService registrationService, MeService meService) {
        this.registrationService = registrationService;
        this.meService = meService;
    }

    @PostMapping("/auth/register")
    public ResponseEntity<RegisterResponse> register(@Valid @RequestBody RegisterRequest req) {
        RegisterResponse resp = registrationService.register(req);
        return ResponseEntity.status(HttpStatus.CREATED).body(resp);
    }

    @PostMapping("/auth/verify-email/resend")
    public ResponseEntity<Void> resendVerifyEmail(@RequestBody Map<String, String> body) {
        String email = body == null ? null : body.get("email");
        if (email == null || email.isBlank()) {
            // Silent on failure — don't enumerate accounts.
            return ResponseEntity.accepted().build();
        }
        registrationService.resendVerifyEmail(email);
        return ResponseEntity.accepted().build();
    }

    @GetMapping("/me")
    public MeResponse me(HttpServletRequest request) {
        StaffAuthenticationContext ctx = (StaffAuthenticationContext)
                request.getAttribute(StaffAuthenticationContext.ATTR);
        if (ctx == null) {
            throw new AppException(ErrorCode.AUTH_REQUIRED, HttpStatus.UNAUTHORIZED, "Not authenticated");
        }
        return meService.me(ctx);
    }
}
