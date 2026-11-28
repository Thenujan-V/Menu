package lk.qrmenu.auth.service;

import com.github.f4b6a3.ulid.UlidCreator;
import lk.qrmenu.auth.dto.RegisterRequest;
import lk.qrmenu.auth.dto.RegisterResponse;
import lk.qrmenu.auth.exception.EmailTakenException;
import lk.qrmenu.auth.exception.RegistrationFailedException;
import lk.qrmenu.auth.exception.SlugTakenException;
import lk.qrmenu.auth.exception.UpstreamUnavailableException;
import lk.qrmenu.auth.repository.UserRepository;
import lk.qrmenu.restaurant.repository.RestaurantRepository;
import lk.qrmenu.shared.model.Restaurant;
import lk.qrmenu.shared.model.RestaurantUser;
import lk.qrmenu.shared.model.User;
import lk.qrmenu.tenant.repository.RestaurantUserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Orchestrates owner + restaurant registration (feature 02-auth-tenancy, AU-01).
 * <p>
 * Flow (architecture section 7.5):
 * <ol>
 *   <li>Pre-check email + slug uniqueness in local DB — fast fail with {@code 409 EMAIL_TAKEN}
 *       or {@code 409 SLUG_TAKEN} so we don't call Keycloak unnecessarily.</li>
 *   <li>Create the Keycloak user via {@link IdentityProviderClient}. On 409 → EMAIL_TAKEN (AC1,
 *       no info leak — the message is identical whether the collision was local or Keycloak).</li>
 *   <li>In one DB transaction: INSERT users, INSERT restaurants, INSERT restaurant_users(OWNER).</li>
 *   <li>If the DB tx fails: compensate by deleting the Keycloak user (AC2). Only {@code DataIntegrityViolationException}
 *       (unique collision on race) returns EMAIL_TAKEN/SLUG_TAKEN; anything else → 500 REGISTRATION_FAILED.</li>
 *   <li>Fire-and-forget the VERIFY_EMAIL execute-actions email (non-fatal).</li>
 * </ol>
 * CLAUDE.md rule 11: we never log the raw password or the Keycloak access token.
 */
@Service
public class RegistrationService {

    private static final Logger log = LoggerFactory.getLogger(RegistrationService.class);

    private static final Pattern SLUG_PATTERN = Pattern.compile("^[a-z0-9-]+$");

    private final IdentityProviderClient idp;
    private final UserRepository userRepository;
    private final RestaurantRepository restaurantRepository;
    private final RestaurantUserRepository membershipRepository;
    private final TransactionTemplate tx;
    private final RegistrationProperties props;

    public RegistrationService(IdentityProviderClient idp,
                               UserRepository userRepository,
                               RestaurantRepository restaurantRepository,
                               RestaurantUserRepository membershipRepository,
                               TransactionTemplate tx,
                               RegistrationProperties props) {
        this.idp = idp;
        this.userRepository = userRepository;
        this.restaurantRepository = restaurantRepository;
        this.membershipRepository = membershipRepository;
        this.tx = tx;
        this.props = props;
    }

