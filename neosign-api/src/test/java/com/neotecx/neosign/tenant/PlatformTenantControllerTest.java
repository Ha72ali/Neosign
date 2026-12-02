
package com.neotecx.neosign.tenant;

import com.neotecx.neosign.platform.PlatformAuthorizationService;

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
class PlatformTenantControllerTest {

    @Mock
    private TenantService tenantService;

    @Mock
    private PlatformAuthorizationService platformAuthorizationService;

    private PlatformTenantController controller;

    @BeforeEach
    void setUp() {
        controller = new PlatformTenantController(
                tenantService,
                platformAuthorizationService
        );
    }

    @Test
    void deniesTenantInspectionWithoutPlatformAdmin() {

        doThrow(new ResponseStatusException(HttpStatus.FORBIDDEN))
                .when(platformAuthorizationService)
                .requirePlatformAdmin();

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> controller.findById(5L)
        );

        assertEquals(HttpStatus.FORBIDDEN, exception.getStatusCode());

        verifyNoInteractions(tenantService);
    }

    @Test
    void allowsTenantInspectionForPlatformAdmin() {

        controller.findById(5L);

        verify(platformAuthorizationService).requirePlatformAdmin();
        verify(tenantService).findById(5L);
    }

    @Test
    void deniesStatusUpdateWithoutPlatformAdmin() {

        UpdateTenantStatusRequest request =
                new UpdateTenantStatusRequest(TenantStatus.ACTIVE);

        doThrow(new ResponseStatusException(HttpStatus.FORBIDDEN))
                .when(platformAuthorizationService)
                .requirePlatformAdmin();

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> controller.updateStatus(5L, request)
        );

        assertEquals(HttpStatus.FORBIDDEN, exception.getStatusCode());

        verifyNoInteractions(tenantService);
    }

    @Test
    void allowsTenantReactivationForPlatformAdmin() {

        UpdateTenantStatusRequest request =
                new UpdateTenantStatusRequest(TenantStatus.ACTIVE);

        controller.updateStatus(5L, request);

        verify(platformAuthorizationService).requirePlatformAdmin();
        verify(tenantService).updateStatus(5L, TenantStatus.ACTIVE);
    }

    @Test
    void allowsTenantSuspensionForPlatformAdmin() {

        UpdateTenantStatusRequest request =
                new UpdateTenantStatusRequest(TenantStatus.SUSPENDED);

        controller.updateStatus(5L, request);

        verify(platformAuthorizationService).requirePlatformAdmin();
        verify(tenantService).updateStatus(5L, TenantStatus.SUSPENDED);
    }

    @Test
    void allowsTenantDeactivationForPlatformAdmin() {

        UpdateTenantStatusRequest request =
                new UpdateTenantStatusRequest(TenantStatus.INACTIVE);

        controller.updateStatus(5L, request);

        verify(platformAuthorizationService).requirePlatformAdmin();
        verify(tenantService).updateStatus(5L, TenantStatus.INACTIVE);
    }
}
