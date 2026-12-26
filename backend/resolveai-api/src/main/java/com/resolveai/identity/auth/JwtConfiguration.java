package com.resolveai.identity.auth;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.time.Duration;
import java.util.Arrays;
import java.util.Base64;

@Configuration(proxyBeanMethods = false)
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
class JwtConfiguration {
    @Bean
    SecretKey signingKey(Environment environment) {
        String encoded = environment.getProperty("JWT_SECRET_BASE64", "");
        byte[] bytes;
        try {
            bytes = Base64.getDecoder().decode(encoded);
        } catch (IllegalArgumentException invalid) {
            throw invalidKey();
        }
        try {
            if (bytes.length < 32 || !Base64.getEncoder().encodeToString(bytes).equals(encoded)) {
                throw invalidKey();
            }
            // Reject obvious placeholder keys. Randomness must come from the operator's CSPRNG.
            for (byte value : bytes) {
                if (value != bytes[0]) {
                    return new SecretKeySpec(bytes, "HmacSHA256");
                }
            }
            throw invalidKey();
        } finally {
            Arrays.fill(bytes, (byte) 0);
        }
    }

    private static IllegalStateException invalidKey() {
        return new IllegalStateException("JWT_SECRET_BASE64 must encode at least 32 random bytes in standard Base64");
    }

    @Bean
    JwtEncoder jwtEncoder(SecretKey key) {
        return NimbusJwtEncoder.withSecretKey(key).algorithm(MacAlgorithm.HS256).build();
    }

    @Bean
    AccessTokens accessTokens(JwtEncoder encoder,
            @Value("${resolveai.security.jwt.issuer}") String issuer,
            @Value("${resolveai.security.jwt.audience}") String audience,
            @Value("${resolveai.security.jwt.ttl}") Duration ttl) {
        return new AccessTokens(encoder, issuer, audience, ttl);
    }

    @Bean
    JwtDecoder jwtDecoder(SecretKey key, AccessTokens tokens) {
        var decoder = NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build();
        var time = new JwtTimestampValidator(Duration.ZERO);
        time.setAllowEmptyExpiryClaim(false);
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(time,
                new JwtIssuerValidator(tokens.issuer()), new JwtAudienceValidator(tokens.audience()),
                new JwtClaimValidator<String>("sub", JwtConfiguration::validSubject)));
        return decoder;
    }

    private static boolean validSubject(String value) {
        if (value == null || !value.matches("[1-9][0-9]{0,18}")) {
            return false;
        }
        try {
            return Long.parseLong(value) > 0;
        } catch (NumberFormatException overflow) {
            return false;
        }
    }
}
