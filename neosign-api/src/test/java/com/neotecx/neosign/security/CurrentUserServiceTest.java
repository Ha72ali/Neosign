
package com.neotecx.neosign.security;

import com.neotecx.neosign.user.User;
import com.neotecx.neosign.user.UserRepository;
import com.neotecx.neosign.user.UserStatus;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CurrentUserServiceTest {

    private UserRepository userRepository;
    private CurrentUserService currentUserService;

    @BeforeEach
    void setUp() {
        SecurityContextHolder.clearContext();

        userRepository = mock(UserRepository.class);
        currentUserService = new CurrentUserService(userRepository);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private void authenticate(String email) {
        var authentication =
            new UsernamePasswordAuthenticationToken(
                email,
                null,
                java.util.List.of(
                    new org.springframework.security.core.authority
                        .SimpleGrantedAuthority("NEOSIGN_USER")
                )
            );

        SecurityContextHolder.getContext()
            .setAuthentication(authentication);
    }

    @Test
    void shouldReturnUserIdForActiveAuthenticatedUser() {
        authenticate("dev.admin@neosign.local");

        User user = mock(User.class);

        when(user.getId()).thenReturn(1L);
        when(user.getStatus()).thenReturn(UserStatus.ACTIVE);

        when(userRepository.findByEmail("dev.admin@neosign.local"))
            .thenReturn(Optional.of(user));

        Long result = currentUserService.requireCurrentUserId();

        assertEquals(1L, result);
    }

    @Test
    void shouldRejectMissingAuthentication() {
        ResponseStatusException exception = assertThrows(
            ResponseStatusException.class,
            () -> currentUserService.requireCurrentUserId()
        );

        assertEquals(401, exception.getStatusCode().value());

        verifyNoInteractions(userRepository);
    }

    @Test
    void shouldRejectUserNotFoundInDatabase() {
        authenticate("unknown@neosign.local");

        when(userRepository.findByEmail("unknown@neosign.local"))
            .thenReturn(Optional.empty());

        ResponseStatusException exception = assertThrows(
            ResponseStatusException.class,
            () -> currentUserService.requireCurrentUserId()
        );

        assertEquals(401, exception.getStatusCode().value());
    }

    @Test
    void shouldRejectSuspendedUser() {
        authenticate("suspended@neosign.local");

        User user = mock(User.class);

        when(user.getStatus()).thenReturn(UserStatus.SUSPENDED);

        when(userRepository.findByEmail("suspended@neosign.local"))
            .thenReturn(Optional.of(user));

        ResponseStatusException exception = assertThrows(
            ResponseStatusException.class,
            () -> currentUserService.requireCurrentUserId()
        );

        assertEquals(401, exception.getStatusCode().value());
    }
}
