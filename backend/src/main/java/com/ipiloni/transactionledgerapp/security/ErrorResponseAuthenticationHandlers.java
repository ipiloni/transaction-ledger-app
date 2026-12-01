package com.ipiloni.transactionledgerapp.security;

import com.ipiloni.transactionledgerapp.exception.ErrorCode;
import com.ipiloni.transactionledgerapp.web.ErrorResponseWriter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.server.resource.web.BearerTokenAuthenticationEntryPoint;
import org.springframework.security.oauth2.server.resource.web.access.BearerTokenAccessDeniedHandler;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.csrf.CsrfException;
import org.springframework.security.web.firewall.RequestRejectedException;
import org.springframework.security.web.firewall.RequestRejectedHandler;
import org.springframework.stereotype.Component;

import java.io.IOException;

/**
 * Errors produced by Spring Security before a request reaches MVC: 401, 403 and requests rejected
 * by the HTTP firewall (e.g. encoded path traversal). The standard bearer-token handlers still set the
 * RFC 6750 {@code WWW-Authenticate} header; the body is always the uniform error response.
 */
@Component
public class ErrorResponseAuthenticationHandlers
        implements AuthenticationEntryPoint, AccessDeniedHandler, RequestRejectedHandler {

    private final ErrorResponseWriter writer;
    private final BearerTokenAuthenticationEntryPoint bearerEntryPoint = new BearerTokenAuthenticationEntryPoint();
    private final BearerTokenAccessDeniedHandler bearerAccessDenied = new BearerTokenAccessDeniedHandler();

    public ErrorResponseAuthenticationHandlers(ErrorResponseWriter writer) {
        this.writer = writer;
    }

    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response,
                         AuthenticationException exception) throws IOException {
        bearerEntryPoint.commence(request, response, exception);
        writer.write(ErrorCode.UNAUTHORIZED, request, response, exception);
    }

    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response,
                       AccessDeniedException exception) throws IOException {
        if (exception instanceof CsrfException) {
            writer.write(ErrorCode.CSRF_TOKEN_INVALID, request, response, exception);
            return;
        }
        bearerAccessDenied.handle(request, response, exception);
        writer.write(ErrorCode.FORBIDDEN, request, response, exception);
    }

    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response,
                       RequestRejectedException exception) throws IOException {
        writer.write(ErrorCode.MALFORMED_REQUEST, request, response, exception);
    }
}
