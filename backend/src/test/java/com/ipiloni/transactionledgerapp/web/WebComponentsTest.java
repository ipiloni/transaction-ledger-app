package com.ipiloni.transactionledgerapp.web;

import com.ipiloni.transactionledgerapp.config.AppProperties;
import com.ipiloni.transactionledgerapp.exception.ErrorCode;
import com.ipiloni.transactionledgerapp.support.TestProperties;
import jakarta.servlet.FilterChain;
import jakarta.servlet.RequestDispatcher;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.slf4j.MDC;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

/** Filters and error writing outside the Spring context. */
class WebComponentsTest {

    private final JsonMapper jsonMapper = JsonMapper.builder().build();
    private final ErrorResponseWriter writer = new ErrorResponseWriter(jsonMapper,
            Clock.fixed(Instant.parse("2026-12-01T09:00:00Z"), ZoneOffset.UTC));

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    private static AppProperties properties(int authPerMinute, int ipPerMinute, int userPerMinute, long maxBody,
                                            int maxInFlight) {
        return TestProperties.with(new AppProperties.Jwt("s", "i", Duration.ofMinutes(1)),
                new AppProperties.RateLimit(authPerMinute, ipPerMinute, userPerMinute), new AppProperties.Request(maxBody),
                new AppProperties.Resilience(maxInFlight, TestProperties.RESILIENCE.circuitBreaker(),
                        TestProperties.RESILIENCE.bulkhead()));
    }

    private RequestGuardFilter guard(int authPerMinute, int ipPerMinute, long maxBody) {
        return new RequestGuardFilter(writer, new ClientRateLimiter(),
                properties(authPerMinute, ipPerMinute, 100, maxBody, 64));
    }

    private static MockHttpServletRequest request(String method, String uri, String remoteAddress) {
        MockHttpServletRequest request = new MockHttpServletRequest(method, uri);
        request.setRemoteAddr(remoteAddress);
        return request;
    }

    private JsonNode body(MockHttpServletResponse response) throws Exception {
        return jsonMapper.readTree(response.getContentAsString());
    }

    @Test
    void writerProducesTheUniformBodyAndRetryAfter() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        writer.write(ErrorCode.TOO_MANY_REQUESTS, request("GET", "/api/v1/x", "1.1.1.1"), response, null);

