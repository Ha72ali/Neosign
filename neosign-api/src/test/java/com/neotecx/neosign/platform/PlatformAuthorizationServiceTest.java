
package com.neotecx.neosign.platform;

import com.neotecx.neosign.security.CurrentUserService;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PlatformAuthorizationServiceTest {

    @Mock
    private PlatformRoleRepository platformRoleRepository;

    @Mock
    private CurrentUserService currentUserService;

    private PlatformAuthorizationService authorizationService;

    @BeforeEach
    void setUp() {
        authorizationService = new PlatformAuthorizationService(
                platformRoleRepository,
                currentUserService
        );
    }

    @Test
    void allowsPlatformAdministrator() {
        when(currentUserService.requireCurrentUserId())
                .thenReturn(1L);

        when(platformRoleRepository.hasActivePlatformRole(
                1L, "PLATFORM_ADMIN"))
                .thenReturn(1);

        assertDoesNotThrow(
                () -> authorizationService.requirePlatformAdmin()
        );

        verify(platformRoleRepository).hasActivePlatformRole(
                1L, "PLATFORM_ADMIN"
        );
    }

    @Test
    void deniesUserWithoutPlatformAdminRole() {
        when(currentUserService.requireCurrentUserId())
                .thenReturn(2L);

        when(platformRoleRepository.hasActivePlatformRole(
                2L, "PLATFORM_ADMIN"))
                .thenReturn(0);

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> authorizationService.requirePlatformAdmin()
        );

        assertEquals(403, exception.getStatusCode().value());
    }

    @Test
    void deniesUnauthenticatedUser() {
        when(currentUserService.requireCurrentUserId())
                .thenThrow(new ResponseStatusException(
                        HttpStatus.UNAUTHORIZED,
                        "Authentication required"
                ));

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> authorizationService.requirePlatformAdmin()
        );

        assertEquals(401, exception.getStatusCode().value());

        verifyNoInteractions(platformRoleRepository);
    }

    @Test
    void deniesNullRepositoryResult() {
        when(currentUserService.requireCurrentUserId())
                .thenReturn(3L);

        when(platformRoleRepository.hasActivePlatformRole(
                3L, "PLATFORM_ADMIN"))
                .thenReturn(null);

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> authorizationService.requirePlatformAdmin()
        );

        assertEquals(403, exception.getStatusCode().value());
    }
}
