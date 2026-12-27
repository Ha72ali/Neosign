package com.neotecx.neosign.document;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.neotecx.neosign.delivery.ErrorSanitizer;
import com.neotecx.neosign.delivery.RetryBackoff;
import com.neotecx.neosign.email.EmailTemplates;
import jakarta.mail.internet.MimeMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Delivers queued internal notifications from the V14 outbox (extended by V17).
 *
 * <p>Flow: recover stale SENDING rows, claim a batch with a lock token, render multipart HTML and
 * text, send via SMTP, then record the outcome fenced on the lock token. Failures back off
 * exponentially with jitter and become FAILED after the configured maximum. Every attempt is
 * recorded in signing_email_attempts. Delivery is at-least-once.</p>
 */
@Component
@ConditionalOnProperty(name = "neosign.email.enabled", havingValue = "true")
public class SigningEmailWorker {

    private static final Logger log = LoggerFactory.getLogger(SigningEmailWorker.class);


    // NeoSign reminder guard v1
    @org.springframework.beans.factory.annotation.Autowired
    private com.neotecx.neosign.email.SigningMailGate deliveryGate;

    private final JdbcTemplate db;
    private final JavaMailSender mail;
    private final String from;
    private final String workspaceLink;
    private final int maxAttempts;
    private final long baseBackoffSeconds;
    private final long maxBackoffSeconds;
    private final long lockSeconds;
    private final int batchSize;

    public SigningEmailWorker(JdbcTemplate db, JavaMailSender mail,
            @Value("${neosign.email.from}") String from,
            @Value("${neosign.app.public-url}") String publicUrl,
            @Value("${neosign.email.max-attempts:6}") int maxAttempts,
            @Value("${neosign.email.base-backoff-seconds:60}") long baseBackoffSeconds,
            @Value("${neosign.email.max-backoff-seconds:3600}") long maxBackoffSeconds,
            @Value("${neosign.email.lock-seconds:300}") long lockSeconds,
            @Value("${neosign.email.batch-size:10}") int batchSize) {
        this.db = db;
        this.mail = mail;
        this.from = from;
        this.workspaceLink = (publicUrl.endsWith("/") ? publicUrl.substring(0, publicUrl.length() - 1) : publicUrl)
            + "/workspace";
        this.maxAttempts = Math.max(1, maxAttempts);
        this.baseBackoffSeconds = Math.max(1, baseBackoffSeconds);
        this.maxBackoffSeconds = Math.max(this.baseBackoffSeconds, maxBackoffSeconds);
        this.lockSeconds = Math.max(60, lockSeconds);
        this.batchSize = Math.max(1, batchSize);
    }

    @Scheduled(fixedDelayString = "${neosign.email.poll-interval-ms:5000}")
    public void deliver() {
        recoverInterrupted();
        String token = UUID.randomUUID().toString();
        int claimed = db.update(
            "UPDATE signing_email_outbox SET status='SENDING', attempts=attempts+1, lock_token=?, "
                + "locked_until=TIMESTAMPADD(SECOND, ?, CURRENT_TIMESTAMP(6)), last_attempt_at=CURRENT_TIMESTAMP(6) "
                + "WHERE status='PENDING' AND next_attempt<=CURRENT_TIMESTAMP(6) "
                + "ORDER BY next_attempt LIMIT " + batchSize,
            token, lockSeconds);
        if (claimed == 0) {
            return;
        }
        List<Map<String, Object>> rows = db.queryForList(
            "SELECT notification_id, attempts FROM signing_email_outbox WHERE lock_token=? AND status='SENDING'", token);
        for (Map<String, Object> row : rows) {
            long id = ((Number) row.get("notification_id")).longValue();
            int attempt = ((Number) row.get("attempts")).intValue();
            try {
                deliveryGate.deliver(false, id, token, () -> processOne(id, attempt, token));
            } catch (RuntimeException ex) {
                log.error("Signing e-mail {} failed unexpectedly", id, ex.getClass().getSimpleName());
                fail(id, attempt, token, "Internal e-mail error");
            }
        }
    }

    /** Requeues rows whose worker stopped while they were SENDING. */
    void recoverInterrupted() {
        List<Map<String, Object>> stale = db.queryForList(
            "SELECT notification_id, attempts FROM signing_email_outbox "
                + "WHERE status='SENDING' AND locked_until < CURRENT_TIMESTAMP(6)");
        for (Map<String, Object> row : stale) {
            long id = ((Number) row.get("notification_id")).longValue();
            int attempt = ((Number) row.get("attempts")).intValue();
            int updated = db.update(
                "UPDATE signing_email_outbox SET status='PENDING', lock_token=NULL, locked_until=NULL, "
                    + "last_error='Recovered after interrupted delivery' "
                    + "WHERE notification_id=? AND status='SENDING' AND locked_until < CURRENT_TIMESTAMP(6)", id);
            if (updated == 1) {
                recordAttempt(id, attempt, "RECOVERED", "Recovered after interrupted delivery");
                log.warn("Recovered interrupted signing e-mail {}", id);
            }
        }
    }

