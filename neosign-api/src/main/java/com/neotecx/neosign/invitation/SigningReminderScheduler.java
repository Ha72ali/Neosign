package com.neotecx.neosign.invitation;

import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Sends signing reminders to READY participants who have not acted for the configured interval.
 *
 * <p>Each reminder is committed in its own transaction. The reminder counter advances with a
 * conditional UPDATE (reminders_sent must still equal the value read), so overlapping scheduler
 * runs or nodes cannot send the same reminder twice. Internal recipients get an in-app notification
 * and an outbox e-mail. External recipients get a fresh invitation link (REMINDER kind), which
 * replaces the previous link.</p>
 */
@Component
@ConditionalOnProperty(name = "neosign.reminders.enabled", havingValue = "true")
public class SigningReminderScheduler {

    private static final Logger log = LoggerFactory.getLogger(SigningReminderScheduler.class);
    private static final int MAX_CANDIDATES = 100;

    private final JdbcTemplate db;
    private final TransactionTemplate tx;
    private final InvitationEmailService invitations;
    private final boolean emailEnabled;
    private final int intervalHours;
    private final int maxReminders;

    public SigningReminderScheduler(JdbcTemplate db, PlatformTransactionManager transactionManager,
            InvitationEmailService invitations,
            @Value("${neosign.email.enabled:false}") boolean emailEnabled,
            @Value("${neosign.reminders.interval-hours:48}") int intervalHours,
            @Value("${neosign.reminders.max-reminders:3}") int maxReminders) {
        this.db = db;
        this.tx = new TransactionTemplate(transactionManager);
        this.invitations = invitations;
        this.emailEnabled = emailEnabled;
        this.intervalHours = Math.max(1, intervalHours);
        this.maxReminders = Math.min(9, Math.max(1, maxReminders));
    }

    @Scheduled(fixedDelayString = "${neosign.reminders.poll-interval-ms:900000}")
    public void sendDueReminders() {
        if (!emailEnabled) {
            return;
        }
        List<Map<String, Object>> candidates = db.queryForList(
            "SELECT p.id, p.tenant_id, p.request_id, p.user_id, COALESCE(s.reminders_sent, 0) AS sent "
                + "FROM signing_participants p "
                + "JOIN signing_requests r ON r.tenant_id=p.tenant_id AND r.id=p.request_id "
                + "JOIN tenants t ON t.id=p.tenant_id "
                + "LEFT JOIN signing_reminder_state s ON s.participant_id=p.id "
                + "WHERE p.status='READY' AND r.status='SENT' AND t.status='ACTIVE' "
                + "AND COALESCE(s.reminders_sent, 0) < ? "
                + "AND COALESCE(s.last_sent_at, p.ready_at) IS NOT NULL "
                + "AND COALESCE(s.last_sent_at, p.ready_at) <= TIMESTAMPADD(HOUR, -?, CURRENT_TIMESTAMP(6)) "
                + "ORDER BY COALESCE(s.last_sent_at, p.ready_at) LIMIT " + MAX_CANDIDATES,
            maxReminders, intervalHours);
        for (Map<String, Object> candidate : candidates) {
            try {
                tx.executeWithoutResult(status -> remind(candidate));
            } catch (RuntimeException ex) {
                log.warn("Reminder for participant {} failed: {}", candidate.get("id"), ex.getClass().getSimpleName());
            }
        }
    }

    private void remind(Map<String, Object> candidate) {
        long participantId = ((Number) candidate.get("id")).longValue();
        long tenantId = ((Number) candidate.get("tenant_id")).longValue();
        long requestId = ((Number) candidate.get("request_id")).longValue();
        int sent = ((Number) candidate.get("sent")).intValue();
        Object userId = candidate.get("user_id");

        // NeoSign reminder guard v1
        var activeRequest = db.queryForList(
            "SELECT id FROM signing_requests WHERE tenant_id=? AND id=? "
                + "AND status='SENT' FOR UPDATE",
            tenantId, requestId);

        if (activeRequest.isEmpty()) {
            return;
        }

        var activeParticipant = db.queryForList(
            "SELECT id FROM signing_participants WHERE id=? AND tenant_id=? "
                + "AND request_id=? AND status='READY' FOR UPDATE",
            participantId, tenantId, requestId);

        if (activeParticipant.isEmpty()) {
            return;
        }


        db.update("INSERT IGNORE INTO signing_reminder_state(participant_id,tenant_id,request_id,reminders_sent) "
            + "VALUES(?,?,?,0)", participantId, tenantId, requestId);
        int next = sent + 1;
        int claimed = db.update(
            "UPDATE signing_reminder_state SET reminders_sent=?, last_sent_at=CURRENT_TIMESTAMP(6) "
                + "WHERE participant_id=? AND reminders_sent=? "
                + "AND (last_sent_at IS NULL OR last_sent_at <= TIMESTAMPADD(HOUR, -?, CURRENT_TIMESTAMP(6)))",
            next, participantId, sent, intervalHours);
        if (claimed != 1) {
            return;
        }
        if (userId != null) {
            long uid = ((Number) userId).longValue();
            String eventType = "REMIND_" + next;
            db.update("INSERT INTO signing_notifications(tenant_id,request_id,user_id,event_type) VALUES(?,?,?,?) "
                + "ON DUPLICATE KEY UPDATE id=id", tenantId, requestId, uid, eventType);
            db.update("INSERT INTO signing_email_outbox(notification_id) SELECT id FROM signing_notifications "
                + "WHERE tenant_id=? AND request_id=? AND user_id=? AND event_type=? "
                + "ON DUPLICATE KEY UPDATE notification_id=notification_id",
                tenantId, requestId, uid, eventType);
        } else {
            invitations.issueToken(tenantId, requestId, participantId, "REMINDER");
        }
    }
}
