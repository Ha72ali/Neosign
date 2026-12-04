package com.neotecx.neosign.email;

import java.sql.Timestamp;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.neotecx.neosign.delivery.ErrorSanitizer;
import com.neotecx.neosign.invitation.InvitationEmailService;
import com.neotecx.neosign.security.CurrentUserService;
import com.neotecx.neosign.security.TenantAuthorizationService;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * Administrative view of signing e-mail delivery across two channels:
 * NOTIFICATION (internal users, V14 outbox) and INVITATION (external guests, V17 queue).
 *
 * <p>Every query is scoped to the tenant in the path. Recipient addresses are masked and token
 * payloads are never selected.</p>
 */
@RestController
@RequestMapping("/api/v1/workspaces/{tenant}/email-deliveries")
public class EmailDeliveryController {

    public record DeliveryRow(String channel, long id, long requestId, String type, String status, int attempts,
            String recipient, Timestamp nextAttempt, Timestamp sentAt, Timestamp changedAt, String lastError) {
    }

    public record AttemptRow(int attemptNumber, Timestamp startedAt, String outcome, String errorSummary) {
    }

    private static final Set<String> STATUSES = Set.of("PENDING", "SENDING", "SENT", "FAILED", "SKIPPED", "CANCELLED");
    private static final Set<String> CHANNELS = Set.of("NOTIFICATION", "INVITATION");

    private final JdbcTemplate db;
    private final CurrentUserService current;
    private final TenantAuthorizationService auth;
    private final InvitationEmailService invitations;

    public EmailDeliveryController(JdbcTemplate db, CurrentUserService current, TenantAuthorizationService auth,
            InvitationEmailService invitations) {
        this.db = db;
        this.current = current;
        this.auth = auth;
        this.invitations = invitations;
    }

    @GetMapping
    public List<DeliveryRow> list(@PathVariable long tenant, @RequestParam(required = false) String status,
            @RequestParam(required = false) String channel, @RequestParam(defaultValue = "50") int limit) {
        auth.requirePermission(current.requireCurrentUserId(), tenant, "EMAIL_DELIVERY_READ");
        int bounded = Math.max(1, Math.min(limit, 200));
        String statusFilter = "";
        String channelValue = channel == null || channel.isBlank() ? null : channel.trim().toUpperCase(java.util.Locale.ROOT);
        if (channelValue != null && !CHANNELS.contains(channelValue)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown channel");
        }
        if (status != null && !status.isBlank()) {
            if (!STATUSES.contains(status)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown status");
            }
            statusFilter = status;
        }
        String notificationBranch = "SELECT 'NOTIFICATION' AS channel, o.notification_id AS id, n.request_id AS request_id, "
            + "n.event_type AS type, o.status AS status, o.attempts AS attempts, u.email AS recipient, "
            + "o.next_attempt AS next_attempt, o.sent_at AS sent_at, o.last_attempt_at AS changed_at, o.last_error AS last_error "
            + "FROM signing_email_outbox o JOIN signing_notifications n ON n.id=o.notification_id "
            + "JOIN users u ON u.id=n.user_id WHERE n.tenant_id=?"
            + (statusFilter.isEmpty() ? "" : " AND o.status=?");
        String invitationBranch = "SELECT 'INVITATION' AS channel, i.id AS id, i.request_id AS request_id, "
            + "i.kind AS type, i.status AS status, i.attempts AS attempts, i.recipient_email AS recipient, "
            + "i.next_attempt AS next_attempt, i.sent_at AS sent_at, i.updated_at AS changed_at, i.last_error AS last_error "
            + "FROM signing_invitation_emails i WHERE i.tenant_id=?"
            + (statusFilter.isEmpty() ? "" : " AND i.status=?");
        StringBuilder sql = new StringBuilder("SELECT * FROM (");
        java.util.List<Object> args = new java.util.ArrayList<>();
        if (channelValue == null || channelValue.equals("NOTIFICATION")) {
            sql.append(notificationBranch);
            args.add(tenant);
            if (!statusFilter.isEmpty()) args.add(statusFilter);
        }
        if (channelValue == null) {
            sql.append(" UNION ALL ");
        }
        if (channelValue == null || channelValue.equals("INVITATION")) {
            sql.append(invitationBranch);
            args.add(tenant);
            if (!statusFilter.isEmpty()) args.add(statusFilter);
        }
        sql.append(") d ORDER BY changed_at DESC, id DESC LIMIT ").append(bounded);
        return db.query(sql.toString(),
            (rs, n) -> new DeliveryRow(rs.getString("channel"), rs.getLong("id"), rs.getLong("request_id"),
                rs.getString("type"), rs.getString("status"), rs.getInt("attempts"),
                ErrorSanitizer.maskEmail(rs.getString("recipient")), rs.getTimestamp("next_attempt"),
                rs.getTimestamp("sent_at"), rs.getTimestamp("changed_at"), rs.getString("last_error")),
            args.toArray());
    }

