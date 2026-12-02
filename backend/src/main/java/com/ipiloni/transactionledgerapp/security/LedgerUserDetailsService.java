package com.ipiloni.transactionledgerapp.security;

import com.ipiloni.transactionledgerapp.repository.UserRepository;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

/**
 * Loads credentials by email for the login flow only. The principal name is the user's id, so the
 * issued token's subject is a stable, non-personal identifier rather than the email address.
 */
@Service
public class LedgerUserDetailsService implements UserDetailsService {

    private final UserRepository userRepository;

    public LedgerUserDetailsService(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    /** {@code email} arrives already trimmed and lower-cased by LoginRequest, the only caller's input. */
    @Override
    public UserDetails loadUserByUsername(String email) {
        return userRepository.findByEmail(email)
                .map(user -> User.withUsername(user.getId().toString())
                        .password(user.getPasswordHash())
                        .roles("USER")
                        .build())
                .orElseThrow(() -> new UsernameNotFoundException("Unknown user"));
    }
}