        JsonNode body = body(response);
        assertThat(response.getStatus()).isEqualTo(429);
        assertThat(response.getHeader("Retry-After")).isEqualTo("60");
        assertThat(body.get("code").asString()).isEqualTo("TOO_MANY_REQUESTS");
        assertThat(body.get("statusCode").asInt()).isEqualTo(429);
        assertThat(body.get("timestamp").asString()).isEqualTo("2026-12-01T09:00:00Z");
        assertThat(body.properties()).hasSize(4);
    }

    @Test
    void sanitizeKeepsLogLinesSingleLineAndBounded() {
        assertThat(ErrorResponseWriter.sanitize(null)).isEqualTo("-");
        assertThat(ErrorResponseWriter.sanitize("/a\r\nfake log line")).isEqualTo("/a??fake log line");
        assertThat(ErrorResponseWriter.sanitize("/" + "a".repeat(500))).hasSize(203).endsWith("...");
    }

    @Test
    void oversizedBodiesAreRejectedBeforeTheChain() throws Exception {
        MockHttpServletRequest request = request("POST", "/api/v1/transactions", "1.1.1.1");
        request.setContent(new byte[2048]);
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = mock(FilterChain.class);

        guard(10, 10, 1024).doFilter(request, response, chain);

        assertThat(response.getStatus()).isEqualTo(413);
        assertThat(body(response).get("code").asString()).isEqualTo("PAYLOAD_TOO_LARGE");
        verifyNoInteractions(chain);
    }

    @Test
    void authEndpointsAreLimitedPerClientIp() throws Exception {
        RequestGuardFilter filter = guard(2, 100, 16384);
        for (int i = 0; i < 2; i++) {
            MockHttpServletResponse ok = new MockHttpServletResponse();
            filter.doFilter(request("POST", "/api/v1/auth/login", "10.0.0.1"), ok, new MockFilterChain());
            assertThat(ok.getStatus()).isEqualTo(200);
        }
        MockHttpServletResponse limited = new MockHttpServletResponse();
        filter.doFilter(request("POST", "/api/v1/auth/login", "10.0.0.1"), limited, new MockFilterChain());
        assertThat(limited.getStatus()).isEqualTo(429);
        assertThat(limited.getHeader("Retry-After")).isEqualTo("60");

        MockHttpServletResponse otherClient = new MockHttpServletResponse();
        filter.doFilter(request("POST", "/api/v1/auth/login", "10.0.0.2"), otherClient, new MockFilterChain());
        assertThat(otherClient.getStatus()).isEqualTo(200);
    }

    @Test
    void everyApiRequestIsLimitedPerIpBeforeAuthentication() throws Exception {
        RequestGuardFilter filter = guard(100, 2, 16384);
        for (int i = 0; i < 2; i++) {
            MockHttpServletResponse ok = new MockHttpServletResponse();
            filter.doFilter(request("GET", "/api/v1/transactions", "10.0.0.1"), ok, new MockFilterChain());
            assertThat(ok.getStatus()).isEqualTo(200);
        }
        MockHttpServletResponse limited = new MockHttpServletResponse();
        filter.doFilter(request("GET", "/api/v1/transactions", "10.0.0.1"), limited, new MockFilterChain());
        assertThat(limited.getStatus()).isEqualTo(429);

        // The auth budget is separate from the general one.
        MockHttpServletResponse login = new MockHttpServletResponse();
        filter.doFilter(request("POST", "/api/v1/auth/login", "10.0.0.1"), login, new MockFilterChain());
        assertThat(login.getStatus()).isEqualTo(200);
    }

    @Test
    void authenticatedCallsAreLimitedPerUserNotPerIp() throws Exception {
        UserRateLimitFilter filter = new UserRateLimitFilter(writer, new ClientRateLimiter(),
                properties(100, 100, 1, 16384, 64));
        Jwt jwt = Jwt.withTokenValue("t").header("alg", "HS256").subject("user-a").build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));

        MockHttpServletResponse first = new MockHttpServletResponse();
        filter.doFilter(request("GET", "/api/v1/transactions", "10.0.0.1"), first, new MockFilterChain());
        MockHttpServletResponse sameUserOtherIp = new MockHttpServletResponse();
        filter.doFilter(request("GET", "/api/v1/transactions", "10.0.0.9"), sameUserOtherIp, new MockFilterChain());

        assertThat(first.getStatus()).isEqualTo(200);
        assertThat(sameUserOtherIp.getStatus()).isEqualTo(429);

        SecurityContextHolder.clearContext();
        MockHttpServletResponse anonymous = new MockHttpServletResponse();
        filter.doFilter(request("GET", "/api/v1/transactions", "10.0.0.1"), anonymous, new MockFilterChain());
        assertThat(anonymous.getStatus()).isEqualTo(200);
    }

    @Test
    void requestsBeyondTheInFlightLimitAreShedImmediately() throws Exception {
        LoadSheddingFilter filter = new LoadSheddingFilter(properties(100, 100, 100, 16384, 1), writer);
        MockHttpServletResponse shed = new MockHttpServletResponse();

        // While one request is inside the chain, a second one is rejected without entering it.
        filter.doFilter(request("GET", "/api/v1/transactions", "10.0.0.1"), new MockHttpServletResponse(),
                (req, res) -> {
                    FilterChain inner = mock(FilterChain.class);
                    filter.doFilter(request("GET", "/api/v1/transactions", "10.0.0.2"), shed, inner);
                    verifyNoInteractions(inner);
                });

        assertThat(shed.getStatus()).isEqualTo(503);
        assertThat(shed.getHeader("Retry-After")).isEqualTo("5");
        assertThat(body(shed).get("code").asString()).isEqualTo("SERVICE_OVERLOADED");

        // The slot is released afterwards; non-API paths are never shed.
        MockHttpServletResponse after = new MockHttpServletResponse();
        filter.doFilter(request("GET", "/api/v1/transactions", "10.0.0.1"), after, new MockFilterChain());
        assertThat(after.getStatus()).isEqualTo(200);
        assertThat(filter.shouldNotFilter(request("GET", "/actuator/health", "10.0.0.1"))).isTrue();
    }

    @Test
    void nonApiPathsAreNotGuarded() throws Exception {
        RequestGuardFilter filter = guard(1, 1, 1024);
        for (int i = 0; i < 3; i++) {
            MockHttpServletResponse response = new MockHttpServletResponse();
            filter.doFilter(request("GET", "/swagger-ui/index.html", "10.0.0.1"), response, new MockFilterChain());
            assertThat(response.getStatus()).isEqualTo(200);
        }
    }

    @Test
    void requestIdIsPropagatedAndMdcIsAlwaysCleared() throws Exception {
        RequestIdFilter filter = new RequestIdFilter();
        AtomicReference<String> seenInChain = new AtomicReference<>();
        MockHttpServletRequest request = request("GET", "/api/v1/transactions", "1.1.1.1");
        request.addHeader(RequestIdFilter.HEADER, "abc-123");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, (req, res) -> seenInChain.set(MDC.get(RequestIdFilter.MDC_KEY)));

        assertThat(seenInChain.get()).isEqualTo("abc-123");
        assertThat(response.getHeader(RequestIdFilter.HEADER)).isEqualTo("abc-123");
        assertThat(MDC.get(RequestIdFilter.MDC_KEY)).isNull();
    }

    @Test
    void unsafeIncomingRequestIdsAreReplaced() {
        assertThat(RequestIdFilter.resolve("bad id\nwith newline", null)).matches("^[0-9a-f-]{36}$");
        assertThat(RequestIdFilter.resolve("x".repeat(65), null)).matches("^[0-9a-f-]{36}$");
        assertThat(RequestIdFilter.resolve(null, null)).matches("^[0-9a-f-]{36}$");
        assertThat(RequestIdFilter.resolve("incoming", "already-assigned")).isEqualTo("already-assigned");
    }

    @ParameterizedTest
    @CsvSource({"400, MALFORMED_REQUEST", "401, UNAUTHORIZED", "403, FORBIDDEN", "404, RESOURCE_NOT_FOUND",
            "405, METHOD_NOT_ALLOWED", "406, NOT_ACCEPTABLE", "413, PAYLOAD_TOO_LARGE", "415, UNSUPPORTED_MEDIA_TYPE",
            "429, TOO_MANY_REQUESTS", "503, SERVICE_UNAVAILABLE", "500, INTERNAL_ERROR", "418, INTERNAL_ERROR"})
    void fallbackErrorControllerMapsContainerErrors(int status, ErrorCode expected) {
        assertThat(FallbackErrorController.fromStatus(status)).isEqualTo(expected);
    }

    @Test
    void fallbackErrorControllerWritesTheUniformBody() throws Exception {
        FallbackErrorController controller = new FallbackErrorController(writer);
        MockHttpServletRequest request = request("GET", "/error", "1.1.1.1");
        request.setAttribute(RequestDispatcher.ERROR_STATUS_CODE, 404);
        MockHttpServletResponse response = new MockHttpServletResponse();

        controller.error(request, response);

        assertThat(response.getStatus()).isEqualTo(404);
        assertThat(body(response).get("code").asString()).isEqualTo("RESOURCE_NOT_FOUND");

        MockHttpServletRequest unknown = request("GET", "/error", "1.1.1.1");
        unknown.setAttribute(RequestDispatcher.ERROR_EXCEPTION, new IllegalStateException("secret detail"));
        MockHttpServletResponse unknownResponse = new MockHttpServletResponse();
        controller.error(unknown, unknownResponse);
        assertThat(unknownResponse.getStatus()).isEqualTo(500);
        assertThat(unknownResponse.getContentAsString()).doesNotContain("secret detail");

        // Called directly rather than forwarded by the container: just an unknown path.
        MockHttpServletResponse directResponse = new MockHttpServletResponse();
        controller.error(request("GET", "/error", "1.1.1.1"), directResponse);
        assertThat(directResponse.getStatus()).isEqualTo(404);
        assertThat(body(directResponse).get("code").asString()).isEqualTo("RESOURCE_NOT_FOUND");
    }

    @Test
    void fallbackErrorControllerLeavesCommittedResponsesAlone() throws Exception {
        FallbackErrorController controller = new FallbackErrorController(writer);
        MockHttpServletResponse response = new MockHttpServletResponse();
        response.getWriter().write("partial");
        response.flushBuffer();

        controller.error(request("GET", "/error", "1.1.1.1"), response);

        assertThat(response.getContentAsString()).isEqualTo("partial");
    }
}
