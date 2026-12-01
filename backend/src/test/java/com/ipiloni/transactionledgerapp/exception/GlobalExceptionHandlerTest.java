package com.ipiloni.transactionledgerapp.exception;

import com.ipiloni.transactionledgerapp.web.ErrorResponseWriter;
import org.junit.jupiter.api.Test;
import org.springframework.core.MethodParameter;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import tools.jackson.databind.json.JsonMapper;

import java.time.Clock;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Branches that the API tests cannot easily reach; no message from the exception may leak. */
class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler(
            new ErrorResponseWriter(JsonMapper.builder().build(), Clock.systemUTC()));
    private final MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/transactions");

    private static void assertError(ResponseEntity<ErrorResponse> response, ErrorCode code, String message) {
        assertThat(response.getStatusCode().value()).isEqualTo(code.status().value());
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().code()).isEqualTo(code.name());
        assertThat(response.getBody().statusCode()).isEqualTo(code.status().value());
        assertThat(response.getBody().message()).isEqualTo(message);
        assertThat(response.getBody().timestamp()).isNotNull();
    }

    @Test
    void unexpectedExceptionsBecomeAGeneric500() {
        assertError(handler.handleUnexpected(new IllegalStateException("SELECT * FROM users; password=x"), request),
                ErrorCode.INTERNAL_ERROR, "Unexpected error");
    }

    @Test
    void securityExceptionsRaisedInsideMvc() {
        assertError(handler.handleAuthentication(new BadCredentialsException("internal"), request),
                ErrorCode.UNAUTHORIZED, "Authentication is required");
        assertError(handler.handleAccessDenied(new AccessDeniedException("internal"), request),
                ErrorCode.FORBIDDEN, "Access denied");
    }

    @Test
    void missingParametersAndHeaders() throws Exception {
        assertError(handler.handleMissingParameter(new MissingServletRequestParameterException("page", "int"), request),
                ErrorCode.INVALID_PARAMETER, "page: is required");
        MethodParameter parameter = new MethodParameter(
                GlobalExceptionHandlerTest.class.getDeclaredMethod("sample", String.class), 0);
        assertError(handler.handleMissingHeader(new MissingRequestHeaderException("Idempotency-Key", parameter), request),
                ErrorCode.INVALID_PARAMETER, "parameter: is required");
    }

    @Test
    void typeMismatchNeverEchoesForeignExceptionMessages() throws Exception {
        MethodParameter parameter = new MethodParameter(
                GlobalExceptionHandlerTest.class.getDeclaredMethod("sample", String.class), 0);
        MethodArgumentTypeMismatchException mismatch = new MethodArgumentTypeMismatchException(
                "x' OR 1=1", UUID.class, "id", parameter, new IllegalArgumentException("Invalid UUID string: x' OR 1=1"));
        assertError(handler.handleTypeMismatch(mismatch, request), ErrorCode.INVALID_PARAMETER, "id: invalid value");

        MethodArgumentTypeMismatchException unsafeName = new MethodArgumentTypeMismatchException(
                "v", UUID.class, "<script>", parameter, null);
        assertError(handler.handleTypeMismatch(unsafeName, request), ErrorCode.INVALID_PARAMETER,
                "parameter: invalid value");
    }

    @SuppressWarnings("unused")
    private void sample(String value) {
    }
}
