package com.neotecx.neosign.email;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.neotecx.neosign.invitation.InvitationEmailService;
import com.neotecx.neosign.security.CurrentUserService;
import com.neotecx.neosign.security.TenantAuthorizationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;

/**
 * Tenant isolation and authorization for e-mail delivery administration.
 * UNVERIFIED in the delivery environment: Mockito and Spring were not executed there.
 */
class EmailDeliveryTenantIsolationTest {

    private static final long USER = 5L;
    private static final long TENANT_A = 1L;
    private static final long FOREIGN_ID = 77L;

    private JdbcTemplate db;
    private TenantAuthorizationService auth;
    private InvitationEmailService invitations;
    private EmailDeliveryController controller;

    @BeforeEach
    void setUp() {
        db = mock(JdbcTemplate.class);
        auth = mock(TenantAuthorizationService.class);
        CurrentUserService current = mock(CurrentUserService.class);
        invitations = mock(InvitationEmailService.class);
        when(current.requireCurrentUserId()).thenReturn(USER);
        controller = new EmailDeliveryController(db, current, auth, invitations);
    }

    @Test
    void notificationRetryForAnotherTenantIsNotFound() {
        when(db.queryForObject(anyString(), eq(Integer.class), any(Object[].class))).thenReturn(0);

        var ex = assertThrows(ResponseStatusException.class,
            () -> controller.retryNotification(TENANT_A, FOREIGN_ID));

        assertEquals(HttpStatus.NOT_FOUND, ex.getStatusCode());
        verify(db, never()).update(anyString(), any(Object[].class));
    }

    @Test
    void invitationRetryForAnotherTenantIsNotFoundAndNeverReissuesAToken() {
        when(db.queryForObject(anyString(), eq(Integer.class), any(Object[].class))).thenReturn(0);

        var ex = assertThrows(ResponseStatusException.class,
            () -> controller.retryInvitation(TENANT_A, FOREIGN_ID));

        assertEquals(HttpStatus.NOT_FOUND, ex.getStatusCode());
        verify(invitations, never()).retryFailed(anyLong(), anyLong(), anyLong());
    }

    @Test
    void invitationAttemptsForAnotherTenantAreNotFound() {
        when(db.queryForObject(anyString(), eq(Integer.class), any(Object[].class))).thenReturn(0);

        assertThrows(ResponseStatusException.class,
            () -> controller.invitationAttempts(TENANT_A, FOREIGN_ID));
        verify(db, never()).query(anyString(), any(org.springframework.jdbc.core.RowMapper.class), any(Object[].class));
    }

    @Test
    void retryDeniedWithoutManagePermissionChangesNothing() {
        doThrow(new ResponseStatusException(HttpStatus.FORBIDDEN))
            .when(auth).requirePermission(USER, TENANT_A, "EMAIL_DELIVERY_MANAGE");

        assertThrows(ResponseStatusException.class, () -> controller.retryInvitation(TENANT_A, 3L));
        verify(invitations, never()).retryFailed(anyLong(), anyLong(), anyLong());
    }

    @Test
    void listDeniedWithoutReadPermission() {
        doThrow(new ResponseStatusException(HttpStatus.FORBIDDEN))
            .when(auth).requirePermission(USER, TENANT_A, "EMAIL_DELIVERY_READ");

        assertThrows(ResponseStatusException.class, () -> controller.list(TENANT_A, null, null, 10));
        verify(db, never()).query(anyString(), any(org.springframework.jdbc.core.RowMapper.class), any(Object[].class));
    }

    @Test
    void unknownChannelIsRejectedBeforeAnyQuery() {
        var ex = assertThrows(ResponseStatusException.class,
            () -> controller.list(TENANT_A, null, "SMS", 10));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatusCode());
        verify(db, never()).query(anyString(), any(org.springframework.jdbc.core.RowMapper.class), any(Object[].class));
    }

    private static long anyLong() {
        return org.mockito.ArgumentMatchers.anyLong();
    }
}
