package com.neotecx.neosign.invitation;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.neotecx.neosign.crypto.SecretCipher;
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
 * Sends queued external invitation e-mails. Each row is re-checked against the current invitation
 * state immediately before sending, so a revoked, replaced, consumed, expired or otherwise
 * ineligible invitation is cancelled and never delivered. The token is decrypted only for the
 * duration of rendering and is removed from the row once the outcome is final.
 */
@Component
@ConditionalOnProperty(name = "neosign.email.enabled", havingValue = "true")
public class SigningInvitationEmailWorker {

    private static final Logger log = LoggerFactory.getLogger(SigningInvitationEmailWorker.class);


    // NeoSign reminder guard v1
    @org.springframework.beans.factory.annotation.Autowired
    private com.neotecx.neosign.email.SigningMailGate deliveryGate;

    private final JdbcTemplate db;
    private final JavaMailSender mail;
    private final SecretCipher cipher;
    private final String from;
    private final String publicUrl;
    private final int maxAttempts;
    private final long baseBackoffSeconds;
    private final long maxBackoffSeconds;
    private final long lockSeconds;
    private final int batchSize;

    public SigningInvitationEmailWorker(JdbcTemplate db, JavaMailSender mail, SecretCipher cipher,
            @Value("${neosign.email.from}") String from,
            @Value("${neosign.app.public-url}") String publicUrl,
            @Value("${neosign.email.max-attempts:6}") int maxAttempts,
            @Value("${neosign.email.base-backoff-seconds:60}") long baseBackoffSeconds,
            @Value("${neosign.email.max-backoff-seconds:3600}") long maxBackoffSeconds,
            @Value("${neosign.email.lock-seconds:300}") long lockSeconds,
            @Value("${neosign.email.batch-size:10}") int batchSize) {
        this.db = db;
        this.mail = mail;
        this.cipher = cipher;
        this.from = from;
        this.publicUrl = publicUrl.endsWith("/") ? publicUrl.substring(0, publicUrl.length() - 1) : publicUrl;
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
            "UPDATE signing_invitation_emails SET status='SENDING', attempts=attempts+1, lock_token=?, "
                + "locked_until=TIMESTAMPADD(SECOND, ?, CURRENT_TIMESTAMP(6)) "
                + "WHERE status='PENDING' AND next_attempt<=CURRENT_TIMESTAMP(6) "
                + "ORDER BY next_attempt LIMIT " + batchSize,
            token, lockSeconds);
        if (claimed == 0) {
            return;
        }
        List<Map<String, Object>> rows = db.queryForList(
            "SELECT id, attempts FROM signing_invitation_emails WHERE lock_token=? AND status='SENDING'", token);
        for (Map<String, Object> row : rows) {
            long id = ((Number) row.get("id")).longValue();
            int attempt = ((Number) row.get("attempts")).intValue();
            try {
                deliveryGate.deliver(true, id, token, () -> process(id, attempt, token));
            } catch (RuntimeException ex) {
                log.error("Invitation e-mail {} failed unexpectedly", id, ex.getClass().getSimpleName());
                fail(id, attempt, token, "Internal e-mail error");
            }
        }
    }

    void recoverInterrupted() {
        List<Map<String, Object>> stale = db.queryForList(
            "SELECT id, attempts FROM signing_invitation_emails WHERE status='SENDING' AND locked_until < CURRENT_TIMESTAMP(6)");
        for (Map<String, Object> row : stale) {
            long id = ((Number) row.get("id")).longValue();
            int attempt = ((Number) row.get("attempts")).intValue();
            int updated = db.update(
                "UPDATE signing_invitation_emails SET status='PENDING', lock_token=NULL, locked_until=NULL, "
                    + "last_error='Recovered after interrupted delivery' "
                    + "WHERE id=? AND status='SENDING' AND locked_until < CURRENT_TIMESTAMP(6)", id);
            if (updated == 1) {
                recordAttempt(id, attempt, "RECOVERED", "Recovered after interrupted delivery");
            }
        }
    }

    private void process(long id, int attempt, String token) {
        List<Map<String, Object>> rows = db.queryForList(
            "SELECT e.tenant_id, e.request_id, e.participant_id, e.invite_token_hash, e.kind, e.recipient_email, "
                + "e.token_ciphertext, r.title, r.status AS request_status, t.status AS tenant_status, "
                + "p.status AS participant_status, p.user_id, i.token_hash AS current_hash, i.revoked, i.consumed, "
                + "(i.expires_at <= CURRENT_TIMESTAMP(6)) AS expired "
                + "FROM signing_invitation_emails e "
                + "JOIN signing_requests r ON r.tenant_id=e.tenant_id AND r.id=e.request_id "
                + "JOIN tenants t ON t.id=e.tenant_id "
                + "JOIN signing_participants p ON p.id=e.participant_id "
                + "LEFT JOIN signing_guest_invites i ON i.participant_id=e.participant_id "
                + "WHERE e.id=? AND e.lock_token=?",
            id, token);
        if (rows.isEmpty()) {
            return;
        }
        Map<String, Object> row = rows.get(0);
        long tenantId = ((Number) row.get("tenant_id")).longValue();
        long participantId = ((Number) row.get("participant_id")).longValue();
        String queuedHash = (String) row.get("invite_token_hash");

        InvitationDeliveryPolicy.State state = new InvitationDeliveryPolicy.State(
            "ACTIVE".equals(row.get("tenant_status")),
            "SENT".equals(row.get("request_status")),
            row.get("current_hash") != null,
            (String) row.get("current_hash"),
            queuedHash,
            bool(row.get("revoked")),
            bool(row.get("consumed")),
            bool(row.get("expired")),
            row.get("user_id") == null,
            "READY".equals(row.get("participant_status")),
            row.get("token_ciphertext") != null);
        InvitationDeliveryPolicy.Decision decision = InvitationDeliveryPolicy.decide(state);
        if (!decision.deliver()) {
            cancel(id, attempt, token, decision.reason());
            return;
        }

        EmailTemplates.Email email;
        try {
            String raw = cipher.decrypt((String) row.get("token_ciphertext"),
                InvitationEmailService.aad(tenantId, participantId, queuedHash));
            java.net.URI signingBase = java.net.URI.create(publicUrl.trim());

            if (signingBase.getHost() == null
                    || signingBase.getUserInfo() != null
                    || !("https".equalsIgnoreCase(signingBase.getScheme())
                    || "http".equalsIgnoreCase(signingBase.getScheme()))) {
                throw new IllegalStateException("Invalid NeoSign public URL");
            }

            String signingOrigin = signingBase.getScheme()
                    + "://" + signingBase.getRawAuthority();

            String link = signingOrigin + "/guest-sign#" + raw;
            email = EmailTemplates.render(eventFor((String) row.get("kind")), (String) row.get("title"), link);
        } catch (IllegalStateException | IllegalArgumentException ex) {
            // Undecryptable payloads and configuration errors are terminal for this row.
            finalise(id, token, "FAILED", "Invitation could not be prepared", attempt, "FAILED");
            return;
        }
        try {
            MimeMessage message = mail.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
            helper.setFrom(from);
            helper.setTo((String) row.get("recipient_email"));
            helper.setSubject(email.subject());
            helper.setText(email.text(), email.html());
            mail.send(message);
        } catch (Exception ex) {
            log.warn("Invitation e-mail {} attempt {} failed: {}", id, attempt, ex.getClass().getSimpleName());
            fail(id, attempt, token, ex.getMessage());
            return;
        }
        int updated = db.update(
            "UPDATE signing_invitation_emails SET status='SENT', sent_at=CURRENT_TIMESTAMP(6), token_ciphertext=NULL, "
                + "last_error=NULL, lock_token=NULL, locked_until=NULL WHERE id=? AND lock_token=?", id, token);
        if (updated == 1) {
            recordAttempt(id, attempt, "SENT", null);
        }
    }

    private void cancel(long id, int attempt, String token, String reason) {
        if (finalise(id, token, "CANCELLED", reason, attempt, "CANCELLED")) {
            log.info("Invitation e-mail {} cancelled: {}", id, reason);
        }
    }

    private void fail(long id, int attempt, String token, String reason) {
        String clean = ErrorSanitizer.sanitize(reason);
        if (attempt >= maxAttempts) {
            finalise(id, token, "FAILED", clean, attempt, "FAILED");
            return;
        }
        long delay = RetryBackoff.delaySeconds(attempt, baseBackoffSeconds, maxBackoffSeconds,
            java.util.concurrent.ThreadLocalRandom.current().nextDouble());
        int updated = db.update(
            "UPDATE signing_invitation_emails SET status='PENDING', last_error=?, "
                + "next_attempt=TIMESTAMPADD(SECOND, ?, CURRENT_TIMESTAMP(6)), lock_token=NULL, locked_until=NULL "
                + "WHERE id=? AND lock_token=?",
            clean, delay, id, token);
        if (updated == 1) {
            recordAttempt(id, attempt, "FAILED", clean);
        }
    }

    /** Final outcome: removes the token payload in the same statement. */
    private boolean finalise(long id, String token, String status, String reason, int attempt, String outcome) {
        int updated = db.update(
            "UPDATE signing_invitation_emails SET status=?, token_ciphertext=NULL, last_error=?, "
                + "lock_token=NULL, locked_until=NULL WHERE id=? AND lock_token=?",
            status, ErrorSanitizer.sanitize(reason), id, token);
        if (updated == 1) {
            recordAttempt(id, attempt, outcome, reason);
            return true;
        }
        return false;
    }

    private void recordAttempt(long id, int attempt, String outcome, String error) {
        db.update("INSERT INTO signing_invitation_attempts(invitation_email_id,attempt_number,outcome,error_summary) "
                + "VALUES(?,?,?,?)",
            id, attempt, outcome, error == null ? null : ErrorSanitizer.sanitize(error));
    }

    static String eventFor(String kind) {
        return switch (kind) {
            case "RESEND" -> "INVITATION_RESEND";
            case "REMINDER" -> "INVITATION_REMINDER";
            default -> "INVITATION";
        };
    }

    private static boolean bool(Object value) {
        if (value instanceof Boolean b) {
            return b;
        }
        return value instanceof Number n && n.intValue() != 0;
    }
}
