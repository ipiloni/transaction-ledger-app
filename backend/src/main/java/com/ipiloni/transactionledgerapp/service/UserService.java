package com.ipiloni.transactionledgerapp.service;

import com.ipiloni.transactionledgerapp.dto.ChangePasswordRequest;
import com.ipiloni.transactionledgerapp.dto.UserResponse;
import com.ipiloni.transactionledgerapp.entity.User;
import com.ipiloni.transactionledgerapp.exception.ApiException;
import com.ipiloni.transactionledgerapp.exception.ErrorCode;
import com.ipiloni.transactionledgerapp.repository.UserRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Slf4j
@Service
public class UserService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    public UserService(UserRepository userRepository, PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
    }

    /** A valid token whose subject no longer exists is treated as unauthenticated. */
    @Transactional(readOnly = true)
    public UserResponse me(UUID userId) {
        return UserResponse.from(findUser(userId));
    }

    /**
     * Replaces the password after verifying the current one. Tokens issued before the change stay
     * valid until they expire (stateless JWT; see README "Session").
     */
    @Transactional
    public void changePassword(UUID userId, ChangePasswordRequest request) {
        User user = findUser(userId);
        if (PasswordPolicy.exceedsBcryptLimit(request.currentPassword())
                || !passwordEncoder.matches(request.currentPassword(), user.getPasswordHash())) {
            throw ApiException.onField(ErrorCode.CURRENT_PASSWORD_INCORRECT, "currentPassword", "is incorrect");
        }
        if (request.newPassword().equals(request.currentPassword())) {
            throw ApiException.onField(ErrorCode.VALIDATION_FAILED, "newPassword",
                    "must be different from the current password");
        }
        PasswordPolicy.check("newPassword", request.newPassword(), user.getEmail());
        user.changePassword(passwordEncoder.encode(request.newPassword()));
        log.info("Password changed id={}", userId);
    }

    private User findUser(UUID userId) {
        return userRepository.findById(userId).orElseThrow(() -> new ApiException(ErrorCode.UNAUTHORIZED));
    }
}
