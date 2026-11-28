package lk.qrmenu.auth.config;

import lk.qrmenu.auth.repository.UserRepository;
import lk.qrmenu.shared.model.User;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;

/**
 * On first-sight projection of a Keycloak user into the local {@code users} table. Called by
 * {@link StaffMembershipFilter} on every authenticated staff request. Idempotent: if the row
 * already exists (by {@code keycloak_sub}), returns it. A concurrent race on first login is
 * resolved by the UNIQUE(keycloak_sub) index — we catch the integrity violation and re-read.
 */
@Component
public class UserAutoProvisioner {

    private final UserRepository userRepository;

    public UserAutoProvisioner(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public User projectOnFirstSight(JwtPrincipal principal) {
        var existing = userRepository.findByKeycloakSub(principal.sub());
        if (existing.isPresent()) {
            return existing.get();
        }
        String email = principal.email() == null ? principal.sub() + "@unknown.local"
                : principal.email().trim().toLowerCase(Locale.ROOT);
        String name = principal.name() == null ? email : principal.name();
        try {
            return userRepository.save(User.create(principal.sub(), email, name));
        } catch (DataIntegrityViolationException dup) {
            // concurrent first-login — re-read.
            return userRepository.findByKeycloakSub(principal.sub())
                    .orElseThrow(() -> dup);
        }
    }
}
