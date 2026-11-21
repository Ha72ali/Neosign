
package com.neotecx.neosign.security;

import java.util.Locale;

import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.stereotype.Service;

@Service
public class NeoSignAuthenticationService {

    private final AuthenticationManager authenticationManager;

    public NeoSignAuthenticationService(
            AuthenticationManager authenticationManager) {
        this.authenticationManager = authenticationManager;
    }

    public Authentication authenticate(
            String email,
            String password) {

        if (email == null || email.isBlank()
                || password == null || password.isBlank()) {
            throw new BadCredentialsException(
                "Invalid email or password"
            );
        }

        String normalizedEmail =
            email.trim().toLowerCase(Locale.ROOT);

        try {
            return authenticationManager.authenticate(
                UsernamePasswordAuthenticationToken.unauthenticated(
                    normalizedEmail,
                    password
                )
            );
        } catch (AuthenticationException exception) {
            // Keep login failures generic to avoid
            // revealing whether an account exists,
            // is disabled, or has an incorrect password.
            throw new BadCredentialsException(
                "Invalid email or password"
            );
        }
    }
}
