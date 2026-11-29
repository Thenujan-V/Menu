package lk.qrmenu.restaurant.dto;

import java.time.Instant;
import java.util.List;

/**
 * Response for {@code POST /api/restaurants/me/publish}. When publishing fails, the controller
 * maps the service's {@code PublishRequirementsNotMetException} to a {@code ProblemDetail} with
 * {@code missing} property populated and {@code 422 PUBLISH_REQUIREMENTS_NOT_MET}.
 */
public record PublishResponse(
        boolean published,
        Instant publishedAt,
        List<String> missing            // empty on success
) {}
