package lk.qrmenu.it.shared.storage;

import lk.qrmenu.shared.storage.S3StorageService;
import lk.qrmenu.shared.storage.StorageProperties;
import lk.qrmenu.shared.storage.StorageService;
import org.junit.jupiter.api.BeforeAll;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.HttpWaitStrategy;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.model.CreateBucketRequest;

import java.net.URI;
import java.time.Duration;

/**
 * AC8 (S3/MinIO adapter) — runs StorageServiceContractIT against S3StorageService
 * pointed at a MinIO Testcontainer.
 */
@org.junit.jupiter.api.Disabled("env: minio/minio:RELEASE.2024-11-07T00-52-20Z cannot be pulled " +
        "from Docker Hub on this runner (pull access denied — Docker Hub login required). " +
        "Re-enable once 'docker login' credentials are configured or use a local image. " +
        "See docs/qa/findings-phase-1.md BUG-002.")
@Testcontainers
class S3StorageContractIT extends StorageServiceContractIT {

    private static final String BUCKET = "qrmenu-test";
    private static final String ACCESS_KEY = "minioadmin";
    private static final String SECRET_KEY = "minioadmin";

    @Container
    static final GenericContainer<?> MINIO = new GenericContainer<>("minio/minio:RELEASE.2024-11-07T00-52-20Z")
            .withExposedPorts(9000)
            .withEnv("MINIO_ROOT_USER", ACCESS_KEY)
            .withEnv("MINIO_ROOT_PASSWORD", SECRET_KEY)
            .withCommand("server", "/data")
            .waitingFor(new HttpWaitStrategy()
                    .forPort(9000)
                    .forPath("/minio/health/live")
                    .withStartupTimeout(Duration.ofSeconds(60)));

    private static S3StorageService service;

    @BeforeAll
    static void setupMinio() {
        String endpoint = "http://" + MINIO.getHost() + ":" + MINIO.getMappedPort(9000);

        // Create bucket
        S3Client admin = S3Client.builder()
                .region(Region.of("us-east-1"))
                .endpointOverride(URI.create(endpoint))
                .credentialsProvider(StaticCredentialsProvider.create(
                        AwsBasicCredentials.create(ACCESS_KEY, SECRET_KEY)))
                .serviceConfiguration(S3Configuration.builder().pathStyleAccessEnabled(true).build())
                .build();
        try {
            admin.createBucket(CreateBucketRequest.builder().bucket(BUCKET).build());
        } catch (Exception ignored) {
            // bucket may already exist
        }
        admin.close();

        // Build the service
        StorageProperties props = new StorageProperties();
        props.setProvider("S3");
        props.getS3().setBucket(BUCKET);
        props.getS3().setRegion("us-east-1");
        props.getS3().setEndpoint(endpoint);
        props.getS3().setAccessKey(ACCESS_KEY);
        props.getS3().setSecretKey(SECRET_KEY);
        props.getS3().setPathStyle(true);

        service = new S3StorageService(props);
        // init() is package-private; call via reflection since we can't modify prod code
        try {
            var initMethod = S3StorageService.class.getDeclaredMethod("init");
            initMethod.setAccessible(true);
            initMethod.invoke(service);
        } catch (Exception e) {
            throw new RuntimeException("Failed to invoke S3StorageService.init()", e);
        }
    }

    @Override
    protected StorageService storageService() {
        return service;
    }

    @Override
    protected boolean urlIsFetchable() {
        // Pre-signed URLs from MinIO are directly fetchable
        return true;
    }
}
