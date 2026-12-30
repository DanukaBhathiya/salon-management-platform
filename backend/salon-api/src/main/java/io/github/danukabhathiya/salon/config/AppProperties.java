package io.github.danukabhathiya.salon.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("app")
public record AppProperties(@NotNull @Pattern(regexp = "[A-Z]{3}") String defaultCurrency, @NotNull @Valid Auth auth) {

    public record Auth(
            @NotBlank @Size(min = 32) String jwtSecret,
            @NotNull Duration accessTokenTtl,
            @NotNull Duration refreshTokenTtl,
            boolean secureCookie,
            @Positive int registrationsPerAddress,
            @NotEmpty List<String> allowedOrigins) {}
}