    public RegisterResponse register(RegisterRequest req) {
        String email = normalise(req.email());
        String slug = req.slug() == null || req.slug().isBlank()
                ? slugFromName(req.restaurantName())
                : req.slug().trim().toLowerCase(Locale.ROOT);

        if (!SLUG_PATTERN.matcher(slug).matches() || slug.length() < 3 || slug.length() > 64) {
            throw new RegistrationFailedException("Invalid restaurant slug");
        }

        // Fast local pre-checks. These are advisory — the DB UNIQUE indexes are still the authority
        // under concurrent registrations (we re-check inside the tx via DataIntegrityViolationException).
        if (userRepository.existsByEmail(email)) {
            log.info("register duplicate email path pre-check email-hash={}", maskEmail(email));
            throw new EmailTakenException();
        }
        if (restaurantRepository.existsBySlug(slug)) {
            throw new SlugTakenException();
        }

        // Step 1: Keycloak user. VERIFY_EMAIL required action per architecture section 5 / AU-01.
        String keycloakSub;
        try {
            keycloakSub = idp.createUser(new IdentityProviderClient.CreateUserCommand(
                    email,
                    firstNameOf(req.ownerName()),
                    lastNameOf(req.ownerName()),
                    req.password(),
                    false,
                    false,
                    List.of("VERIFY_EMAIL")
            ));
        } catch (IdentityProviderClient.EmailAlreadyExistsException dup) {
            throw new EmailTakenException();
        } catch (IdentityProviderClient.IdentityProviderUnavailableException up) {
            log.warn("keycloak createUser failed: {}", up.getMessage());
            throw new UpstreamUnavailableException("Identity provider unavailable");
        }

        // Step 2: DB tx. On any failure here, compensate by deleting the KC user (AC2).
        final String finalSlug = slug;
        final String finalEmail = email;
        final String finalSub = keycloakSub;

        String publicId;
        Restaurant.Status initialStatus = props.requiresApproval()
                ? Restaurant.Status.PENDING_APPROVAL
                : Restaurant.Status.PENDING_VERIFICATION;
        try {
            publicId = tx.execute(status -> {
                User user = userRepository.save(User.create(finalSub, finalEmail, req.ownerName()));
                String pid = UlidCreator.getUlid().toString();
                Restaurant restaurant = restaurantRepository.save(Restaurant.create(
                        pid,
                        req.restaurantName(),
                        finalSlug,
                        initialStatus,
                        req.timezone() == null || req.timezone().isBlank() ? "Asia/Colombo" : req.timezone()
                ));
                membershipRepository.save(RestaurantUser.create(
                        restaurant.getId(),
                        user.getId(),
                        RestaurantUser.Role.OWNER,
                        RestaurantUser.Status.ACTIVE
                ));
                return pid;
            });
        } catch (DataIntegrityViolationException dup) {
            // Lost race on the UNIQUE indexes — compensate KC user and tell the caller.
            compensateKeycloak(finalSub);
            String msg = dup.getMostSpecificCause() == null ? "" : dup.getMostSpecificCause().getMessage();
            if (msg != null && msg.toLowerCase(Locale.ROOT).contains("slug")) {
                throw new SlugTakenException();
            }
            throw new EmailTakenException();
        } catch (RuntimeException ex) {
            log.error("registration db-tx failed for sub={} — compensating keycloak", finalSub, ex);
            compensateKeycloak(finalSub);
            throw new RegistrationFailedException("Registration failed");
        }

        // Step 3: send VERIFY_EMAIL (non-fatal).
        boolean verifyEmailSent = false;
        if (props.sendVerifyEmail()) {
            try {
                idp.sendExecuteActionsEmail(finalSub, List.of("VERIFY_EMAIL"));
                verifyEmailSent = true;
            } catch (RuntimeException e) {
                log.warn("verify-email send failed sub={} — user can request resend", finalSub);
            }
        }

        log.info("registered restaurantPublicId={} status={} ownerSub={}",
                publicId, initialStatus, finalSub);
        return new RegisterResponse(publicId, apiStatus(initialStatus), verifyEmailSent);
    }

    /** Public resend endpoint — intentionally silent on whether the account exists (no enumeration). */
    @Transactional(readOnly = true)
    public void resendVerifyEmail(String rawEmail) {
        String email = normalise(rawEmail);
        userRepository.findByEmail(email).ifPresent(u -> {
            try {
                idp.sendExecuteActionsEmail(u.getKeycloakSub(), List.of("VERIFY_EMAIL"));
            } catch (RuntimeException e) {
                log.warn("verify-email resend failed email-hash={}", maskEmail(email));
            }
        });
    }

    private void compensateKeycloak(String sub) {
        try {
            idp.deleteUser(sub);
        } catch (RuntimeException e) {
            log.error("compensation deleteUser failed sub={} — orphan sweeper will pick up", sub);
        }
    }

    private static String normalise(String email) {
        return email == null ? null : email.trim().toLowerCase(Locale.ROOT);
    }

    private static String firstNameOf(String ownerName) {
        if (ownerName == null) return "";
        int sp = ownerName.indexOf(' ');
        return sp < 0 ? ownerName : ownerName.substring(0, sp);
    }

    private static String lastNameOf(String ownerName) {
        if (ownerName == null) return "";
        int sp = ownerName.indexOf(' ');
        return sp < 0 ? "" : ownerName.substring(sp + 1).trim();
    }

    private static String slugFromName(String name) {
        if (name == null) return UlidCreator.getUlid().toLowerCase();
        String s = name.toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9-]+", "-")
                .replaceAll("-+", "-")
                .replaceAll("(^-|-$)", "");
        if (s.length() < 3) s = s + "-" + UlidCreator.getUlid().toLowerCase().substring(0, 6);
        if (s.length() > 64) s = s.substring(0, 64);
        return s;
    }

    private static String apiStatus(Restaurant.Status s) {
        return switch (s) {
            case PENDING_VERIFICATION -> "PENDING_EMAIL_VERIFICATION";
            case PENDING_APPROVAL -> "PENDING_APPROVAL";
            case ACTIVE -> "ACTIVE";
            case SUSPENDED -> "ACTIVE";  // shouldn't happen at registration
        };
    }

    /** CLAUDE.md rule 11: never log raw email addresses. 8-char SHA-ish prefix is enough to correlate. */
    private static String maskEmail(String email) {
        if (email == null) return "null";
        return Integer.toHexString(email.hashCode());
    }
}
