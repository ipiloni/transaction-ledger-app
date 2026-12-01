package com.ipiloni.transactionledgerapp.controller;

import com.ipiloni.transactionledgerapp.dto.AuthResponse;
import com.ipiloni.transactionledgerapp.dto.LoginRequest;
import com.ipiloni.transactionledgerapp.dto.RegisterRequest;
import com.ipiloni.transactionledgerapp.dto.UserResponse;
import com.ipiloni.transactionledgerapp.security.SessionCookies;
import com.ipiloni.transactionledgerapp.service.AuthService;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;

/** Behavior of the authentication endpoints; the HTTP contract and its docs live in {@link AuthApi}. */
@RestController
public class AuthController implements AuthApi {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @Override
    public UserResponse register(RegisterRequest request) {
        return authService.register(request);
    }

    /**
     * Cookies are added straight to the servlet response. Declaring them as ResponseEntity headers would
     * make Spring MVC replace every Set-Cookie written earlier in the request, including the CSRF cookie
     * the security filter has just issued.
     */
    @Override
    public AuthResponse login(LoginRequest request, HttpServletResponse response) {
        AuthResponse auth = authService.login(request);
        response.addHeader(HttpHeaders.SET_COOKIE,
                SessionCookies.create(auth.accessToken(), Duration.ofSeconds(auth.expiresIn())).toString());
        return auth;
    }

    @Override
    public void logout(HttpServletResponse response) {
        response.addHeader(HttpHeaders.SET_COOKIE, SessionCookies.expired().toString());
    }
}