    private void processOne(long id, int attempt, String token) {
        List<Map<String, Object>> rows = db.queryForList(
            "SELECT u.email, n.event_type, r.title FROM signing_notifications n "
                + "JOIN users u ON u.id=n.user_id "
                + "JOIN tenant_memberships m ON m.user_id=u.id AND m.tenant_id=n.tenant_id "
                + "JOIN tenants t ON t.id=n.tenant_id "
                + "JOIN signing_requests r ON r.id=n.request_id AND r.tenant_id=n.tenant_id "
                + "WHERE n.id=? AND u.status='ACTIVE' AND m.status='ACTIVE' AND t.status='ACTIVE' "
                + "AND ((n.event_type NOT IN ('SIGN_READY','APPROVE_READY') AND n.event_type NOT LIKE 'REMIND%') "
                + "OR (r.status='SENT' AND EXISTS(SELECT 1 FROM signing_participants p "
                + "WHERE p.tenant_id=n.tenant_id AND p.request_id=n.request_id AND p.user_id=n.user_id AND p.status='READY')))",
            id);
        if (rows.isEmpty()) {
            skip(id, attempt, token, "No eligible recipient");
            return;
        }
        Map<String, Object> recipient = rows.get(0);
        EmailTemplates.Email email;
        try {
            email = EmailTemplates.render((String) recipient.get("event_type"), (String) recipient.get("title"),
                workspaceLink);
        } catch (IllegalArgumentException ex) {
            skip(id, attempt, token, "Unsupported notification type");
            return;
        }
        try {
            MimeMessage message = mail.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
            helper.setFrom(from);
            helper.setTo((String) recipient.get("email"));
            helper.setSubject(email.subject());
            helper.setText(email.text(), email.html());
            if ("COMPLETED".equals(recipient.get("event_type"))) {
                byte[] bytes = db.queryForObject(
                    "SELECT o.pdf_bytes FROM signing_notifications n JOIN signing_requests r "
                    + "ON r.tenant_id=n.tenant_id AND r.id=n.request_id AND r.created_by=n.user_id "
                    + "JOIN signing_outputs o ON o.tenant_id=r.tenant_id AND o.request_id=r.id "
                    + "WHERE n.id=? AND r.status='COMPLETED' AND SHA2(o.pdf_bytes,256)=o.sha256",
                    byte[].class, id);
                helper.addAttachment("completed.pdf", new org.springframework.core.io.ByteArrayResource(bytes), "application/pdf");
            }
            mail.send(message);
        } catch (Exception ex) {
            log.warn("Signing e-mail {} attempt {} failed: {}", id, attempt, ex.getClass().getSimpleName());
            fail(id, attempt, token, ex.getMessage());
            return;
        }
        int updated = db.update(
            "UPDATE signing_email_outbox SET status='SENT', sent_at=CURRENT_TIMESTAMP(6), last_error=NULL, "
                + "lock_token=NULL, locked_until=NULL WHERE notification_id=? AND lock_token=?", id, token);
        if (updated == 1) {
            recordAttempt(id, attempt, "SENT", null);
        } else {
            log.warn("Signing e-mail {} sent but outcome not recorded: lock lost", id);
        }
    }

    private void skip(long id, int attempt, String token, String reason) {
        int updated = db.update(
            "UPDATE signing_email_outbox SET status='SKIPPED', last_error=?, lock_token=NULL, locked_until=NULL "
                + "WHERE notification_id=? AND lock_token=?", reason, id, token);
        if (updated == 1) {
            recordAttempt(id, attempt, "SKIPPED", reason);
        }
    }

    private void fail(long id, int attempt, String token, String reason) {
        String clean = ErrorSanitizer.sanitize(reason);
        boolean terminal = attempt >= maxAttempts;
        long delay = RetryBackoff.delaySeconds(attempt, baseBackoffSeconds, maxBackoffSeconds,
            java.util.concurrent.ThreadLocalRandom.current().nextDouble());
        int updated = db.update(
            "UPDATE signing_email_outbox SET status=?, last_error=?, last_attempt_at=CURRENT_TIMESTAMP(6), "
                + "next_attempt=TIMESTAMPADD(SECOND, ?, CURRENT_TIMESTAMP(6)), lock_token=NULL, locked_until=NULL "
                + "WHERE notification_id=? AND lock_token=?",
            terminal ? "FAILED" : "PENDING", clean, delay, id, token);
        if (updated == 1) {
            recordAttempt(id, attempt, "FAILED", clean);
        }
    }

    private void recordAttempt(long id, int attempt, String outcome, String error) {
        db.update(
            "INSERT INTO signing_email_attempts(notification_id,attempt_number,outcome,error_summary) VALUES(?,?,?,?)",
            id, attempt, outcome, error == null ? null : ErrorSanitizer.sanitize(error));
    }
}
