package com.neotecx.neosign.invitation;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Set;

import com.neotecx.neosign.crypto.SecretCipher;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Issues external invitation tokens and queues the matching e-mail.
 *
 * <p>Only the SHA-256 hash of a token is kept in signing_guest_invites (V15). The raw token exists
 * in memory and, while an e-mail is queued, as an AES-GCM ciphertext in signing_invitation_emails.
 * Issuing a new token replaces the previous one, which invalidates older links and cancels queued
 * e-mails that carry them.</p>
 */
@Service
public class InvitationEmailService {

    public static final Set<String> KINDS = Set.of("INVITATION", "RESEND", "REMINDER");

    private static final SecureRandom RANDOM = new SecureRandom();

    private final JdbcTemplate db;
    private final SecretCipher cipher;
    private final boolean emailEnabled;

    public InvitationEmailService(JdbcTemplate db, SecretCipher cipher,
            @Value("${neosign.email.enabled:false}") boolean emailEnabled) {
        this.db = db;
        this.cipher = cipher;
        this.emailEnabled = emailEnabled;
    }

    public boolean emailEnabled() {
        return emailEnabled;
    }

    /**
     * Generates a token, replaces the previous one, and queues an e-mail when e-mail is enabled.
     * The returned raw token must not be logged. It is returned only for the legacy issue endpoint.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public String issueToken(long tenantId, long requestId, long participantId, String kind) {
        if (!KINDS.contains(kind)) {
            throw new IllegalArgumentException("Unsupported invitation kind");
        }

        // NeoSign reminder guard v1
        var activeRequest = db.queryForList(
            "SELECT id FROM signing_requests WHERE tenant_id=? AND id=? "
                + "AND status='SENT' FOR UPDATE",
            tenantId, requestId);

        var activeParticipant = activeRequest.isEmpty()
            ? java.util.List.of()
            : db.queryForList(
                "SELECT id FROM signing_participants WHERE id=? "
                    + "AND tenant_id=? AND request_id=? "
                    + "AND user_id IS NULL AND status='READY' FOR UPDATE",
                participantId, tenantId, requestId);

        if (activeParticipant.isEmpty()) {
            throw new ResponseStatusException(
                HttpStatus.CONFLICT,
                "Recipient can no longer receive a signing invitation");
        }

        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        String hash = sha256Hex(token);

        db.update("INSERT INTO signing_guest_invites(participant_id,token_hash,expires_at) "
                + "VALUES(?,?,CURRENT_TIMESTAMP + INTERVAL 48 HOUR) "
                + "ON DUPLICATE KEY UPDATE token_hash=VALUES(token_hash),expires_at=VALUES(expires_at),revoked=FALSE,consumed=FALSE",
            participantId, hash);

        if (emailEnabled) {
            if (!cipher.isConfigured()) {
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Invitation e-mail requires NEOSIGN_ENCRYPTION_KEY to be configured");
            }
            String recipient = db.queryForObject(
                "SELECT guest_email FROM signing_participants WHERE tenant_id=? AND request_id=? AND id=? AND user_id IS NULL",
                String.class, tenantId, requestId, participantId);
            cancelPending(participantId, "Superseded by a newer invitation");
            db.update("INSERT INTO signing_invitation_emails(tenant_id,request_id,participant_id,invite_token_hash,kind,"
                    + "recipient_email,token_ciphertext) VALUES(?,?,?,?,?,?,?)",
                tenantId, requestId, participantId, hash, kind, recipient,
                cipher.encrypt(token, aad(tenantId, participantId, hash)));
        }
        return token;
    }

    /** Cancels queued e-mails for a participant and removes their token payloads. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void cancelPending(long participantId, String reason) {
        db.update("UPDATE signing_invitation_emails SET status='CANCELLED', token_ciphertext=NULL, lock_token=NULL, "
                + "locked_until=NULL, last_error=? WHERE participant_id=? AND status='PENDING'",
            reason, participantId);
    }

    /** Explicit resend (creator action). Replaces the previous link. */
    @Transactional
    public String resend(long tenantId, long requestId, long participantId) {
        requireEmailEnabled();
        return issueToken(tenantId, requestId, participantId, "RESEND");
    }

    /**
     * Manual retry of a FAILED invitation e-mail. Failed rows no longer hold a token, so the retry
     * issues a fresh one. The retry is recorded in the failed row's attempt history with the actor.
     */
    @Transactional
    public void retryFailed(long tenantId, long emailId, long actorUserId) {
        requireEmailEnabled();
        var rows = db.queryForList(
            "SELECT request_id, participant_id, status FROM signing_invitation_emails WHERE tenant_id=? AND id=?",
            tenantId, emailId);
        if (rows.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "E-mail delivery not found");
        }
        if (!"FAILED".equals(rows.get(0).get("status"))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Only failed e-mails can be retried");
        }
        long requestId = ((Number) rows.get(0).get("request_id")).longValue();
        long participantId = ((Number) rows.get(0).get("participant_id")).longValue();
        Integer eligible = db.queryForObject(
            "SELECT COUNT(*) FROM signing_participants p "
                + "JOIN signing_requests r ON r.tenant_id=p.tenant_id AND r.id=p.request_id "
                + "JOIN tenants t ON t.id=p.tenant_id "
                + "WHERE p.id=? AND p.tenant_id=? AND p.request_id=? AND p.status='READY' AND p.user_id IS NULL "
                + "AND r.status='SENT' AND t.status='ACTIVE'",
            Integer.class, participantId, tenantId, requestId);
        if (eligible == null || eligible == 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Participant can no longer receive an invitation");
        }
        Integer maxAttempt = db.queryForObject(
            "SELECT COALESCE(MAX(attempt_number), 0) FROM signing_invitation_attempts WHERE invitation_email_id=?",
            Integer.class, emailId);
        db.update("INSERT INTO signing_invitation_attempts(invitation_email_id,attempt_number,outcome,error_summary) "
                + "VALUES(?,?,'RETRY_REQUESTED',?)",
            emailId, (maxAttempt == null ? 0 : maxAttempt) + 1, "Manual retry requested by user " + actorUserId);
        issueToken(tenantId, requestId, participantId, "RESEND");
    }

    private void requireEmailEnabled() {
        if (!emailEnabled) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Invitation e-mail delivery is not enabled");
        }
    }

    static String aad(long tenantId, long participantId, String tokenHash) {
        return "invitation-email:" + tenantId + ":" + participantId + ":" + tokenHash;
    }

    static String sha256Hex(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }
}
