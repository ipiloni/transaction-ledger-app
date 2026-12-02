package com.ipiloni.transactionledgerapp.security;

import com.ipiloni.transactionledgerapp.config.AppProperties;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

/**
 * Issues access tokens and resolves the authenticated owner from a validated token.
 * Validation itself (signature, algorithm, expiry, issuer) is done by Spring Security's
 * resource-server filter using the decoder configured in {@code SecurityConfig}.
 */
@Service
public class JwtService {

    private final JwtEncoder jwtEncoder;
    private final AppProperties.Jwt properties;
    private final Clock clock;

    public JwtService(JwtEncoder jwtEncoder, AppProperties appProperties, Clock clock) {
        this.jwtEncoder = jwtEncoder;
        this.properties = appProperties.jwt();
        this.clock = clock;
    }

    public record IssuedToken(String value, long expiresInSeconds) {
    }

    /** The subject is the user's id: the only identity the API ever trusts. */
    public IssuedToken issue(UUID userId) {
        Instant now = clock.instant();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(properties.issuer())
                .subject(userId.toString())
                .issuedAt(now)
                .expiresAt(now.plus(properties.ttl()))
                .id(UUID.randomUUID().toString())
                .build();
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        String token = jwtEncoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
        return new IssuedToken(token, properties.ttl().toSeconds());
    }

    /** Reads the owner id from a validated token: the decoder only accepts UUID-shaped subjects. */
    public static UUID ownerId(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }
}
