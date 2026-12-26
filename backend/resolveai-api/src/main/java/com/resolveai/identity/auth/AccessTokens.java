package com.resolveai.identity.auth;

import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

record AccessTokens(JwtEncoder encoder, String issuer, String audience, Duration ttl) {
    AccessTokens {
        if (issuer.isBlank() || audience.isBlank() || ttl.toSeconds() < 1 || ttl.getNano() != 0) {
            throw new IllegalArgumentException("JWT settings require issuer, audience and a positive whole-second lifetime");
        }
    }

    String issue(long userId) {
        var now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        var claims = JwtClaimsSet.builder().issuer(issuer).audience(List.of(audience))
                .subject(Long.toString(userId)).issuedAt(now).expiresAt(now.plus(ttl))
                .id(UUID.randomUUID().toString()).build();
        return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();
    }
}
