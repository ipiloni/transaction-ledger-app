package com.ipiloni.transactionledgerapp.config;

import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;

import javax.crypto.SecretKey;
import java.time.Clock;

/** Exposes SecurityConfig's package-private bean factories so unit tests use the production setup. */
public final class SecurityConfigTestAccess {

    private static final SecurityConfig CONFIG = new SecurityConfig();

    private SecurityConfigTestAccess() {
    }

    public static SecretKey signingKey(AppProperties properties) {
        return CONFIG.jwtSigningKey(properties);
    }

    public static JwtEncoder encoder(SecretKey key) {
        return CONFIG.jwtEncoder(key);
    }

    public static JwtDecoder decoder(SecretKey key, AppProperties properties, Clock clock) {
        return CONFIG.jwtDecoder(key, properties, clock);
    }
}
