package lk.qrmenu.it.shared.storage;

import lk.qrmenu.shared.storage.AzureBlobStorageService;
import lk.qrmenu.shared.storage.StorageProperties;
import lk.qrmenu.shared.storage.StorageService;
import org.junit.jupiter.api.BeforeAll;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.Duration;

/**
 * AC8 (AZURE_BLOB adapter) — runs StorageServiceContractIT against AzureBlobStorageService
 * pointed at an Azurite Testcontainer (3.33.0).
 *
 * Azurite's well-known Shared Key credential is the standard Azurite dev credential.
 */
@Testcontainers
class AzureBlobStorageContractIT extends StorageServiceContractIT {

    private static final String CONTAINER_NAME = "qrmenu-test";

    // Azurite well-known development connection string
    private static final String AZURITE_CONNECTION_TEMPLATE =
            "DefaultEndpointsProtocol=http;AccountName=devstoreaccount1;"
            + "AccountKey=Eby8vdM02xNOcqFlqUwJPLlmEtlCDXJ1OUzFT50uSRZ6IFsuFq2UVErCz4I6tq/K1SZFPTOtr/KBHBeksoGMGw==;"
            + "BlobEndpoint=http://%s:%d/devstoreaccount1;";

    @Container
    static final GenericContainer<?> AZURITE = new GenericContainer<>(
            "mcr.microsoft.com/azure-storage/azurite:3.33.0")
            .withExposedPorts(10000)
            .withCommand("azurite-blob", "--blobHost", "0.0.0.0", "--loose")
            .waitingFor(Wait.forListeningPort().withStartupTimeout(Duration.ofSeconds(60)));

    private static AzureBlobStorageService service;

    @BeforeAll
    static void setupAzurite() {
        String host = AZURITE.getHost();
        int port = AZURITE.getMappedPort(10000);
        String connectionString = String.format(AZURITE_CONNECTION_TEMPLATE, host, port);

        StorageProperties props = new StorageProperties();
        props.setProvider("AZURE_BLOB");
        props.getAzure().setConnectionString(connectionString);
        props.getAzure().setContainer(CONTAINER_NAME);

        service = new AzureBlobStorageService(props);
        // init() is package-private; call via reflection since we can't modify prod code
        try {
            var initMethod = AzureBlobStorageService.class.getDeclaredMethod("init");
            initMethod.setAccessible(true);
            initMethod.invoke(service);
        } catch (Exception e) {
            throw new RuntimeException("Failed to invoke AzureBlobStorageService.init()", e);
        }
    }

    @Override
    protected StorageService storageService() {
        return service;
    }

    @Override
    protected boolean urlIsFetchable() {
        // SAS URLs from Azurite are fetchable when Azurite is running
        return true;
    }
}
