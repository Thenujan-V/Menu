package lk.qrmenu.restaurant.config;

import org.springframework.stereotype.Component;

import java.util.Locale;
import java.util.Set;

/**
 * Platform-reserved slug set (RE-09). A slug matching one of these is rejected at validation
 * time with {@code 422 SLUG_RESERVED} rather than being persisted and then tripping routing.
 *
 * <p>Deliberately kept in code (not in {@code platform_config}) because these are tied to
 * backend route reservations — editing them at runtime would risk inconsistency. See decisions
 * doc §"Reserved-slug list stays in app config, not the DB".
 */
@Component
public class ReservedSlugs {

    private static final Set<String> RESERVED = Set.of(
            "admin", "api", "www", "media", "public", "platform", "health", "actuator", "assets"
    );

    public boolean isReserved(String slug) {
        if (slug == null) return false;
        return RESERVED.contains(slug.trim().toLowerCase(Locale.ROOT));
    }

    public Set<String> all() { return RESERVED; }
}
