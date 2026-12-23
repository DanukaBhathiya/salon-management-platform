package io.github.danukabhathiya.salon.authentication;

import io.github.danukabhathiya.salon.authentication.AuthService.Session;
import io.github.danukabhathiya.salon.authentication.AuthService.SignedIn;
import io.github.danukabhathiya.salon.config.AppProperties;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
class AuthController {

    private static final String COOKIE = "refresh_token";

    record RegisterRequest(
            @NotBlank @Size(max = 120) String fullName,
            @NotBlank @Email @Size(max = 254) String email,
            @NotNull @Size(min = 10, max = 72, message = "must be 10 to 72 characters") String password) {}

    record LoginRequest(@NotBlank @Size(max = 254) String email, @NotBlank @Size(max = 200) String password) {}

    record SwitchTenantRequest(@NotNull UUID tenantId) {}

    private final AuthService auth;
    private final AppProperties properties;

    AuthController(AuthService auth, AppProperties properties) {
        this.auth = auth;
        this.properties = properties;
    }

    @PostMapping("/register")
    ResponseEntity<Session> register(@Valid @RequestBody RegisterRequest body, HttpServletRequest request) {
        return respond(HttpStatus.CREATED, auth.register(body.fullName(), body.email(), body.password(), request.getRemoteAddr()));
    }

    @PostMapping("/login")
    ResponseEntity<Session> login(@Valid @RequestBody LoginRequest body, HttpServletRequest request) {
        return respond(HttpStatus.OK, auth.login(body.email(), body.password(), request.getRemoteAddr()));
    }

    @PostMapping("/refresh")
    ResponseEntity<Session> refresh(@CookieValue(name = COOKIE, required = false) String token) {
        return respond(HttpStatus.OK, auth.refresh(token));
    }

    @PostMapping("/switch-tenant")
    ResponseEntity<Session> switchTenant(@CookieValue(name = COOKIE, required = false) String token,
            @AuthenticationPrincipal Jwt user, @Valid @RequestBody SwitchTenantRequest body) {
        return respond(HttpStatus.OK, auth.switchTenant(token, UUID.fromString(user.getSubject()), body.tenantId()));
    }

    @PostMapping("/logout")
    ResponseEntity<Void> logout(@CookieValue(name = COOKIE, required = false) String token) {
        auth.logout(token);
        return ResponseEntity.noContent().header(HttpHeaders.SET_COOKIE, cookie("", Duration.ZERO)).build();
    }

    private ResponseEntity<Session> respond(HttpStatus status, SignedIn signedIn) {
        var token = signedIn.refreshToken();
        return ResponseEntity.status(status)
                .header(HttpHeaders.SET_COOKIE, cookie(token.value(), Duration.between(Instant.now(), token.expiresAt())))
                .body(signedIn.session());
    }

    private String cookie(String value, Duration maxAge) {
        return ResponseCookie.from(COOKIE, value)
                .httpOnly(true)
                .secure(properties.auth().secureCookie())
                .sameSite("Strict")
                .path("/api/v1/auth")
                .maxAge(maxAge)
                .build()
                .toString();
    }
}
