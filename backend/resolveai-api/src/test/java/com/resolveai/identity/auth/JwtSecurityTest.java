package com.resolveai.identity.auth;

import com.resolveai.TestJwtKey;
import com.resolveai.identity.service.CredentialService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;

import javax.crypto.spec.SecretKeySpec;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.*;

class JwtSecurityTest {
    private final JwtConfiguration config = new JwtConfiguration();
    private final byte[] bytes = randomBytes();
    private final SecretKeySpec key = new SecretKeySpec(bytes, "HmacSHA256");
    private final AccessTokens tokens = new AccessTokens(config.jwtEncoder(key), "https://issuer.example",
            "resolveai-api", Duration.ofMinutes(30));
    private final JwtDecoder decoder = config.jwtDecoder(key, tokens);

    private static byte[] randomBytes() {
        byte[] bytes = new byte[64];
        new SecureRandom().nextBytes(bytes);
        return bytes;
    }

    @Test
    void webStartupFailsWithoutUsableKey() {
        new WebApplicationContextRunner().withUserConfiguration(JwtConfiguration.class)
                .withPropertyValues("JWT_SECRET_BASE64=")
                .run(ctx -> assertThat(ctx.getStartupFailure()).hasRootCauseMessage(
                        "JWT_SECRET_BASE64 must encode at least 32 random bytes in standard Base64"));
        assertThatIllegalStateException().isThrownBy(() -> config.signingKey(new MockEnvironment()));
    }

    @Test
    void rejectsMalformedShortAndPlaceholderKeys() {
        for (String invalid : List.of("!", TestJwtKey.generate().substring(0, 32),
                java.util.Base64.getEncoder().encodeToString(new byte[32]))) {
            assertThatIllegalStateException().isThrownBy(() ->
                    config.signingKey(new MockEnvironment().withProperty("JWT_SECRET_BASE64", invalid)))
                    .withMessageNotContaining(invalid);
        }
    }

    @Test
    void nonWebProvisioningRequiresNoJwtConfiguration() {
        new ApplicationContextRunner().withPropertyValues("spring.profiles.active=demo-provision", "JWT_SECRET_BASE64=")
                .withUserConfiguration(ApiSecurity.class, JwtConfiguration.class, AuthController.class, CredentialService.class)
                .run(ctx -> assertThat(ctx).hasNotFailed().doesNotHaveBean(JwtDecoder.class)
                        .doesNotHaveBean(AuthController.class).doesNotHaveBean(CredentialService.class));
    }

    @ParameterizedTest
    @ValueSource(strings = {"expired", "missing-exp", "issuer", "audience", "missing-aud", "missing-iss",
            "missing-sub", "zero", "overflow", "nonnumeric", "future", "algorithm"})
    void rejectsInvalidSignedTokens(String variant) {
        var now = Instant.now();
        var claims = JwtClaimsSet.builder().issuedAt(now.minusSeconds(120));
        if (!variant.equals("missing-iss")) {
            claims.issuer(variant.equals("issuer") ? "https://other.example" : tokens.issuer());
        }
        if (!variant.equals("missing-aud")) {
            claims.audience(List.of(variant.equals("audience") ? "other" : tokens.audience()));
        }
        if (!variant.equals("missing-sub")) {
            claims.subject(switch (variant) {
                case "zero" -> "0";
                case "overflow" -> "9223372036854775808";
                case "nonnumeric" -> "alex";
                default -> "41";
            });
        }
        if (!variant.equals("missing-exp")) {
            claims.expiresAt(now.plusSeconds(variant.equals("expired") ? -5 : 1800));
        }
        if (variant.equals("future")) {
            claims.notBefore(now.plusSeconds(300));
        }
        boolean other = variant.equals("algorithm");
        MacAlgorithm alg = other ? MacAlgorithm.HS512 : MacAlgorithm.HS256;
        JwtEncoder signer = other ? NimbusJwtEncoder.withSecretKey(new SecretKeySpec(bytes, "HmacSHA512"))
                .algorithm(alg).build() : tokens.encoder();
        String token = signer.encode(JwtEncoderParameters.from(JwsHeader.with(alg).build(), claims.build())).getTokenValue();
        assertThatThrownBy(() -> decoder.decode(token)).isInstanceOf(JwtException.class);
    }

    @Test
    void rejectsSignatureTamperingAndDifferentKeys() {
        String token = tokens.issue(41);
        int pos = token.lastIndexOf('.') + 1;
        String changed = token.substring(0, pos) + (token.charAt(pos) == 'a' ? 'b' : 'a') + token.substring(pos + 1);
        assertThatThrownBy(() -> decoder.decode(changed)).isInstanceOf(JwtException.class);
        var other = config.jwtDecoder(new SecretKeySpec(randomBytes(), "HmacSHA256"), tokens);
        assertThatThrownBy(() -> other.decode(token)).isInstanceOf(JwtException.class);
    }
}
