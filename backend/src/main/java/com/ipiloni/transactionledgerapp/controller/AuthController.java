package com.ipiloni.transactionledgerapp.controller;

import com.ipiloni.transactionledgerapp.dto.AuthResponse;
import com.ipiloni.transactionledgerapp.dto.LoginRequest;
import com.ipiloni.transactionledgerapp.dto.RegisterRequest;
import com.ipiloni.transactionledgerapp.dto.UserResponse;
import com.ipiloni.transactionledgerapp.security.SessionCookies;
import com.ipiloni.transactionledgerapp.service.AuthService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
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

    @Override
    public ResponseEntity<AuthResponse> login(LoginRequest request) {
        AuthResponse response = authService.login(request);
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE,
                        SessionCookies.create(response.accessToken(), Duration.ofSeconds(response.expiresIn())).toString())
                .body(response);
    }

    @Override
    public ResponseEntity<Void> logout() {
        return ResponseEntity.noContent().header(HttpHeaders.SET_COOKIE, SessionCookies.expired().toString()).build();
    }
}
