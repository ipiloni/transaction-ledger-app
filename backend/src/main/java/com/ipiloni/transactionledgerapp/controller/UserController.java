package com.ipiloni.transactionledgerapp.controller;

import com.ipiloni.transactionledgerapp.dto.ChangePasswordRequest;
import com.ipiloni.transactionledgerapp.dto.UserResponse;
import com.ipiloni.transactionledgerapp.security.JwtService;
import com.ipiloni.transactionledgerapp.service.UserService;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.RestController;

/** Behavior of the user endpoints; the HTTP contract and its docs live in {@link UserApi}. */
@RestController
public class UserController implements UserApi {

    private final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }

    @Override
    public UserResponse me(Jwt jwt) {
        return userService.me(JwtService.ownerId(jwt));
    }

    @Override
    public void changePassword(Jwt jwt, ChangePasswordRequest request) {
        userService.changePassword(JwtService.ownerId(jwt), request);
    }
}
