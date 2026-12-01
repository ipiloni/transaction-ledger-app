package com.ipiloni.transactionledgerapp.service;

import com.ipiloni.transactionledgerapp.dto.ChangePasswordRequest;
import com.ipiloni.transactionledgerapp.entity.User;
import com.ipiloni.transactionledgerapp.exception.ApiException;
import com.ipiloni.transactionledgerapp.exception.ErrorCode;
import com.ipiloni.transactionledgerapp.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UserServiceTest {

    private static final String CURRENT = "current-password-1";
    private static final String NEW = "brand-new-password-2";

    @Mock
    private UserRepository userRepository;
    @Mock
    private PasswordEncoder passwordEncoder;

    private UserService userService;
    private User user;

    @BeforeEach
    void setUp() {
        userService = new UserService(userRepository, passwordEncoder);
        user = new User("jane.doe@example.com", "old-hash", "Jane Doe");
    }

    private static void assertCode(Throwable throwable, ErrorCode code) {
        assertThat(throwable).isInstanceOfSatisfying(ApiException.class, ex -> assertThat(ex.getErrorCode()).isEqualTo(code));
    }

    @Test
    void changesThePasswordAfterVerifyingTheCurrentOne() {
        when(userRepository.findById(user.getId())).thenReturn(Optional.of(user));
        when(passwordEncoder.matches(CURRENT, "old-hash")).thenReturn(true);
        when(passwordEncoder.encode(NEW)).thenReturn("new-hash");

        userService.changePassword(user.getId(), new ChangePasswordRequest(CURRENT, NEW));

        assertThat(user.getPasswordHash()).isEqualTo("new-hash");
    }

    @Test
    void wrongCurrentPasswordIsRejectedAndNothingChanges() {
        when(userRepository.findById(user.getId())).thenReturn(Optional.of(user));
        when(passwordEncoder.matches(CURRENT, "old-hash")).thenReturn(false);

        assertCode(catchThrowable(() -> userService.changePassword(user.getId(), new ChangePasswordRequest(CURRENT, NEW))),
                ErrorCode.CURRENT_PASSWORD_INCORRECT);
        assertThat(user.getPasswordHash()).isEqualTo("old-hash");
        verify(passwordEncoder, never()).encode(anyString());
    }

    @Test
    void overlongCurrentPasswordNeverReachesBcrypt() {
        when(userRepository.findById(user.getId())).thenReturn(Optional.of(user));

        assertCode(catchThrowable(() -> userService.changePassword(user.getId(),
                new ChangePasswordRequest("€".repeat(25), NEW))), ErrorCode.CURRENT_PASSWORD_INCORRECT);
        verify(passwordEncoder, never()).matches(any(), any());
    }

    @Test
    void newPasswordMustDifferFromTheCurrentOne() {
        when(userRepository.findById(user.getId())).thenReturn(Optional.of(user));
        when(passwordEncoder.matches(CURRENT, "old-hash")).thenReturn(true);

        Throwable thrown = catchThrowable(() -> userService.changePassword(user.getId(),
                new ChangePasswordRequest(CURRENT, CURRENT)));

        assertCode(thrown, ErrorCode.VALIDATION_FAILED);
        assertThat(((ApiException) thrown).getClientMessage())
                .isEqualTo("newPassword: must be different from the current password");
    }

    @Test
    void newPasswordMustNotContainTheEmailName() {
        when(userRepository.findById(user.getId())).thenReturn(Optional.of(user));
        when(passwordEncoder.matches(CURRENT, "old-hash")).thenReturn(true);

        Throwable thrown = catchThrowable(() -> userService.changePassword(user.getId(),
                new ChangePasswordRequest(CURRENT, "jane.doe-forever-2026")));

        assertCode(thrown, ErrorCode.VALIDATION_FAILED);
        assertThat(((ApiException) thrown).getClientMessage()).startsWith("newPassword:");
    }

    @Test
    void unknownUserIsUnauthenticated() {
        UUID ghost = UUID.randomUUID();
        when(userRepository.findById(ghost)).thenReturn(Optional.empty());

        assertCode(catchThrowable(() -> userService.changePassword(ghost, new ChangePasswordRequest(CURRENT, NEW))),
                ErrorCode.UNAUTHORIZED);
    }

    @Test
    void requestNeverPrintsPasswords() {
        assertThat(new ChangePasswordRequest(CURRENT, NEW).toString()).doesNotContain(CURRENT).doesNotContain(NEW);
    }
}
