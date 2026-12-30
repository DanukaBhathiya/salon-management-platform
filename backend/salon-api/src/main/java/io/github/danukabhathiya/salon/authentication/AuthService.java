package io.github.danukabhathiya.salon.authentication;

import io.github.danukabhathiya.salon.common.ApiException;
import io.github.danukabhathiya.salon.config.AppProperties;
import io.github.danukabhathiya.salon.security.AccessTokens;
import io.github.danukabhathiya.salon.tenant.TenantService;
import io.github.danukabhathiya.salon.tenant.TenantSummary;
import io.github.danukabhathiya.salon.user.User;
import io.github.danukabhathiya.salon.user.UserRepository;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

@Service
class AuthService {

    record UserSummary(UUID id, String fullName, String email) {}

    record Session(String accessToken, long expiresInSeconds, UserSummary user, List<TenantSummary> tenants, UUID activeTenantId) {}

    record SignedIn(Session session, RefreshTokens.Issued refreshToken) {}

    private static final int MAX_BCRYPT_BYTES = 72;
    private static final int FAILURES_PER_ACCOUNT = 5;
    private static final int FAILURES_PER_ADDRESS = 50;

    private final UserRepository users;
    private final TenantService tenants;
    private final RefreshTokens refreshTokens;
    private final AccessTokens accessTokens;
    private final PasswordEncoder passwords;
    private final AttemptLimiter limiter;
    private final AppProperties properties;
    private final String dummyHash;

    AuthService(UserRepository users, TenantService tenants, RefreshTokens refreshTokens, AccessTokens accessTokens,
            PasswordEncoder passwords, AttemptLimiter limiter, AppProperties properties) {
        this.users = users;
        this.tenants = tenants;
        this.refreshTokens = refreshTokens;
        this.accessTokens = accessTokens;
        this.passwords = passwords;
        this.limiter = limiter;
        this.properties = properties;
        this.dummyHash = passwords.encode(UUID.randomUUID().toString());
    }

    SignedIn register(String fullName, String email, String password, String address) {
        var addressKey = "register:" + address;
        limiter.check(addressKey, properties.auth().registrationsPerAddress());
        limiter.record(addressKey);
        if (password.getBytes(StandardCharsets.UTF_8).length > MAX_BCRYPT_BYTES) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "PASSWORD_TOO_LONG", "This password is too long.");
        }
        User user;
        try {
            user = users.saveAndFlush(new User(fullName.strip(), normalize(email), passwords.encode(password)));
        } catch (DataIntegrityViolationException e) {
            throw new ApiException(HttpStatus.CONFLICT, "EMAIL_TAKEN", "An account with this email already exists.");
        }
        return signIn(user);
    }

    SignedIn login(String email, String password, String address) {
        var accountKey = "login:" + address + ":" + normalize(email);
        var addressKey = "login:" + address;
        limiter.check(accountKey, FAILURES_PER_ACCOUNT);
        limiter.check(addressKey, FAILURES_PER_ADDRESS);

        var user = users.findByEmail(normalize(email)).orElse(null);
        // Always hash, so response time does not reveal whether the account exists.
        var matches = passwords.matches(password, user == null ? dummyHash : user.getPasswordHash());
        if (user == null || !matches || !user.isActive()) {
            limiter.record(accountKey);
            limiter.record(addressKey);
            throw new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "Incorrect email or password.");
        }
        limiter.reset(accountKey);
        return signIn(user);
    }

    SignedIn refresh(String refreshToken) {
        return resume(refreshTokens.rotate(refreshToken));
    }

    SignedIn switchTenant(String refreshToken, UUID userId, UUID tenantId) {
        if (tenants.activeRoles(userId, tenantId).isEmpty()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "TENANT_NOT_FOUND", "Salon not found.");
        }
        return resume(refreshTokens.rotateInto(refreshToken, userId, tenantId));
    }

    void logout(String refreshToken) {
        refreshTokens.revoke(refreshToken);
    }

    private SignedIn signIn(User user) {
        var memberships = tenants.listForUser(user.getId());
        var tenantId = memberships.isEmpty() ? null : memberships.getFirst().id();
        return new SignedIn(session(user, memberships, tenantId), refreshTokens.start(user.getId(), tenantId));
    }

    private SignedIn resume(RefreshTokens.Issued token) {
        var user = users.findById(token.userId()).filter(User::isActive).orElseThrow(() ->
                new ApiException(HttpStatus.UNAUTHORIZED, "SESSION_EXPIRED", "Your session has ended. Please sign in again."));
        var memberships = tenants.listForUser(user.getId());
        var tenantId = memberships.stream().map(TenantSummary::id).filter(id -> id.equals(token.tenantId())).findFirst().orElse(null);
        return new SignedIn(session(user, memberships, tenantId), token);
    }

    private Session session(User user, List<TenantSummary> memberships, UUID tenantId) {
        return new Session(accessTokens.issue(user.getId(), tenantId), properties.auth().accessTokenTtl().toSeconds(),
                new UserSummary(user.getId(), user.getFullName(), user.getEmail()), memberships, tenantId);
    }

    private static String normalize(String email) {
        return email.strip().toLowerCase(Locale.ROOT);
    }
}
