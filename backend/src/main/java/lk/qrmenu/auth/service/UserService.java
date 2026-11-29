package lk.qrmenu.auth.service;

import lk.qrmenu.auth.repository.UserRepository;
import lk.qrmenu.shared.model.User;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

/**
 * Module-level facade for the {@code auth} user aggregate. Other modules must access users
 * through this service (never {@link UserRepository} directly), per the cross-module rule
 * in CLAUDE.md and enforced by {@code ModuleBoundariesTest}.
 */
@Service
public class UserService {

    private final UserRepository userRepository;

    public UserService(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    @Transactional(readOnly = true)
    public Optional<User> findById(Long id) {
        if (id == null) return Optional.empty();
        return userRepository.findById(id);
    }

    @Transactional(readOnly = true)
    public Optional<User> findByKeycloakSub(String keycloakSub) {
        if (keycloakSub == null) return Optional.empty();
        return userRepository.findByKeycloakSub(keycloakSub);
    }

    @Transactional(readOnly = true)
    public Optional<User> findByEmail(String email) {
        if (email == null) return Optional.empty();
        return userRepository.findByEmail(email);
    }

    @Transactional(readOnly = true)
    public boolean existsByEmail(String email) {
        return email != null && userRepository.existsByEmail(email);
    }

    @Transactional
    public User save(User user) {
        return userRepository.save(user);
    }
}
