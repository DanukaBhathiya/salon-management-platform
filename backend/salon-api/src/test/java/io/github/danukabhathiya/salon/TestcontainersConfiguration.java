package io.github.danukabhathiya.salon;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Connects the API as the restricted role, as in production, so Row-Level Security is really tested. */
@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfiguration {

    /** Keep the major version in step with docker-compose.yml. */
    @Bean
    PostgreSQLContainer postgres() {
        return new PostgreSQLContainer("postgres:17-alpine").withInitScript("create-app-role.sql");
    }

    @Bean
    DynamicPropertyRegistrar testProperties(PostgreSQLContainer postgres) {
        return registry -> {
            registry.add("spring.datasource.url", postgres::getJdbcUrl);
            registry.add("spring.datasource.username", () -> "salon_app");
            registry.add("spring.datasource.password", () -> "test");
            registry.add("spring.flyway.user", postgres::getUsername);
            registry.add("spring.flyway.password", postgres::getPassword);
            registry.add("app.auth.jwt-secret", () -> "test-only-secret-that-is-long-enough");
            registry.add("app.auth.registrations-per-address", () -> 1000);
            registry.add("app.auth.allowed-origins", () -> "http://localhost:5173");
        };
    }
}
