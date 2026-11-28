package lk.qrmenu.shared.storage;

import jakarta.annotation.PostConstruct;
import lk.qrmenu.shared.exception.StorageException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;

import java.net.URI;
import java.time.Duration;
import java.util.Optional;

/**
 * AWS SDK v2 adapter. Also works with MinIO when {@code app.storage.s3.endpoint} is set.
 */
@Component
@ConditionalOnProperty(name = "app.storage.provider", havingValue = "S3")
public class S3StorageService implements StorageService {

    public static final String PROVIDER = "S3";

    private final StorageProperties props;
    private S3Client client;
    private S3Presigner presigner;

    public S3StorageService(StorageProperties props) {
        this.props = props;
    }

    @PostConstruct
    void init() {
        var cfg = props.getS3();
        var creds = StaticCredentialsProvider.create(
                AwsBasicCredentials.create(cfg.getAccessKey(), cfg.getSecretKey()));
        var clientBuilder = S3Client.builder()
                .region(Region.of(cfg.getRegion()))
                .credentialsProvider(creds)
                .serviceConfiguration(S3Configuration.builder().pathStyleAccessEnabled(cfg.isPathStyle()).build());
        var presignerBuilder = S3Presigner.builder()
                .region(Region.of(cfg.getRegion()))
                .credentialsProvider(creds);
        if (cfg.getEndpoint() != null && !cfg.getEndpoint().isBlank()) {
            clientBuilder.endpointOverride(URI.create(cfg.getEndpoint()));
            presignerBuilder.endpointOverride(URI.create(cfg.getEndpoint()));
        }
        this.client = clientBuilder.build();
        this.presigner = presignerBuilder.build();
    }

    @Override
    public void put(String key, byte[] content, String contentType) {
        try {
            client.putObject(PutObjectRequest.builder()
                            .bucket(props.getS3().getBucket())
                            .key(key)
                            .contentType(contentType)
                            .build(),
                    RequestBody.fromBytes(content));
        } catch (Exception e) {
            throw new StorageException("S3 put failed", e);
        }
    }

    @Override
    public Optional<StoredObject> get(String key) {
        try {
            var resp = client.getObjectAsBytes(GetObjectRequest.builder()
                    .bucket(props.getS3().getBucket()).key(key).build());
            byte[] bytes = resp.asByteArray();
            return Optional.of(new StoredObject(bytes, resp.response().contentType(), bytes.length));
        } catch (NoSuchKeyException e) {
            return Optional.empty();
        } catch (Exception e) {
            throw new StorageException("S3 get failed", e);
        }
    }

    @Override
    public void delete(String key) {
        try {
            client.deleteObject(DeleteObjectRequest.builder()
                    .bucket(props.getS3().getBucket()).key(key).build());
        } catch (Exception e) {
            throw new StorageException("S3 delete failed", e);
        }
    }

    @Override
    public String url(String key, Duration ttl) {
        var presigned = presigner.presignGetObject(GetObjectPresignRequest.builder()
                .signatureDuration(ttl)
                .getObjectRequest(GetObjectRequest.builder()
                        .bucket(props.getS3().getBucket()).key(key).build())
                .build());
        return presigned.url().toString();
    }

    @Override
    public String providerName() { return PROVIDER; }
}
