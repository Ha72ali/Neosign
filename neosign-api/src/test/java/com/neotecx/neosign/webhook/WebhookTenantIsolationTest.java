package com.neotecx.neosign.webhook;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.neotecx.neosign.security.CurrentUserService;
import com.neotecx.neosign.security.TenantAuthorizationService;
import com.neotecx.neosign.crypto.SecretCipher;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;

/**
 * Tenant isolation and authorization for webhook management.
 * UNVERIFIED in the delivery environment: Mockito and Spring were not executed there.
 */
class WebhookTenantIsolationTest {

    private static final long USER = 5L;
    private static final long TENANT_A = 1L;
    private static final long DELIVERY_OF_TENANT_B = 99L;

    private JdbcTemplate db;
    private TenantAuthorizationService auth;
    private CurrentUserService current;
    private WebhookSubscriptionService service;

    @BeforeEach
    void setUp() {
        db = mock(JdbcTemplate.class);
        auth = mock(TenantAuthorizationService.class);
        current = mock(CurrentUserService.class);
        when(current.requireCurrentUserId()).thenReturn(USER);
        service = new WebhookSubscriptionService(db, auth, current, mock(SecretCipher.class),
            mock(WebhookUrlPolicy.HostResolver.class), mock(WebhookProperties.class));
    }

    @Test
    void retryOfDeliveryFromAnotherTenantIsNotFoundAndChangesNothing() {
        when(db.queryForObject(anyString(), eq(String.class), eq(TENANT_A), eq(DELIVERY_OF_TENANT_B)))
            .thenThrow(new EmptyResultDataAccessException(1));

        var ex = assertThrows(ResponseStatusException.class,
            () -> service.retryDelivery(TENANT_A, DELIVERY_OF_TENANT_B));

        org.junit.jupiter.api.Assertions.assertEquals(HttpStatus.NOT_FOUND, ex.getStatusCode());
        verify(db, never()).update(anyString(), any(Object[].class));
    }

    @Test
    void retryRequiresWebhookManageNotJustRead() {
        doThrow(new ResponseStatusException(HttpStatus.FORBIDDEN))
            .when(auth).requirePermission(USER, TENANT_A, "WEBHOOK_MANAGE");

        assertThrows(ResponseStatusException.class, () -> service.retryDelivery(TENANT_A, 7L));
        verify(db, never()).update(anyString(), any(Object[].class));
    }

    @Test
    void listDeniedWithoutWebhookReadAndNeverQueriesTheTable() {
        doThrow(new ResponseStatusException(HttpStatus.FORBIDDEN))
            .when(auth).requirePermission(USER, TENANT_A, "WEBHOOK_READ");

        assertThrows(ResponseStatusException.class, () -> service.list(TENANT_A));
        verify(db, never()).queryForList(anyString(), any(Object[].class));
    }

   @Test
void deliveriesOfAnotherTenantSubscriptionAreNeverReturned() {
    when(db.queryForObject("SELECT COUNT(*) FROM webhook_subscriptions WHERE tenant_id=? AND id=?",
        Integer.class, TENANT_A, 42L)).thenReturn(0);
    var ex = org.junit.jupiter.api.Assertions.assertThrows(
        org.springframework.web.server.ResponseStatusException.class,
        () -> service.deliveries(TENANT_A, 42L, 10)
    );

    org.junit.jupiter.api.Assertions.assertEquals(
        org.springframework.http.HttpStatus.NOT_FOUND,
        ex.getStatusCode()
    );
    verify(auth).requirePermission(USER, TENANT_A, "WEBHOOK_READ");
    verify(db).queryForObject("SELECT COUNT(*) FROM webhook_subscriptions WHERE tenant_id=? AND id=?",
        Integer.class, TENANT_A, 42L);
    org.mockito.Mockito.verifyNoMoreInteractions(db);
}
}
