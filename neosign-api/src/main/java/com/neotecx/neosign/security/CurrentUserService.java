
package com.neotecx.neosign.security;

import com.neotecx.neosign.user.User;
import com.neotecx.neosign.user.UserRepository;
import com.neotecx.neosign.user.UserStatus;

import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class CurrentUserService {

    private final UserRepository userRepository;

    public CurrentUserService(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    @Transactional(readOnly = true)
    public Long requireCurrentUserId() {

        Authentication authentication =
            SecurityContextHolder.getContext()
                .getAuthentication();

        if (authentication == null
                || !authentication.isAuthenticated()
                || authentication instanceof AnonymousAuthenticationToken) {
            throw unauthorized();
        }

        String email = authentication.getName();

        if (email == null || email.isBlank()) {
            throw unauthorized();
        }

        User user = userRepository.findByEmail(email)
            .orElseThrow(this::unauthorized);

        if (user.getStatus() != UserStatus.ACTIVE) {
            throw unauthorized();
        }

        return user.getId();
    }

    private ResponseStatusException unauthorized() {
        return new ResponseStatusException(
            HttpStatus.UNAUTHORIZED,
            "Authentication required"
        );
    }
}
