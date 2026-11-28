package lk.qrmenu.shared.storage;

import lk.qrmenu.shared.exception.AppException;
import lk.qrmenu.shared.exception.ErrorCode;
import lk.qrmenu.shared.exception.StorageException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.util.UriUtils;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Stores files under {@code app.storage.local.root} and serves them through {@code /media/{key}}
 * with HMAC-signed, expiring URLs. Key safety: keys are server-generated ULIDs and we additionally
 * reject any key containing path-traversal fragments or absolute parts before touching disk.
 */
@Component
@ConditionalOnProperty(name = "app.storage.provider", havingValue = "LOCAL", matchIfMissing = true)
public class LocalStorageService implements StorageService {

    public static final String PROVIDER = "LOCAL";

    private final Path root;
    private final String signatureSecret;

    public LocalStorageService(StorageProperties props) throws IOException {
        this.root = Path.of(props.getLocal().getRoot()).toAbsolutePath().normalize();
        this.signatureSecret = props.getSignatureSecret();
        Files.createDirectories(this.root);
    }

    @Override
    public void put(String key, byte[] content, String contentType) {
        Path dest = resolveSafe(key);
        try {
            Files.createDirectories(dest.getParent());
            Path tmp = Files.createTempFile(dest.getParent(), ".upload", ".tmp");
            Files.write(tmp, content);
            Files.move(tmp, dest, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new StorageException("Local storage write failed", e);
        }
    }

    @Override
    public Optional<StoredObject> get(String key) {
        Path src = resolveSafe(key);
        if (!Files.exists(src)) return Optional.empty();
        try {
            byte[] bytes = Files.readAllBytes(src);
            String ct = Files.probeContentType(src);
            return Optional.of(new StoredObject(bytes, ct == null ? "application/octet-stream" : ct, bytes.length));
        } catch (IOException e) {
            throw new StorageException("Local storage read failed", e);
        }
    }

    @Override
    public void delete(String key) {
        Path src = resolveSafe(key);
        try {
            Files.deleteIfExists(src);
        } catch (IOException e) {
            throw new StorageException("Local storage delete failed", e);
        }
    }

    @Override
    public String url(String key, Duration ttl) {
        long exp = Instant.now().plus(ttl).getEpochSecond();
        String sig = sign(key, exp);
        return "/media/" + UriUtils.encodePath(key, StandardCharsets.UTF_8)
                + "?exp=" + exp
                + "&sig=" + URLEncoder.encode(sig, StandardCharsets.UTF_8);
    }

    @Override
    public String providerName() {
        return PROVIDER;
    }

    /** Path-traversal defence (D-17). Keys may not contain {@code ..}, backslashes or lead with "/". */
    public Path resolveSafe(String key) {
        if (key == null || key.isBlank()) {
            throw new AppException(ErrorCode.STORAGE_KEY_INVALID, HttpStatus.BAD_REQUEST, "Empty storage key");
        }
        if (key.contains("..") || key.contains("\\") || key.startsWith("/") || key.contains(":")) {
            throw new AppException(ErrorCode.STORAGE_KEY_INVALID, HttpStatus.BAD_REQUEST, "Illegal storage key");
        }
        Path dest = root.resolve(key).normalize();
        if (!dest.startsWith(root)) {
            throw new AppException(ErrorCode.STORAGE_KEY_INVALID, HttpStatus.BAD_REQUEST,
                    "Storage key escapes root");
        }
        return dest;
    }

    public String sign(String key, long exp) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(signatureSecret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] out = mac.doFinal((key + ":" + exp).getBytes(StandardCharsets.UTF_8));
            return java.util.HexFormat.of().formatHex(out);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    public boolean verify(String key, long exp, String sig) {
        if (Instant.ofEpochSecond(exp).isBefore(Instant.now())) return false;
        String expected = sign(key, exp);
        return constantTimeEquals(expected, sig);
    }

    private static boolean constantTimeEquals(String a, String b) {
        if (a == null || b == null || a.length() != b.length()) return false;
        int r = 0;
        for (int i = 0; i < a.length(); i++) r |= a.charAt(i) ^ b.charAt(i);
        return r == 0;
    }

    public Path getRoot() { return root; }
}
