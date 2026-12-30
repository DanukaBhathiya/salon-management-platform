package io.github.danukabhathiya.salon;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import tools.jackson.databind.JsonNode;

class AuthenticationTests extends ApiTest {

    @Test
    void registersAndSignsInIgnoringEmailCase() {
        var email = newEmail();
        register(email);

        var login = loginOf(call(HttpMethod.POST, "/auth/login",
                Map.of("email", email.toUpperCase(Locale.ROOT), "password", PASSWORD), null, null));

        assertThat(login.body().at("/user/email").asString()).isEqualTo(email);
        assertThat(login.body().toString()).doesNotContain("password");
    }

    @Test
    void refreshCookieIsHiddenFromScriptsAndOtherSites() {
        var response = call(HttpMethod.POST, "/auth/register",
                Map.of("fullName", "Test", "email", newEmail(), "password", PASSWORD), null, null);

        assertThat(response.getHeaders().getFirst(HttpHeaders.SET_COOKIE))
                .contains("HttpOnly", "Secure", "SameSite=Strict", "Path=/api/v1/auth");
    }

    @Test
    void rejectsDuplicateEmailWeakPasswordAndWrongPassword() {
        var email = newEmail();
        register(email);

        assertProblem(call(HttpMethod.POST, "/auth/register",
                Map.of("fullName", "Test", "email", email, "password", PASSWORD), null, null), HttpStatus.CONFLICT, "EMAIL_TAKEN");
        var weak = call(HttpMethod.POST, "/auth/register",
                Map.of("fullName", "Test", "email", newEmail(), "password", "short"), null, null);
        assertProblem(weak, HttpStatus.BAD_REQUEST, "VALIDATION_FAILED");
        assertThat(weak.getBody().at("/errors/password").asString()).isNotBlank();
        assertProblem(call(HttpMethod.POST, "/auth/login", Map.of("email", email, "password", "wrong password"), null, null),
                HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS");
    }

    @Test
    void blocksRepeatedWrongPasswords() {
        var email = newEmail();
        register(email);
        for (int i = 0; i < 5; i++) {
            call(HttpMethod.POST, "/auth/login", Map.of("email", email, "password", "wrong password"), null, null);
        }

        assertProblem(call(HttpMethod.POST, "/auth/login", Map.of("email", email, "password", PASSWORD), null, null),
                HttpStatus.TOO_MANY_REQUESTS, "TOO_MANY_ATTEMPTS");
    }

    @Test
    void reusingARefreshTokenEndsTheSession() {
        var first = register(newEmail());
        var second = loginOf(call(HttpMethod.POST, "/auth/refresh", null, null, first.cookie()));

        assertProblem(call(HttpMethod.POST, "/auth/refresh", null, null, first.cookie()), HttpStatus.UNAUTHORIZED, "SESSION_EXPIRED");
        assertProblem(call(HttpMethod.POST, "/auth/refresh", null, null, second.cookie()), HttpStatus.UNAUTHORIZED, "SESSION_EXPIRED");
    }

    @Test
    void simultaneousRefreshesSucceedOnlyOnce() throws Exception {
        var login = register(newEmail());
        try (var pool = Executors.newFixedThreadPool(6)) {
            var results = pool.invokeAll(IntStream.range(0, 6)
                    .mapToObj(i -> (Callable<Integer>) () ->
                            call(HttpMethod.POST, "/auth/refresh", null, null, login.cookie()).getStatusCode().value())
                    .toList());
            int successes = 0;
            for (var result : results) {
                successes += result.get() == 200 ? 1 : 0;
            }
            assertThat(successes).isEqualTo(1);
        }
    }

    @Test
    void logoutRevokesTheRefreshToken() {
        var login = register(newEmail());
        assertThat(call(HttpMethod.POST, "/auth/logout", null, null, login.cookie()).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        assertProblem(call(HttpMethod.POST, "/auth/refresh", null, null, login.cookie()), HttpStatus.UNAUTHORIZED, "SESSION_EXPIRED");
    }

    @Test
    void otherWebsitesCannotUseTheCookie() {
        var login = register(newEmail());
        var headers = new HttpHeaders();
        headers.setOrigin("https://evil.example");
        headers.add(HttpHeaders.COOKIE, login.cookie());

        assertProblem(send(HttpMethod.POST, "/api/v1/auth/refresh", null, headers, JsonNode.class),
                HttpStatus.FORBIDDEN, "ORIGIN_NOT_ALLOWED");
    }

    @Test
    void privateEndpointsNeedAValidToken() {
        assertProblem(call(HttpMethod.GET, "/salon/services", null, null, null), HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED");
        assertProblem(call(HttpMethod.GET, "/salon/services", null, "not.a.token", null), HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED");
        var token = register(newEmail()).token();
        var tampered = token.substring(0, token.lastIndexOf('.') + 1) + "A".repeat(43);
        assertProblem(call(HttpMethod.GET, "/salon/services", null, tampered, null), HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED");
    }

    @Test
    void suspendingAUserAppliesAtOnce() throws Exception {
        var email = newEmail();
        var login = register(email);
        asDatabaseOwner("update users set status = 'SUSPENDED' where email = '" + email + "'");

        assertProblem(call(HttpMethod.POST, "/tenants", Map.of("name", "Late"), login.token(), null), HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED");
        assertProblem(call(HttpMethod.POST, "/auth/refresh", null, null, login.cookie()), HttpStatus.UNAUTHORIZED, "SESSION_EXPIRED");
    }
}
