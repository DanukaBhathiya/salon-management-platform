package io.github.danukabhathiya.salon.security;

import io.github.danukabhathiya.salon.config.AppProperties;
import io.github.danukabhathiya.salon.tenant.TenantContextFilter;
import java.time.Instant;
import java.util.UUID;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Component;

@Component
public class AccessTokens {

    static final String ISSUER = "salon-api";

    private final JwtEncoder encoder;
    private final AppProperties properties;

    AccessTokens(JwtEncoder encoder, AppProperties properties) {
        this.encoder = encoder;
        this.properties = properties;
    }

    public String issue(UUID userId, UUID tenantId) {
        var now = Instant.now();
        var claims = JwtClaimsSet.builder()
                .issuer(ISSUER)
                .subject(userId.toString())
                .issuedAt(now)
                .expiresAt(now.plus(properties.auth().accessTokenTtl()));
        if (tenantId != null) {
            claims.claim(TenantContextFilter.TENANT_CLAIM, tenantId.toString());
        }
        return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims.build()))
                .getTokenValue();
    }
}
