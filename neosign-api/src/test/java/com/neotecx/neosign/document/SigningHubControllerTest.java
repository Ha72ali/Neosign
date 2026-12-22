package com.neotecx.neosign.document;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.neotecx.neosign.invitation.InvitationEmailService;
import com.neotecx.neosign.security.CurrentUserService;
import com.neotecx.neosign.security.TenantAuthorizationService;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;

/**
 * Unit tests for the access rules of {@link SigningHubController}. They use Mockito fakes and do not
 * start a database. They are written for the Maven build and have not been executed in this release
 * environment (Maven Central is unreachable from the build sandbox).
 */
class SigningHubControllerTest {

    private static final long TENANT = 7L;
    private static final long REQUEST = 42L;

    private final JdbcTemplate db = mock(JdbcTemplate.class);
    private final CurrentUserService current = mock(CurrentUserService.class);
    private final TenantAuthorizationService auth = mock(TenantAuthorizationService.class);
    private final InvitationEmailService invitations = mock(InvitationEmailService.class);
    private final SigningHubController controller =
            new SigningHubController(db, current, auth, new ObjectMapper(), invitations);

    @Test
    void deliveryReportsWhetherServerDeliversInvitationEmail() {
        when(current.requireCurrentUserId()).thenReturn(2L);
        when(invitations.emailEnabled()).thenReturn(false);

        var response = controller.delivery(TENANT);

        assertEquals(false, response.getBody().get("emailEnabled"));
    }

    @Test
    void draftIsHiddenFromUsersOtherThanItsCreator() {
        when(current.requireCurrentUserId()).thenReturn(2L);
        List<Map<String, Object>> rows = List.of(requestRow(1L, "DRAFT"));
        when(db.queryForList(anyString(), eq(TENANT), eq(REQUEST))).thenReturn(rows);

        ResponseStatusException e = assertThrows(ResponseStatusException.class,
                () -> controller.summary(TENANT, REQUEST));

        assertEquals(HttpStatus.NOT_FOUND, e.getStatusCode());
    }

    @Test
    void sentRequestIsHiddenFromUsersWithoutParticipantRow() {
        when(current.requireCurrentUserId()).thenReturn(2L);
        when(db.queryForList(anyString(), eq(TENANT), eq(REQUEST)))
                .thenReturn(List.of(requestRow(1L, "SENT")));
        when(db.queryForObject(anyString(), eq(Integer.class), eq(TENANT), eq(REQUEST), eq(2L)))
                .thenReturn(0);

        ResponseStatusException e = assertThrows(ResponseStatusException.class,
                () -> controller.summary(TENANT, REQUEST));

        assertEquals(HttpStatus.NOT_FOUND, e.getStatusCode());
    }

    private static Map<String, Object> requestRow(long createdBy, String status) {
        return Map.of(
                "id", REQUEST,
                "title", "Contract",
                "status", status,
                "document_id", 5L,
                "version_number", 1,
                "created_by", createdBy,
                "created_at", "2026-12-10 10:00:00",
                "draft_payload", "{\"revision\":1,\"recipients\":[],\"fields\":[]}",
                "document_title", "Contract PDF");
    }
}
