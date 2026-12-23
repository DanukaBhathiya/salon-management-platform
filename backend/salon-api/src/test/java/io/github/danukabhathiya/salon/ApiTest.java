package io.github.danukabhathiya.salon;

import static org.assertj.core.api.Assertions.assertThat;

import tools.jackson.databind.JsonNode;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.RestClient;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Drives the running API over HTTP against a real PostgreSQL. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
abstract class ApiTest {

    static final String PASSWORD = "correct horse battery";

    record Login(String token, String cookie, JsonNode body) {}

    /** A signed-in owner of a new salon. */
    record Owner(String email, String userId, String tenantId, Login login) {}

    @LocalServerPort
    int port;

    @Autowired
    PostgreSQLContainer postgres;

    /** Returns error responses instead of throwing, so tests can check them. */
    <T> ResponseEntity<T> send(HttpMethod method, String path, Object body, HttpHeaders headers, Class<T> type) {
        var request = RestClient.builder()
                .baseUrl("http://localhost:" + port)
                .defaultStatusHandler(status -> true, (sent, received) -> {})
                .build()
                .method(method).uri(path).headers(h -> h.addAll(headers));
        if (body != null) {
            request.body(body);
        }
        return request.retrieve().toEntity(type);
    }

    ResponseEntity<String> get(String path) {
        return send(HttpMethod.GET, path, null, new HttpHeaders(), String.class);
    }

    ResponseEntity<JsonNode> call(HttpMethod method, String path, Object body, String token, String cookie) {
        var headers = new HttpHeaders();
        if (token != null) {
            headers.setBearerAuth(token);
        }
        if (cookie != null) {
            headers.add(HttpHeaders.COOKIE, cookie);
        }
        return send(method, "/api/v1" + path, body, headers, JsonNode.class);
    }

    Login loginOf(ResponseEntity<JsonNode> response) {
        assertThat(response.getStatusCode().is2xxSuccessful()).as("%s", response.getBody()).isTrue();
        var cookie = response.getHeaders().getFirst(HttpHeaders.SET_COOKIE).split(";")[0];
        return new Login(response.getBody().get("accessToken").asString(), cookie, response.getBody());
    }

    static String newEmail() {
        return "user-" + UUID.randomUUID() + "@example.com";
    }

    Login register(String email) {
        return loginOf(call(HttpMethod.POST, "/auth/register",
                Map.of("fullName", "Test User", "email", email, "password", PASSWORD), null, null));
    }

    Owner newOwner(String salonName) {
        var email = newEmail();
        var login = register(email);
        var tenant = call(HttpMethod.POST, "/tenants", Map.of("name", salonName), login.token(), null);
        assertThat(tenant.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        var tenantId = tenant.getBody().get("id").asString();
        var switched = loginOf(call(HttpMethod.POST, "/auth/switch-tenant", Map.of("tenantId", tenantId), login.token(), login.cookie()));
        return new Owner(email, login.body().at("/user/id").asString(), tenantId, switched);
    }

    static Map<String, Object> service(String name) {
        return Map.of("name", name, "durationMinutes", 30, "price", "1500.00", "active", true);
    }

    String createService(Owner owner, String name) {
        var response = call(HttpMethod.POST, "/salon/services", service(name), owner.login().token(), null);
        assertThat(response.getStatusCode()).as("%s", response.getBody()).isEqualTo(HttpStatus.CREATED);
        return response.getBody().get("id").asString();
    }

    static void assertProblem(ResponseEntity<JsonNode> response, HttpStatus status, String code) {
        assertThat(response.getStatusCode()).as("%s", response.getBody()).isEqualTo(status);
        assertThat(response.getBody().get("code").asString()).isEqualTo(code);
    }

    /** Runs SQL as the database owner, bypassing Row-Level Security. */
    void asDatabaseOwner(String sql) throws SQLException {
        try (var connection = DriverManager.getConnection(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
                var statement = connection.createStatement()) {
            statement.execute(sql);
        }
    }
}
