package com.ipiloni.transactionledgerapp.security;

import com.ipiloni.transactionledgerapp.config.AppProperties;
import com.ipiloni.transactionledgerapp.config.SecurityConfigTestAccess;
import com.ipiloni.transactionledgerapp.exception.ApiException;
import com.ipiloni.transactionledgerapp.exception.ErrorCode;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;

import javax.crypto.SecretKey;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Token issuance and validation with the production encoder/decoder configuration. */
class JwtServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-01T09:00:00Z");
    private static final AppProperties PROPERTIES = new AppProperties(
            new AppProperties.Jwt("unit-test-secret-key-with-at-least-32-bytes!!", "ledger-test", Duration.ofMinutes(60)),
            new AppProperties.Cors(List.of("http://localhost:5173")),
            new AppProperties.RateLimit(10, 100),
            new AppProperties.Request(16384));

    private final SecretKey key = SecurityConfigTestAccess.signingKey(PROPERTIES);
    private final JwtService issuer = new JwtService(SecurityConfigTestAccess.encoder(key), PROPERTIES,
            Clock.fixed(NOW, ZoneOffset.UTC));

    private JwtDecoder decoderAt(Instant instant) {
        return SecurityConfigTestAccess.decoder(key, PROPERTIES, Clock.fixed(instant, ZoneOffset.UTC));
    }

    @Test
    void issuedTokenCarriesTheUserIdAndExpiry() {
        UUID userId = UUID.randomUUID();
        JwtService.IssuedToken token = issuer.issue(userId);

        Jwt jwt = decoderAt(NOW).decode(token.value());

        assertThat(token.expiresInSeconds()).isEqualTo(3600);
        assertThat(jwt.getSubject()).isEqualTo(userId.toString());
        assertThat(jwt.getClaimAsString("iss")).isEqualTo("ledger-test");
        assertThat(jwt.getExpiresAt()).isEqualTo(NOW.plus(Duration.ofMinutes(60)));
        assertThat(jwt.getId()).isNotBlank();
        assertThat(jwt.getClaims()).doesNotContainKeys("email", "password");
        assertThat(JwtService.ownerId(jwt)).isEqualTo(userId);
    }

    @Test
    void tokenIsRejectedAfterExpiryPlusClockSkew() {
        String token = issuer.issue(UUID.randomUUID()).value();
        assertThat(decoderAt(NOW.plus(Duration.ofMinutes(60)).plusSeconds(29)).decode(token)).isNotNull();
        assertThatThrownBy(() -> decoderAt(NOW.plus(Duration.ofMinutes(61))).decode(token))
                .isInstanceOf(JwtException.class);
    }

    @Test
    void tokenFromAnotherSecretIsRejected() {
        AppProperties other = new AppProperties(
                new AppProperties.Jwt("a-completely-different-secret-of-32-bytes", "ledger-test", Duration.ofMinutes(5)),
                PROPERTIES.cors(), PROPERTIES.rateLimit(), PROPERTIES.request());
        String foreign = new JwtService(SecurityConfigTestAccess.encoder(SecurityConfigTestAccess.signingKey(other)),
                other, Clock.fixed(NOW, ZoneOffset.UTC)).issue(UUID.randomUUID()).value();

        assertThatThrownBy(() -> decoderAt(NOW).decode(foreign)).isInstanceOf(JwtException.class);
    }

    @Test
    void tokenFromAnotherIssuerIsRejected() {
        AppProperties otherIssuer = new AppProperties(
                new AppProperties.Jwt(PROPERTIES.jwt().secret(), "someone-else", Duration.ofMinutes(5)),
                PROPERTIES.cors(), PROPERTIES.rateLimit(), PROPERTIES.request());
        String token = new JwtService(SecurityConfigTestAccess.encoder(key), otherIssuer,
                Clock.fixed(NOW, ZoneOffset.UTC)).issue(UUID.randomUUID()).value();

        assertThatThrownBy(() -> decoderAt(NOW).decode(token)).isInstanceOf(JwtException.class);
    }

    @Test
    void tamperedSignatureIsRejected() {
        String token = issuer.issue(UUID.randomUUID()).value();
        String tampered = token.substring(0, token.length() - 2) + (token.endsWith("A") ? "BB" : "AA");

        assertThatThrownBy(() -> decoderAt(NOW).decode(tampered)).isInstanceOf(JwtException.class);
    }

    @Test
    void shortSecretsAreRefusedAtStartup() {
        AppProperties weak = new AppProperties(new AppProperties.Jwt("too-short", "x", Duration.ofMinutes(5)),
                PROPERTIES.cors(), PROPERTIES.rateLimit(), PROPERTIES.request());
        assertThatThrownBy(() -> SecurityConfigTestAccess.signingKey(weak))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("at least 32 bytes")
                .hasMessageNotContaining("too-short");
    }

    @Test
    void ownerIdOfAnInvalidSubjectIsUnauthorized() {
        Jwt jwt = Jwt.withTokenValue("t").header("alg", "HS256").subject("not-a-uuid").build();
        assertThatThrownBy(() -> JwtService.ownerId(jwt))
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.UNAUTHORIZED));
        Jwt noSubject = Jwt.withTokenValue("t").header("alg", "HS256").claim("x", "y").build();
        assertThatThrownBy(() -> JwtService.ownerId(noSubject)).isInstanceOf(ApiException.class);
    }

    @Test
    void secretIsNeverPrinted() {
        assertThat(PROPERTIES.jwt().toString()).doesNotContain(PROPERTIES.jwt().secret()).contains("***");
    }
}
