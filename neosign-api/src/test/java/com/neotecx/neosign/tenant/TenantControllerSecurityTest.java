
package com.neotecx.neosign.tenant;

import com.neotecx.neosign.security.CurrentUserService;
import com.neotecx.neosign.platform.PlatformAuthorizationService;
import com.neotecx.neosign.security.TenantAuthorizationService;
import com.neotecx.neosign.tenant.TenantStatus;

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
class TenantControllerSecurityTest {

    @Mock
    private TenantService tenantService;

    @Mock
    private PlatformAuthorizationService platformAuthorizationService;

    @Mock
    private TenantAuthorizationService tenantAuthorizationService;

    @Mock
    private CurrentUserService currentUserService;

    private TenantController controller;

    @BeforeEach
    void setUp() {
        controller = new TenantController(
                tenantService,
                platformAuthorizationService,
                tenantAuthorizationService,
                currentUserService
        );
    }

    @Test
    void deniesTenantListingWithoutPlatformAdmin() {
        doThrow(new ResponseStatusException(HttpStatus.FORBIDDEN))
                .when(platformAuthorizationService)
                .requirePlatformAdmin();

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> controller.findAll()
        );

        assertEquals(HttpStatus.FORBIDDEN, exception.getStatusCode());

        verifyNoInteractions(tenantService);
    }

    @Test
    void allowsTenantListingForPlatformAdmin() {
        controller.findAll();

        verify(platformAuthorizationService).requirePlatformAdmin();
        verify(tenantService).findAll();
    }

    @Test
    void deniesTenantReadWithoutPermission() {
        when(currentUserService.requireCurrentUserId())
                .thenReturn(10L);

        doThrow(new ResponseStatusException(HttpStatus.FORBIDDEN))
                .when(tenantAuthorizationService)
                .requirePermission(10L, 5L, "TENANT_READ");

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> controller.findById(5L)
        );

        assertEquals(HttpStatus.FORBIDDEN, exception.getStatusCode());

        verifyNoInteractions(tenantService);
    }

    @Test
    void allowsTenantReadWithPermission() {
        when(currentUserService.requireCurrentUserId())
                .thenReturn(10L);

        controller.findById(5L);

        verify(tenantAuthorizationService)
                .requirePermission(10L, 5L, "TENANT_READ");

        verify(tenantService).findById(5L);
    }

    @Test
    void deniesTenantUpdateWithoutPermission() {
        when(currentUserService.requireCurrentUserId())
                .thenReturn(10L);

        doThrow(new ResponseStatusException(HttpStatus.FORBIDDEN))
                .when(tenantAuthorizationService)
                .requirePermission(10L, 5L, "TENANT_UPDATE");

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> controller.update(5L, null)
        );

        assertEquals(HttpStatus.FORBIDDEN, exception.getStatusCode());

        verifyNoInteractions(tenantService);
    }

    @Test
    void deniesTenantCreationWithoutPlatformAdmin() {
        doThrow(new ResponseStatusException(HttpStatus.FORBIDDEN))
                .when(platformAuthorizationService)
                .requirePlatformAdmin();

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> controller.create(null)
        );

        assertEquals(HttpStatus.FORBIDDEN, exception.getStatusCode());

        verifyNoInteractions(tenantService);
    }

    @Test
    void allowsTenantCreationForPlatformAdmin() {

        TenantResponse mockResponse = new TenantResponse(
                1L,
                "TEST_TENANT",
                "Test Tenant",
                TenantStatus.ACTIVE,
                java.time.Instant.now(),
                java.time.Instant.now()
        );

        when(tenantService.create(null))
                .thenReturn(mockResponse);

        var response = controller.create(null);

        assertEquals(HttpStatus.CREATED, response.getStatusCode());
        assertEquals(mockResponse, response.getBody());

        assertEquals(
                "/api/v1/tenants/1",
                response.getHeaders().getLocation().toString()
        );

        verify(platformAuthorizationService).requirePlatformAdmin();
        verify(tenantService).create(null);
    }

    @Test
    void allowsTenantUpdateWithPermission() {
        when(currentUserService.requireCurrentUserId())
                .thenReturn(10L);

        controller.update(5L, null);

        verify(tenantAuthorizationService)
                .requirePermission(10L, 5L, "TENANT_UPDATE");

        verify(tenantService).update(5L, null);
    }
}
