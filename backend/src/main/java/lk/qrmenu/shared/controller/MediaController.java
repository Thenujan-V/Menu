package lk.qrmenu.shared.controller;

import jakarta.servlet.http.HttpServletRequest;
import lk.qrmenu.shared.exception.NotFoundException;
import lk.qrmenu.shared.storage.LocalStorageService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;

/**
 * Serves LOCAL storage files at {@code /media/{key}} behind an HMAC-signed, expiring URL.
 * Only wired when the provider is LOCAL. S3/Azure clients fetch directly from the cloud via
 * {@link lk.qrmenu.shared.storage.StorageService#url}.
 */
@RestController
@RequestMapping("/media")
public class MediaController {

    private final LocalStorageService local;

    /** Optional: the bean only exists when {@code app.storage.provider=LOCAL}. */
    @Autowired(required = false)
    public MediaController(LocalStorageService local) {
        this.local = local;
    }

    @GetMapping("/**")
    public ResponseEntity<byte[]> serve(@RequestParam long exp,
                                        @RequestParam String sig,
                                        HttpServletRequest request) {
        if (local == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        String uri = request.getRequestURI();
        int prefix = uri.indexOf("/media/");
        if (prefix < 0) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        String key = uri.substring(prefix + "/media/".length());
        if (!local.verify(key, exp, sig)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Signature invalid or expired");
        }
        var obj = local.get(key).orElseThrow(() -> new NotFoundException("media key not found"));
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(obj.contentType()))
                .cacheControl(CacheControl.maxAge(Duration.ofDays(7)).cachePublic())
                .body(obj.content());
    }
}
