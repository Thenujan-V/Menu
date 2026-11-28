package lk.qrmenu.shared.storage;

import java.time.Duration;
import java.util.Optional;

/**
 * Port for binary storage. Three implementations chosen by {@code app.storage.provider}
 * (D-17): {@link LocalStorageService}, {@link S3StorageService}, {@link AzureBlobStorageService}.
 *
 * Keys are server-generated; callers never pass user input here (CLAUDE.md rule 9).
 */
public interface StorageService {

    /**
     * Store the bytes under the given key. If the key already exists it is overwritten.
     *
     * @throws lk.qrmenu.shared.exception.StorageException on I/O failure
     */
    void put(String key, byte[] content, String contentType);

    Optional<StoredObject> get(String key);

    void delete(String key);

    /**
     * Build a URL that lets a browser fetch the object for a limited time. For LOCAL,
     * this is a signed /media URL. For S3/Azure, a pre-signed URL / SAS.
     */
    String url(String key, Duration ttl);

    /** Storage provider identifier, persisted alongside the key in DB rows. */
    String providerName();

    record StoredObject(byte[] content, String contentType, long bytes) {}
}
