package lk.qrmenu.shared.service;

import lk.qrmenu.shared.exception.IdempotencyKeyReusedException;
import lk.qrmenu.shared.model.IdempotencyRecord;
import lk.qrmenu.shared.repository.IdempotencyRecordRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.function.Supplier;

/**
 * Helper for idempotent commands (rule 3).
 *
 * Contract (see docs/architecture.md section 3.8):
 * - same (scope, key, requestHash) → return stored response, do NOT run supplier.
 * - same (scope, key) but different hash → 409 IDEMPOTENCY_KEY_REUSED.
 * - new key → insert row, run supplier, persist response.
 * - concurrent inserts: one wins on the unique key, the other reads back and returns the winner's response.
 */
@Service
public class IdempotencyService {

    public static final String SCOPE_ORDER_SUBMIT = "ORDER_SUBMIT";
    public static final String SCOPE_ORDER_ACCEPT = "ORDER_ACCEPT";
    public static final String SCOPE_ORDER_STATUS = "ORDER_STATUS";

    private final IdempotencyRecordRepository repo;

    public IdempotencyService(IdempotencyRecordRepository repo) {
        this.repo = repo;
    }

    /**
     * Run {@code supplier} exactly once per (scope, key, hash).
     *
     * @param serializedResponse converts the returned value to JSON for caching
     */
    @Transactional
    public <T> IdempotencyResult<T> runOnce(String scope,
                                            String key,
                                            String requestHash,
                                            Supplier<T> supplier,
                                            java.util.function.Function<T, String> serializedResponse) {
        var existing = repo.findByScopeAndKey(scope, key);
        if (existing.isPresent()) {
            IdempotencyRecord rec = existing.get();
            if (!rec.getRequestHash().equals(requestHash)) {
                throw new IdempotencyKeyReusedException(
                        "Idempotency key already used with a different payload");
            }
            return new IdempotencyResult<>(null, rec.getResponseJson(), true);
        }

        IdempotencyRecord rec = IdempotencyRecord.create(scope, key, requestHash);
        try {
            repo.saveAndFlush(rec);
        } catch (DataIntegrityViolationException dup) {
            // Lost the race — re-read the winner.
            var winner = repo.findByScopeAndKey(scope, key)
                    .orElseThrow(() -> dup);
            if (!winner.getRequestHash().equals(requestHash)) {
                throw new IdempotencyKeyReusedException(
                        "Idempotency key already used with a different payload");
            }
            return new IdempotencyResult<>(null, winner.getResponseJson(), true);
        }

        T result = supplier.get();
        String json = serializedResponse.apply(result);
        rec.setResponseJson(json);
        return new IdempotencyResult<>(result, json, false);
    }

    public static String hashRequest(String canonicalBody) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(canonicalBody.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public record IdempotencyResult<T>(T value, String storedResponseJson, boolean replayed) {}
}
