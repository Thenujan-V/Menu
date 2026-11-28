package lk.qrmenu.shared.storage;

import com.azure.storage.blob.BlobClient;
import com.azure.storage.blob.BlobContainerClient;
import com.azure.storage.blob.BlobServiceClient;
import com.azure.storage.blob.BlobServiceClientBuilder;
import com.azure.storage.blob.models.BlobHttpHeaders;
import com.azure.storage.blob.sas.BlobSasPermission;
import com.azure.storage.blob.sas.BlobServiceSasSignatureValues;
import jakarta.annotation.PostConstruct;
import lk.qrmenu.shared.exception.StorageException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.Optional;

/**
 * Azure Storage Blob adapter. Also works with Azurite in tests.
 */
@Component
@ConditionalOnProperty(name = "app.storage.provider", havingValue = "AZURE_BLOB")
public class AzureBlobStorageService implements StorageService {

    public static final String PROVIDER = "AZURE_BLOB";

    private final StorageProperties props;
    private BlobContainerClient container;

    public AzureBlobStorageService(StorageProperties props) {
        this.props = props;
    }

    @PostConstruct
    void init() {
        BlobServiceClient service = new BlobServiceClientBuilder()
                .connectionString(props.getAzure().getConnectionString())
                .buildClient();
        this.container = service.getBlobContainerClient(props.getAzure().getContainer());
        if (!container.exists()) container.create();
    }

    @Override
    public void put(String key, byte[] content, String contentType) {
        try {
            BlobClient blob = container.getBlobClient(key);
            blob.upload(new ByteArrayInputStream(content), content.length, true);
            blob.setHttpHeaders(new BlobHttpHeaders().setContentType(contentType));
        } catch (Exception e) {
            throw new StorageException("Azure put failed", e);
        }
    }

    @Override
    public Optional<StoredObject> get(String key) {
        try {
            BlobClient blob = container.getBlobClient(key);
            if (!blob.exists()) return Optional.empty();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            blob.downloadStream(out);
            byte[] bytes = out.toByteArray();
            String ct = blob.getProperties().getContentType();
            return Optional.of(new StoredObject(bytes, ct == null ? "application/octet-stream" : ct, bytes.length));
        } catch (Exception e) {
            throw new StorageException("Azure get failed", e);
        }
    }

    @Override
    public void delete(String key) {
        try {
            container.getBlobClient(key).deleteIfExists();
        } catch (Exception e) {
            throw new StorageException("Azure delete failed", e);
        }
    }

    @Override
    public String url(String key, Duration ttl) {
        BlobClient blob = container.getBlobClient(key);
        var perms = new BlobSasPermission().setReadPermission(true);
        var values = new BlobServiceSasSignatureValues(OffsetDateTime.now().plus(ttl), perms);
        String sas = blob.generateSas(values);
        return blob.getBlobUrl() + "?" + sas;
    }

    @Override
    public String providerName() { return PROVIDER; }
}
