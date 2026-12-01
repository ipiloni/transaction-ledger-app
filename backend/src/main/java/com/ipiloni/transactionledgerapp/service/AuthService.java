package com.ipiloni.transactionledgerapp.service;

import com.ipiloni.transactionledgerapp.dto.AuthResponse;
import com.ipiloni.transactionledgerapp.dto.LoginRequest;
import com.ipiloni.transactionledgerapp.dto.RegisterRequest;
import com.ipiloni.transactionledgerapp.dto.UserResponse;
import com.ipiloni.transactionledgerapp.entity.User;
import com.ipiloni.transactionledgerapp.exception.ApiException;
import com.ipiloni.transactionledgerapp.exception.ErrorCode;
import com.ipiloni.transactionledgerapp.repository.UserRepository;
import com.ipiloni.transactionledgerapp.security.JwtService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.InternalAuthenticationServiceException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

@Slf4j
@Service
public class AuthService {

    /** BCrypt only uses the first 72 bytes of a password; longer ones are rejected, not truncated. */
    static final int MAX_PASSWORD_BYTES = 72;

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuthenticationManager authenticationManager;
    private final JwtService jwtService;

    public AuthService(UserRepository userRepository, PasswordEncoder passwordEncoder,
                       AuthenticationManager authenticationManager, JwtService jwtService) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.authenticationManager = authenticationManager;
        this.jwtService = jwtService;
    }

    @Transactional
    public UserResponse register(RegisterRequest request) {
        if (exceedsBcryptLimit(request.password())) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED,
                    "password: must be at most " + MAX_PASSWORD_BYTES + " bytes in UTF-8");
        }
        if (userRepository.existsByEmail(request.email())) {
            throw new ApiException(ErrorCode.EMAIL_ALREADY_REGISTERED);
        }
        try {
            User user = userRepository.saveAndFlush(new User(request.email(), passwordEncoder.encode(request.password())));
            log.info("User registered id={}", user.getId());
            return UserResponse.from(user);
        } catch (DataIntegrityViolationException concurrentRegistration) {
            // Another request registered the same email between the check and the insert (uk_users_email).
            throw new ApiException(ErrorCode.EMAIL_ALREADY_REGISTERED);
        }
    }

    /**
     * Delegates to Spring Security's DaoAuthenticationProvider, which also hashes a dummy password for
     * unknown emails so response times do not reveal which accounts exist.
     */
    public AuthResponse login(LoginRequest request) {
        if (exceedsBcryptLimit(request.password())) {
            throw new ApiException(ErrorCode.INVALID_CREDENTIALS);
        }
        Authentication authentication;
        try {
            authentication = authenticationManager.authenticate(
                    UsernamePasswordAuthenticationToken.unauthenticated(request.email(), request.password()));
        } catch (InternalAuthenticationServiceException infrastructureFailure) {
            // Not a credentials problem (e.g. the database is down): surface the real cause so the
            // circuit breaker answers 503 instead of a misleading 401.
            if (infrastructureFailure.getCause() instanceof RuntimeException cause) {
                throw cause;
            }
            throw infrastructureFailure;
        } catch (AuthenticationException failed) {
            throw new ApiException(ErrorCode.INVALID_CREDENTIALS);
        }
        // LedgerUserDetailsService uses the user id as the principal name.
        UUID userId = UUID.fromString(authentication.getName());
        JwtService.IssuedToken token = jwtService.issue(userId);
        log.info("User logged in id={}", userId);
        return AuthResponse.bearer(token.value(), token.expiresInSeconds());
    }

    private static boolean exceedsBcryptLimit(String password) {
        return password.getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_BYTES;
    }
}
