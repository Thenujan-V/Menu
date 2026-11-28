package lk.qrmenu.it.shared.storage;

import lk.qrmenu.shared.storage.LocalStorageService;
import lk.qrmenu.shared.storage.StorageProperties;
import lk.qrmenu.shared.storage.StorageService;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;

/**
 * AC8 (LOCAL adapter) — runs StorageServiceContractIT against LocalStorageService
 * with a JUnit 5 temp directory (no containers needed).
 *
 * Note: urlIsFetchable() returns false here because we do not start a web server.
 * The URL signing logic is validated in the unit test suite (LocalStorageServiceTest).
 */
class LocalStorageContractIT extends StorageServiceContractIT {

    @TempDir
    Path tempDir;

    @Override
    protected StorageService storageService() {
        StorageProperties props = new StorageProperties();
        props.setProvider("LOCAL");
        props.setSignatureSecret("test-secret-for-contract");
        props.getLocal().setRoot(tempDir.toString());
        try {
            return new LocalStorageService(props);
        } catch (IOException e) {
            throw new RuntimeException("Failed to create LocalStorageService", e);
        }
    }

    @Override
    protected boolean urlIsFetchable() {
        // No web server in this test slice
        return false;
    }
}