    @GetMapping("/notifications/{id}/attempts")
    public List<AttemptRow> notificationAttempts(@PathVariable long tenant, @PathVariable long id) {
        auth.requirePermission(current.requireCurrentUserId(), tenant, "EMAIL_DELIVERY_READ");
        requireNotificationOwned(tenant, id);
        return db.query(
            "SELECT attempt_number, started_at, outcome, error_summary FROM signing_email_attempts "
                + "WHERE notification_id=? ORDER BY attempt_number",
            (rs, n) -> new AttemptRow(rs.getInt("attempt_number"), rs.getTimestamp("started_at"),
                rs.getString("outcome"), rs.getString("error_summary")),
            id);
    }

    @GetMapping("/invitations/{id}/attempts")
    public List<AttemptRow> invitationAttempts(@PathVariable long tenant, @PathVariable long id) {
        auth.requirePermission(current.requireCurrentUserId(), tenant, "EMAIL_DELIVERY_READ");
        requireInvitationOwned(tenant, id);
        return db.query(
            "SELECT attempt_number, started_at, outcome, error_summary FROM signing_invitation_attempts "
                + "WHERE invitation_email_id=? ORDER BY attempt_number",
            (rs, n) -> new AttemptRow(rs.getInt("attempt_number"), rs.getTimestamp("started_at"),
                rs.getString("outcome"), rs.getString("error_summary")),
            id);
    }

    /** Grants one further attempt to a FAILED internal e-mail. Attempt numbering is preserved. */
    @PostMapping("/notifications/{id}/retry")
    public Map<String, Object> retryNotification(@PathVariable long tenant, @PathVariable long id) {
        auth.requirePermission(current.requireCurrentUserId(), tenant, "EMAIL_DELIVERY_MANAGE");
        requireNotificationOwned(tenant, id);
        int updated = db.update(
            "UPDATE signing_email_outbox o JOIN signing_notifications n ON n.id=o.notification_id "
                + "SET o.status='PENDING', o.next_attempt=CURRENT_TIMESTAMP(6), o.last_error=NULL "
                + "WHERE n.tenant_id=? AND o.notification_id=? AND o.status='FAILED'",
            tenant, id);
        if (updated != 1) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Only failed e-mails can be retried");
        }
        return Map.of("channel", "NOTIFICATION", "id", id, "status", "PENDING");
    }

    /**
     * Manual retry of a FAILED invitation. A new token is issued and queued (the failed row held no
     * usable token), and the retry is recorded against the failed row with the acting user.
     */
    @PostMapping("/invitations/{id}/retry")
    public Map<String, Object> retryInvitation(@PathVariable long tenant, @PathVariable long id) {
        long actor = current.requireCurrentUserId();
        auth.requirePermission(actor, tenant, "EMAIL_DELIVERY_MANAGE");
        requireInvitationOwned(tenant, id);
        invitations.retryFailed(tenant, id, actor);
        return Map.of("channel", "INVITATION", "id", id, "status", "QUEUED");
    }

    private void requireNotificationOwned(long tenant, long id) {
        Integer count = db.queryForObject(
            "SELECT COUNT(*) FROM signing_email_outbox o JOIN signing_notifications n ON n.id=o.notification_id "
                + "WHERE n.tenant_id=? AND o.notification_id=?", Integer.class, tenant, id);
        if (count == null || count == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "E-mail delivery not found");
        }
    }

    private void requireInvitationOwned(long tenant, long id) {
        Integer count = db.queryForObject(
            "SELECT COUNT(*) FROM signing_invitation_emails WHERE tenant_id=? AND id=?", Integer.class, tenant, id);
        if (count == null || count == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "E-mail delivery not found");
        }
    }
}
