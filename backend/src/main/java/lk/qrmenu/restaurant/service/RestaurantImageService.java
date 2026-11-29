package lk.qrmenu.restaurant.service;

import com.github.f4b6a3.ulid.UlidCreator;
import lk.qrmenu.restaurant.dto.RestaurantImageResponse;
import lk.qrmenu.restaurant.repository.RestaurantRepository;
import lk.qrmenu.shared.exception.AppException;
import lk.qrmenu.shared.exception.ErrorCode;
import lk.qrmenu.shared.model.Restaurant;
import lk.qrmenu.shared.service.AuditService;
import lk.qrmenu.shared.service.OutboxWriter;
import lk.qrmenu.shared.storage.ImageValidator;
import lk.qrmenu.shared.storage.StorageService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;

/**
 * Logo + cover upload (AC2 / RE-03..RE-04).
 *
 * <p>Steps in one transaction:
 * <ol>
 *   <li>Validate + re-encode bytes via {@link ImageValidator} (strips EXIF, allow-list).</li>
 *   <li>Generate a tenant-scoped storage key {@code {publicId}/branding/{ulid}.{ext}} and
 *       write it via {@link StorageService#put}.</li>
 *   <li>Update the {@code Restaurant} (provider + key) under its {@code @Version} lock.</li>
 *   <li>If a previous blob existed, emit an outbox event for async deletion — never delete
 *       synchronously inside the business transaction (D-17).</li>
 *   <li>Audit.</li>
 * </ol>
 *
 * <p>The returned URL is short-lived (15 min) for immediate UI preview; long-term rendering
 * uses the same {@code StorageService.url()} contract against the stored (provider, key).
 */
@Service
public class RestaurantImageService {

    public enum Kind { LOGO, COVER }

    private static final Duration DEFAULT_URL_TTL = Duration.ofMinutes(15);

    private final RestaurantRepository restaurantRepository;
    private final StorageService storageService;
    private final ImageValidator imageValidator;
    private final OutboxWriter outboxWriter;
    private final AuditService auditService;

    public RestaurantImageService(RestaurantRepository restaurantRepository,
                                  StorageService storageService,
                                  ImageValidator imageValidator,
                                  OutboxWriter outboxWriter,
                                  AuditService auditService) {
        this.restaurantRepository = restaurantRepository;
        this.storageService = storageService;
        this.imageValidator = imageValidator;
        this.outboxWriter = outboxWriter;
        this.auditService = auditService;
    }

    @Transactional
    public RestaurantImageResponse upload(Long restaurantId, Long actorUserId, Kind kind,
                                          byte[] content, String declaredContentType) {
        Restaurant r = restaurantRepository.findById(restaurantId)
                .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND,
                        HttpStatus.NOT_FOUND, "Restaurant not found"));

        ImageValidator.ValidatedImage validated = imageValidator.validate(content, declaredContentType);

        String ext = extensionFor(validated.contentType());
        String key = r.getPublicId() + "/branding/" + kind.name().toLowerCase() + "-"
                + UlidCreator.getUlid() + "." + ext;
        storageService.put(key, validated.content(), validated.contentType());

        String previousKey;
        Restaurant.StorageProvider previousProvider;
        Restaurant.StorageProvider newProvider = Restaurant.StorageProvider.valueOf(storageService.providerName());
        if (kind == Kind.LOGO) {
            previousKey = r.getLogoStorageKey();
            previousProvider = r.getLogoStorageProvider();
            r.setLogo(newProvider, key);
        } else {
            previousKey = r.getCoverStorageKey();
            previousProvider = r.getCoverStorageProvider();
            r.setCover(newProvider, key);
        }
        restaurantRepository.save(r);

        // Async delete via outbox (D-17). Never delete synchronously here — a failed delete
        // must not unwind the business transaction.
        if (previousKey != null && previousProvider != null) {
            outboxWriter.write(restaurantId, "RESTAURANT_IMAGE",
                    String.valueOf(r.getId()), "STORAGE_OBJECT_DELETE_REQUESTED",
                    "{\"provider\":\"" + previousProvider + "\",\"key\":\""
                            + previousKey.replace("\"", "\\\"") + "\"}");
        }

        auditService.record(restaurantId, actorUserId, "STAFF",
                kind == Kind.LOGO ? "RESTAURANT_LOGO_UPDATED" : "RESTAURANT_COVER_UPDATED",
                "RESTAURANT", restaurantId,
                "{\"bytes\":" + validated.content().length + ",\"contentType\":\""
                        + validated.contentType() + "\"}");

        String url = storageService.url(key, DEFAULT_URL_TTL);
        return kind == Kind.LOGO
                ? RestaurantImageResponse.logo(newProvider.name(), url,
                        validated.content().length, validated.contentType())
                : RestaurantImageResponse.cover(newProvider.name(), url,
                        validated.content().length, validated.contentType());
    }

    private static String extensionFor(String contentType) {
        return switch (contentType) {
            case "image/jpeg" -> "jpg";
            case "image/png" -> "png";
            case "image/webp" -> "webp";
            default -> "bin";
        };
    }
}
