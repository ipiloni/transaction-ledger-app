package com.ipiloni.transactionledgerapp.web;

import com.ipiloni.transactionledgerapp.exception.ErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.DefaultCorsProcessor;

import java.io.IOException;

/**
 * Standard CORS processing, but a request from a disallowed origin gets the uniform error body
 * (403 CORS_ORIGIN_NOT_ALLOWED) instead of Spring's plain-text "Invalid CORS request".
 */
public class ErrorResponseCorsProcessor extends DefaultCorsProcessor {

    private final ErrorResponseWriter errorWriter;

    public ErrorResponseCorsProcessor(ErrorResponseWriter errorWriter) {
        this.errorWriter = errorWriter;
    }

    @Override
    public boolean processRequest(CorsConfiguration config, HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        boolean allowed = super.processRequest(config, request, response);
        if (!allowed) {
            errorWriter.write(ErrorCode.CORS_ORIGIN_NOT_ALLOWED, request, response, null);
        }
        return allowed;
    }

    /** The body is written by {@link #processRequest} instead. */
    @Override
    protected void rejectRequest(ServerHttpResponse response) {
    }
}
