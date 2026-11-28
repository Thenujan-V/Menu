package lk.qrmenu.unit.shared.storage;

import lk.qrmenu.shared.exception.AppException;
import lk.qrmenu.shared.exception.ErrorCode;
import lk.qrmenu.shared.storage.LocalStorageService;
import lk.qrmenu.shared.storage.StorageProperties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Covers AC8 (LOCAL contract) key-safety and signed URL verification.
 */
class LocalStorageServiceTest {

    private LocalStorageService newService(Path root) throws Exception {
        StorageProperties props = new StorageProperties();
        props.getLocal().setRoot(root.toString());
        props.setSignatureSecret("test-secret");
        return new LocalStorageService(props);
    }

    @Test
    void putGetDeleteRoundtrip(@TempDir Path root) throws Exception {
        var svc = newService(root);
        svc.put("r1/food/a.bin", new byte[]{1, 2, 3}, "application/octet-stream");
        var obj = svc.get("r1/food/a.bin").orElseThrow();
        assertThat(obj.content()).containsExactly(1, 2, 3);
        svc.delete("r1/food/a.bin");
        assertThat(svc.get("r1/food/a.bin")).isEmpty();
    }

    @Test
    void rejectsTraversalKey(@TempDir Path root) throws Exception {
        var svc = newService(root);
        assertThatThrownBy(() -> svc.put("../outside", new byte[]{1}, "application/octet-stream"))
                .isInstanceOf(AppException.class)
                .extracting("code").isEqualTo(ErrorCode.STORAGE_KEY_INVALID);
        assertThatThrownBy(() -> svc.put("/abs/path", new byte[]{1}, "application/octet-stream"))
                .isInstanceOf(AppException.class);
    }

    @Test
    void signedUrl_verifiesAndExpires(@TempDir Path root) throws Exception {
        var svc = newService(root);
        svc.put("r1/food/a.bin", new byte[]{1}, "application/octet-stream");
        String url = svc.url("r1/food/a.bin", Duration.ofMinutes(5));
        assertThat(url).startsWith("/media/r1/food/a.bin?exp=").contains("&sig=");
        // Extract exp + sig for direct verification.
        long exp = Long.parseLong(url.replaceAll(".*exp=(\\d+).*", "$1"));
        String sig = url.replaceAll(".*sig=([0-9a-f]+).*", "$1");
        assertThat(svc.verify("r1/food/a.bin", exp, sig)).isTrue();
        assertThat(svc.verify("r1/food/other.bin", exp, sig)).isFalse();
        // Expired:
        assertThat(svc.verify("r1/food/a.bin", 1L, sig)).isFalse();
    }

    @Test
    void verify_tamperedSignatureFails(@TempDir Path root) throws Exception {
        var svc = newService(root);
        long exp = System.currentTimeMillis() / 1000 + 300;
        String good = svc.sign("x/y", exp);
        String bad = good.substring(0, good.length() - 1) + (good.endsWith("0") ? "1" : "0");
        assertThat(svc.verify("x/y", exp, bad)).isFalse();
    }

    @Test
    void writeIsAtomic(@TempDir Path root) throws Exception {
        var svc = newService(root);
        svc.put("r1/x.bin", new byte[]{9}, "application/octet-stream");
        // No stray .tmp files left behind.
        try (var s = Files.walk(root)) {
            assertThat(s.filter(p -> p.getFileName().toString().endsWith(".tmp")).toList()).isEmpty();
        }
    }
}
