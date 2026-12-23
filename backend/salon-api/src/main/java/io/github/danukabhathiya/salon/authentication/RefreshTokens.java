package io.github.danukabhathiya.salon.authentication;

import io.github.danukabhathiya.salon.common.ApiException;
import io.github.danukabhathiya.salon.config.AppProperties;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Issues single-use refresh tokens. Only their hashes are stored. */
@Service
class RefreshTokens {

    record Issued(String value, UUID userId, UUID tenantId, Instant expiresAt) {}

    private static final Logger log = LoggerFactory.getLogger(RefreshTokens.class);

    private final RefreshTokenRepository repository;
    private final AppProperties properties;
    private final SecureRandom random = new SecureRandom();

    RefreshTokens(RefreshTokenRepository repository, AppProperties properties) {
        this.repository = repository;
        this.properties = properties;
    }

    @Transactional
    public Issued start(UUID userId, UUID tenantId) {
        return issue(userId, UUID.randomUUID(), tenantId, Instant.now().plus(properties.auth().refreshTokenTtl()));
    }

    /** Exchanges a token for a new one, keeping its tenant. Reuse of a spent token ends the whole session. */
    @Transactional(noRollbackFor = ApiException.class)
    public Issued rotate(String value) {
        return exchange(value, null, null);
    }

    /** As {@link #rotate}, for a caller already authorized to act in the new tenant. */
    @Transactional(noRollbackFor = ApiException.class)
    public Issued rotateInto(String value, UUID expectedUserId, UUID tenantId) {
        return exchange(value, expectedUserId, tenantId);
    }

    @Transactional
    public void revoke(String value) {
        if (value != null) {
            repository.findForUpdate(hash(value)).ifPresent(t -> repository.revokeFamily(t.getFamilyId(), Instant.now()));
        }
    }

    private Issued exchange(String value, UUID expectedUserId, UUID newTenantId) {
        var now = Instant.now();
        var token = value == null ? null : repository.findForUpdate(hash(value)).orElse(null);
        if (token == null || (expectedUserId != null && !expectedUserId.equals(token.getUserId()))) {
            throw expired();
        }
        if (!token.isUsable(now)) {
            if (token.isUsed()) {
                log.warn("Refresh token reuse detected; ending session family {}", token.getFamilyId());
                repository.revokeFamily(token.getFamilyId(), now);
            }
            throw expired();
        }
        token.markUsed(now);
        return issue(token.getUserId(), token.getFamilyId(),
                newTenantId == null ? token.getActiveTenantId() : newTenantId, token.getExpiresAt());
    }

    private Issued issue(UUID userId, UUID familyId, UUID tenantId, Instant expiresAt) {
        var bytes = new byte[32];
        random.nextBytes(bytes);
        var value = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        repository.save(new RefreshToken(userId, familyId, tenantId, hash(value), expiresAt));
        return new Issued(value, userId, tenantId, expiresAt);
    }

    private static ApiException expired() {
        return new ApiException(HttpStatus.UNAUTHORIZED, "SESSION_EXPIRED", "Your session has ended. Please sign in again.");
    }

    private static String hash(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
