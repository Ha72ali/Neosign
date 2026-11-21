
package com.neotecx.neosign.security;

import com.neotecx.neosign.user.User;
import com.neotecx.neosign.user.UserRepository;
import com.neotecx.neosign.user.UserStatus;

import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class NeoSignUserDetailsService implements UserDetailsService {

    private static final String UNUSABLE_PASSWORD = "!";

    private final UserRepository userRepository;

    public NeoSignUserDetailsService(
            UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public UserDetails loadUserByUsername(String email)
            throws UsernameNotFoundException {

        if (email == null || email.isBlank()) {
            throw new UsernameNotFoundException(
                "Invalid email or password"
            );
        }

        User user = userRepository.findByEmail(email.trim())
            .orElseThrow(() ->
                new UsernameNotFoundException(
                    "Invalid email or password"
                )
            );

        boolean isActive =
            user.getStatus() == UserStatus.ACTIVE;

        String passwordHash = user.getPasswordHash();

        boolean hasPassword =
            passwordHash != null
            && !passwordHash.isBlank();

        return org.springframework.security.core.userdetails.User
            .withUsername(user.getEmail())
            .password(
                hasPassword
                    ? passwordHash
                    : UNUSABLE_PASSWORD
            )
            .disabled(!isActive || !hasPassword)
            .authorities("NEOSIGN_USER")
            .build();
    }
}
