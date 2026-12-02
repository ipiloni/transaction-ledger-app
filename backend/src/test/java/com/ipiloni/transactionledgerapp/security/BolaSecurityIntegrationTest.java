package com.ipiloni.transactionledgerapp.security;

import com.ipiloni.transactionledgerapp.support.AbstractIntegrationTest;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimNames;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Broken Object Level Authorization and token validation, end to end through the real filter chain. */
class BolaSecurityIntegrationTest extends AbstractIntegrationTest {

    private static final String ISSUER = "transaction-ledger-app-test";

    @Autowired
    private JwtEncoder jwtEncoder;

    private TestUser alice;
    private TestUser bob;
    private UUID aliceTransaction;
    private UUID bobTransaction;

    @BeforeEach
    void setUpUsersWithIndependentTransactions() throws Exception {
        alice = registerAndLogin("alice@example.com");
        bob = registerAndLogin("bob@example.com");
        aliceTransaction = insertTransaction(alice.id(), "10", Instant.parse("2026-01-10T00:00:00Z"));
        bobTransaction = insertTransaction(bob.id(), "20", Instant.parse("2026-01-10T00:00:00Z"));
    }

    // ------------------------------------------------------------------ BOLA

    @Test
    void aliceSeesOnlyHerTransactions() throws Exception {
        listTransactions(alice, "")
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(aliceTransaction.toString()));
    }

    @Test
    void bobSeesOnlyHisTransactions() throws Exception {
        listTransactions(bob, "")
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(bobTransaction.toString()));
    }

    @Test
    void foreignTransactionIdsLookExactlyLikeMissingOnes() throws Exception {
        mockMvc.perform(get("/api/v1/transactions/" + bobTransaction).header("Authorization", alice.bearer()))
                .andExpect(errorBody("TRANSACTION_NOT_FOUND", 404));
        mockMvc.perform(get("/api/v1/transactions/" + aliceTransaction).header("Authorization", bob.bearer()))
                .andExpect(errorBody("TRANSACTION_NOT_FOUND", 404));
        mockMvc.perform(get("/api/v1/transactions/" + bobTransaction).header("Authorization", bob.bearer()))
                .andExpect(status().isOk());
    }

    @Test
    void ownershipQueryParametersAreIgnored() throws Exception {
        listTransactions(alice, "?userId=" + bob.id() + "&user_id=" + bob.id() + "&owner=" + bob.id())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(aliceTransaction.toString()));
    }

    @ParameterizedTest(name = "smuggled field {0}")
    @ValueSource(strings = {"userId", "user", "ownerId", "user_id", "id", "createdAt"})
    void ownershipCannotBeSetThroughTheBody(String field) throws Exception {
        String body = "{\"" + field + "\":\"" + bob.id() + "\",\"direction\":\"DEBIT\",\"amount\":1,"
                + "\"currency\":\"EUR\",\"description\":\"x\",\"counterpartyIban\":\"" + VALID_IBAN + "\"}";
        createTransaction(alice, body).andExpect(errorBody("MALFORMED_REQUEST", 400));
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM transactions WHERE user_id = ?", Long.class,
                bob.id())).isEqualTo(1);
    }

    @Test
    void createdTransactionsAlwaysBelongToTheCaller() throws Exception {
        String id = json(createTransaction(alice, transactionJson("5", "EUR")).andExpect(status().isCreated()))
                .get("id").asString();
        assertThat(jdbcTemplate.queryForObject("SELECT user_id FROM transactions WHERE id = ?::uuid", UUID.class, id))
                .isEqualTo(alice.id());
        listTransactions(bob, "").andExpect(jsonPath("$.totalElements").value(1));
    }

    @Test
    void idempotencyKeysAreIsolatedPerUser() throws Exception {
        String aliceId = json(mockMvc.perform(post("/api/v1/transactions").header("Authorization", alice.bearer())
                        .header("Idempotency-Key", "shared-key-123").contentType(MediaType.APPLICATION_JSON)
                        .content(transactionJson("1", "EUR"))).andExpect(status().isCreated())).get("id").asString();
        // Bob using the same key must neither see Alice's transaction nor be blocked by it.
        mockMvc.perform(post("/api/v1/transactions").header("Authorization", bob.bearer())
                        .header("Idempotency-Key", "shared-key-123").contentType(MediaType.APPLICATION_JSON)
                        .content(transactionJson("1", "EUR")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(not(aliceId)));
    }

    @Test
    void interleavedRequestsNeverLeakAuthenticationContext() throws Exception {
        for (int i = 0; i < 5; i++) {
            listTransactions(alice, "").andExpect(jsonPath("$.content[0].id").value(aliceTransaction.toString()));
            listTransactions(bob, "").andExpect(jsonPath("$.content[0].id").value(bobTransaction.toString()));
            mockMvc.perform(get("/api/v1/transactions")).andExpect(errorBody("UNAUTHORIZED", 401));
        }
    }

    // --------------------------------------------------------- authentication

    @Test
    void protectedEndpointsRequireAToken() throws Exception {
        mockMvc.perform(get("/api/v1/transactions"))
                .andExpect(errorBody("UNAUTHORIZED", 401))
                .andExpect(header().string("WWW-Authenticate", containsString("Bearer")));
        mockMvc.perform(get("/api/v1/transactions/" + aliceTransaction)).andExpect(errorBody("UNAUTHORIZED", 401));
        mockMvc.perform(get("/api/v1/users/me")).andExpect(errorBody("UNAUTHORIZED", 401));
        mockMvc.perform(post("/api/v1/transactions").contentType(MediaType.APPLICATION_JSON)
                .content(transactionJson("1", "EUR"))).andExpect(errorBody("UNAUTHORIZED", 401));
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM transactions", Long.class)).isEqualTo(2);
    }

    @ParameterizedTest(name = "Authorization: {0}")
    @ValueSource(strings = {"Bearer", "Bearer ", "Bearer not-a-jwt", "Bearer a.b.c", "Basic YWxpY2U6c2VjcmV0",
            "Bearer eyJhbGciOiJIUzI1NiJ9.e30.", "Token abc"})
    void malformedTokensAreRejected(String authorization) throws Exception {
        mockMvc.perform(get("/api/v1/transactions").header("Authorization", authorization))
                .andExpect(errorBody("UNAUTHORIZED", 401));
    }

    @Test
    void expiredTokenIsRejected() throws Exception {
        String token = sign(claims -> claims.issuedAt(Instant.now().minusSeconds(7200))
                .expiresAt(Instant.now().minusSeconds(3600)));
        expectUnauthorized(token);
    }

    @Test
    void tokenSignedWithAnotherKeyIsRejected() throws Exception {
        NimbusJwtEncoder attackerEncoder = new NimbusJwtEncoder(new ImmutableSecret<>(new SecretKeySpec(
                "attacker-controlled-secret-key-0123456789".getBytes(StandardCharsets.UTF_8), "HmacSHA256")));
        JwtClaimsSet claims = validClaims(alice.id()).build();
        String token = attackerEncoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(),
                claims)).getTokenValue();
        expectUnauthorized(token);
    }

    @Test
    void tamperedSubjectIsRejected() throws Exception {
        String[] parts = alice.token().split("\\.");
        String payload = new String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8)
                .replace(alice.id().toString(), bob.id().toString());
        String tampered = parts[0] + "." + base64Url(payload) + "." + parts[2];
        expectUnauthorized(tampered);
    }

    @Test
    void unsignedAlgNoneTokenIsRejected() throws Exception {
        String header = base64Url("{\"alg\":\"none\",\"typ\":\"JWT\"}");
        String payload = base64Url("{\"sub\":\"" + alice.id() + "\",\"iss\":\"" + ISSUER + "\",\"exp\":"
                + Instant.now().plusSeconds(600).getEpochSecond() + "}");
        expectUnauthorized(header + "." + payload + ".");
    }

    @Test
    void tokenFromAnotherIssuerIsRejected() throws Exception {
        expectUnauthorized(sign(claims -> claims.issuer("someone-else")));
    }

    @Test
    void tokenWithoutUuidSubjectIsRejected() throws Exception {
        expectUnauthorized(sign(claims -> claims.subject("alice@example.com")));
        expectUnauthorized(sign(claims -> claims.subject("' OR '1'='1")));
    }

    @Test
    void tokenWithoutSubjectOrExpiryIsRejected() throws Exception {
        expectUnauthorized(sign(claims -> claims.claims(map -> map.remove(JwtClaimNames.SUB))));
        expectUnauthorized(sign(claims -> claims.claims(map -> map.remove(JwtClaimNames.EXP))));
    }

    @Test
    void validTokenForADeletedUserCannotReadTheProfile() throws Exception {
        String ghostToken = sign(claims -> claims.subject(UUID.randomUUID().toString()));
        mockMvc.perform(get("/api/v1/users/me").header("Authorization", "Bearer " + ghostToken))
                .andExpect(errorBody("UNAUTHORIZED", 401));
        mockMvc.perform(get("/api/v1/transactions").header("Authorization", "Bearer " + ghostToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    void correctlySignedTokenIsAcceptedAsControl() throws Exception {
        listTransactions(new TestUser(alice.id(), alice.email(), sign(claims -> { })), "")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(aliceTransaction.toString()));
    }

    private void expectUnauthorized(String token) throws Exception {
        mockMvc.perform(get("/api/v1/transactions").header("Authorization", "Bearer " + token))
                .andExpect(errorBody("UNAUTHORIZED", 401));
    }

    private JwtClaimsSet.Builder validClaims(UUID subject) {
        Instant now = Instant.now();
        return JwtClaimsSet.builder().issuer(ISSUER).subject(subject.toString()).issuedAt(now)
                .expiresAt(now.plusSeconds(600));
    }

    private String sign(Consumer<JwtClaimsSet.Builder> customizer) {
        JwtClaimsSet.Builder claims = validClaims(alice.id());
        customizer.accept(claims);
        return jwtEncoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims.build()))
                .getTokenValue();
    }

    private static String base64Url(String value) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(value.getBytes(StandardCharsets.UTF_8));
    }
}
