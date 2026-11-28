package lk.qrmenu.auth.repository;

import lk.qrmenu.shared.model.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface UserRepository extends JpaRepository<User, Long> {

    Optional<User> findByKeycloakSub(String keycloakSub);

    Optional<User> findByEmail(String email);

    boolean existsByEmail(String email);
}
