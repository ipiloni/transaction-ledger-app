package com.ipiloni.transactionledgerapp.config;

import com.ipiloni.transactionledgerapp.controller.TransactionApi;
import com.ipiloni.transactionledgerapp.security.CookieOrHeaderBearerTokenResolver;
import com.ipiloni.transactionledgerapp.security.CsrfProtection;
import com.ipiloni.transactionledgerapp.security.ErrorResponseAuthenticationHandlers;
import com.ipiloni.transactionledgerapp.web.ErrorResponseWriter;
import com.ipiloni.transactionledgerapp.web.ClientRateLimiter;
import com.ipiloni.transactionledgerapp.web.ErrorResponseCorsProcessor;
import com.ipiloni.transactionledgerapp.web.RequestIdFilter;
import com.ipiloni.transactionledgerapp.web.UserRateLimitFilter;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimNames;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.header.HeaderWriterFilter;
import org.springframework.security.web.header.writers.DelegatingRequestMatcherHeaderWriter;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy;
import org.springframework.security.web.header.writers.StaticHeadersWriter;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import org.springframework.web.filter.CorsFilter;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Stateless JWT security. Only registration, login, API docs and health are public; everything
 * else requires a valid HS256 token issued by this service.
 */
@Configuration
public class SecurityConfig {

    static final int MIN_SECRET_BYTES = 32;
    static final String CSRF_HEADER = "X-XSRF-TOKEN";
    static final String API_CONTENT_SECURITY_POLICY = "default-src 'none'; frame-ancestors 'none'";
    private static final Duration CLOCK_SKEW = Duration.ofSeconds(30);
    private static final Pattern UUID_SHAPE =
            Pattern.compile("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$");

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, ErrorResponseAuthenticationHandlers errorHandlers,
                                            ErrorResponseWriter errorWriter, ClientRateLimiter rateLimiter,
                                            CorsConfigurationSource corsConfigurationSource,
                                            AppProperties properties) throws Exception {
        http
                // CSRF is applied by our own filter (see CsrfProtection for why http.csrf() is not used): only
                // state-changing requests authenticated by the session cookie need a token; Bearer clients
                // cannot be forged cross-site. Double-submit cookie pattern.
                .csrf(AbstractHttpConfigurer::disable)
                .addFilterBefore(CsrfProtection.filter(errorHandlers), BearerTokenAuthenticationFilter.class)
                // CORS is handled by our own CorsFilter (below) so rejections use the uniform error body.
                .cors(AbstractHttpConfigurer::disable)
                .addFilterAfter(corsFilter(corsConfigurationSource, errorWriter), HeaderWriterFilter.class)
                .headers(headers -> headers
                        // Defaults kept: X-Content-Type-Options nosniff, Cache-Control no-store,
                        // X-Frame-Options DENY and HSTS (only sent over HTTPS).
                        .referrerPolicy(referrer -> referrer.policy(ReferrerPolicy.NO_REFERRER))
                        // The JSON API never serves active content; Swagger UI (outside /api) keeps working.
                        .addHeaderWriter(new DelegatingRequestMatcherHeaderWriter(
                                PathPatternRequestMatcher.withDefaults().matcher("/api/**"),
                                new StaticHeadersWriter("Content-Security-Policy", API_CONTENT_SECURITY_POLICY))))
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .requestCache(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.POST,
                                "/api/v1/auth/register", "/api/v1/auth/login", "/api/v1/auth/logout").permitAll()
                        .requestMatchers("/v3/api-docs", "/v3/api-docs/**", "/v3/api-docs.yaml", "/swagger-ui.html", "/swagger-ui/**").permitAll()
                        .requestMatchers("/actuator/health", "/actuator/health/**").permitAll()
                        .requestMatchers("/error").permitAll()
                        .anyRequest().authenticated())
                .oauth2ResourceServer(oauth2 -> oauth2
                        .bearerTokenResolver(new CookieOrHeaderBearerTokenResolver())
                        .jwt(jwt -> { })
                        .authenticationEntryPoint(errorHandlers)
                        .accessDeniedHandler(errorHandlers))
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint(errorHandlers)
                        .accessDeniedHandler(errorHandlers))
                .addFilterAfter(new UserRateLimitFilter(errorWriter, rateLimiter, properties),
                        BearerTokenAuthenticationFilter.class);
        return http.build();
    }

    @Bean
    SecretKey jwtSigningKey(AppProperties properties) {
        byte[] secret = properties.jwt().secret().getBytes(StandardCharsets.UTF_8);
        if (secret.length < MIN_SECRET_BYTES) {
            throw new IllegalStateException("app.jwt.secret (JWT_SECRET) must be at least "
                    + MIN_SECRET_BYTES + " bytes for HS256");
        }
        return new SecretKeySpec(secret, "HmacSHA256");
    }

    @Bean
    JwtEncoder jwtEncoder(SecretKey jwtSigningKey) {
        return new NimbusJwtEncoder(new ImmutableSecret<>(jwtSigningKey));
    }

    /**
     * Accepts only HS256 tokens signed with our key (unsigned "alg: none" tokens and other algorithms
     * are rejected), not expired, issued by us and whose subject is a user id.
     */
    @Bean
    JwtDecoder jwtDecoder(SecretKey jwtSigningKey, AppProperties properties, Clock clock) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withSecretKey(jwtSigningKey)
                .macAlgorithm(MacAlgorithm.HS256)
                .build();
        JwtTimestampValidator timestamps = new JwtTimestampValidator(CLOCK_SKEW);
        timestamps.setClock(clock);
        OAuth2TokenValidator<Jwt> validator = new DelegatingOAuth2TokenValidator<>(
                timestamps,
                new JwtIssuerValidator(properties.jwt().issuer()),
                new JwtClaimValidator<String>(JwtClaimNames.SUB, subject -> subject != null && UUID_SHAPE.matcher(subject).matches()),
                new JwtClaimValidator<Object>(JwtClaimNames.EXP, expiry -> expiry != null));
        decoder.setJwtValidator(validator);
        return decoder;
    }

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    AuthenticationManager authenticationManager(UserDetailsService userDetailsService, PasswordEncoder passwordEncoder) {
        DaoAuthenticationProvider provider = new DaoAuthenticationProvider(userDetailsService);
        provider.setPasswordEncoder(passwordEncoder);
        return new ProviderManager(provider);
    }

    /** Not a bean on purpose: as a bean, Spring Boot would also register it as a servlet filter. */
    private static CorsFilter corsFilter(CorsConfigurationSource source, ErrorResponseWriter errorWriter) {
        CorsFilter filter = new CorsFilter(source);
        filter.setCorsProcessor(new ErrorResponseCorsProcessor(errorWriter));
        return filter;
    }

    @Bean
    CorsConfigurationSource corsConfigurationSource(AppProperties properties) {
        CorsConfiguration cors = new CorsConfiguration();
        cors.setAllowedOrigins(properties.cors().allowedOrigins());
        cors.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE", "OPTIONS"));
        cors.setAllowedHeaders(List.of(HttpHeaders.AUTHORIZATION, HttpHeaders.CONTENT_TYPE,
                TransactionApi.IDEMPOTENCY_KEY_HEADER, RequestIdFilter.HEADER, CSRF_HEADER));
        cors.setExposedHeaders(List.of(HttpHeaders.LOCATION, HttpHeaders.RETRY_AFTER,
                TransactionApi.IDEMPOTENT_REPLAYED_HEADER, RequestIdFilter.HEADER));
        cors.setAllowCredentials(false);
        cors.setMaxAge(Duration.ofHours(1));
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/**", cors);
        return source;
    }
}
