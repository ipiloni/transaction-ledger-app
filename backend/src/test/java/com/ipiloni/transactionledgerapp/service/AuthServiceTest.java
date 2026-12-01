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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.InternalAuthenticationServiceException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    private static final String PASSWORD = "correct-horse-battery";

    @Mock
    private UserRepository userRepository;
    @Mock
    private PasswordEncoder passwordEncoder;
    @Mock
    private AuthenticationManager authenticationManager;
    @Mock
    private JwtService jwtService;
    @InjectMocks
    private AuthService authService;

    private static void assertCode(Throwable throwable, ErrorCode code) {
        assertThat(throwable).isInstanceOfSatisfying(ApiException.class, ex -> assertThat(ex.getErrorCode()).isEqualTo(code));
    }

    @Test
    void registerStoresOnlyTheHash() {
        when(userRepository.existsByEmail("jane@example.com")).thenReturn(false);
        when(passwordEncoder.encode(PASSWORD)).thenReturn("$2a$10$hash");
        when(userRepository.saveAndFlush(any())).thenAnswer(invocation -> invocation.getArgument(0));

        UserResponse response = authService.register(new RegisterRequest("Jane Doe", " Jane@Example.com ", PASSWORD));

        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(userRepository).saveAndFlush(saved.capture());
        assertThat(saved.getValue().getEmail()).isEqualTo("jane@example.com");
        assertThat(saved.getValue().getPasswordHash()).isEqualTo("$2a$10$hash");
        assertThat(response.email()).isEqualTo("jane@example.com");
        assertThat(response.id()).isEqualTo(saved.getValue().getId());
    }

    @Test
    void registerRejectsAnExistingEmail() {
        when(userRepository.existsByEmail("jane@example.com")).thenReturn(true);

        assertCode(catchThrowable(() -> authService.register(new RegisterRequest("Jane Doe", "jane@example.com", PASSWORD))),
                ErrorCode.EMAIL_ALREADY_REGISTERED);
        verify(userRepository, never()).saveAndFlush(any());
    }

    @Test
    void registerTurnsAConcurrentDuplicateIntoAConflict() {
        when(userRepository.existsByEmail("jane@example.com")).thenReturn(false);
        when(passwordEncoder.encode(PASSWORD)).thenReturn("hash");
        when(userRepository.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("uk_users_email"));

        assertCode(catchThrowable(() -> authService.register(new RegisterRequest("Jane Doe", "jane@example.com", PASSWORD))),
                ErrorCode.EMAIL_ALREADY_REGISTERED);
    }

    @Test
    void registerRejectsPasswordsOverTheBcryptByteLimit() {
        assertCode(catchThrowable(() -> authService.register(new RegisterRequest("Jane Doe", "jane@example.com", "€".repeat(25)))),
                ErrorCode.VALIDATION_FAILED);
        verifyNoInteractions(passwordEncoder, userRepository);
    }

    @Test
    void loginIssuesATokenForTheAuthenticatedUserId() {
        UUID userId = UUID.randomUUID();
        when(authenticationManager.authenticate(any())).thenReturn(
                UsernamePasswordAuthenticationToken.authenticated(userId.toString(), null, List.of()));
        when(jwtService.issue(userId)).thenReturn(new JwtService.IssuedToken("token", 3600));

        AuthResponse response = authService.login(new LoginRequest("jane@example.com", PASSWORD));

        assertThat(response.accessToken()).isEqualTo("token");
        assertThat(response.tokenType()).isEqualTo("Bearer");
        assertThat(response.expiresIn()).isEqualTo(3600);
    }

    @Test
    void badCredentialsBecomeAGenericError() {
        when(authenticationManager.authenticate(any())).thenThrow(new BadCredentialsException("Bad credentials"));

        assertCode(catchThrowable(() -> authService.login(new LoginRequest("jane@example.com", PASSWORD))),
                ErrorCode.INVALID_CREDENTIALS);
        verifyNoInteractions(jwtService);
    }

    @Test
    void infrastructureFailuresDuringLoginAreNotReportedAsBadCredentials() {
        CannotAcquireLockException databaseProblem = new CannotAcquireLockException("db");
        when(authenticationManager.authenticate(any()))
                .thenThrow(new InternalAuthenticationServiceException("wrapped", databaseProblem));

        assertThat(catchThrowable(() -> authService.login(new LoginRequest("jane@example.com", PASSWORD))))
                .isSameAs(databaseProblem);
    }

    @Test
    void internalFailureWithoutRuntimeCauseIsRethrownAsIs() {
        InternalAuthenticationServiceException failure = new InternalAuthenticationServiceException("no cause");
        when(authenticationManager.authenticate(any())).thenThrow(failure);

        assertThat(catchThrowable(() -> authService.login(new LoginRequest("jane@example.com", PASSWORD))))
                .isSameAs(failure);
    }

    @Test
    void overlongPasswordsNeverReachTheEncoder() {
        assertCode(catchThrowable(() -> authService.login(new LoginRequest("jane@example.com", "€".repeat(25)))),
                ErrorCode.INVALID_CREDENTIALS);
        verifyNoInteractions(authenticationManager);
    }

    @Test
    void userServiceReturnsTheProfileOrUnauthorized() {
        UserService userService = new UserService(userRepository, passwordEncoder);
        User user = new User("jane@example.com", "hash", "Jane Doe");
        when(userRepository.findById(user.getId())).thenReturn(Optional.of(user));
        UUID ghost = UUID.randomUUID();
        when(userRepository.findById(ghost)).thenReturn(Optional.empty());

        assertThat(userService.me(user.getId()).email()).isEqualTo("jane@example.com");
        assertCode(catchThrowable(() -> userService.me(ghost)), ErrorCode.UNAUTHORIZED);
    }

    private static Throwable catchThrowable(org.assertj.core.api.ThrowableAssert.ThrowingCallable callable) {
        return org.assertj.core.api.Assertions.catchThrowable(callable);
    }

    @Test
    void requestRecordsNeverPrintPasswords() {
        assertThat(new RegisterRequest("Jane Doe", "a@b.cc", PASSWORD).toString()).doesNotContain(PASSWORD).contains("***");
        assertThat(new LoginRequest("a@b.cc", PASSWORD).toString()).doesNotContain(PASSWORD).contains("***");
        assertThatThrownBy(() -> {
            throw new ApiException(ErrorCode.UNAUTHORIZED);
        }).hasMessage("UNAUTHORIZED");
    }
}
