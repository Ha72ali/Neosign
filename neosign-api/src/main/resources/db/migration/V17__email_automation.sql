-- NeoSign V17: e-mail delivery reliability, automatic external invitations, signing reminders.
--
-- Internal notifications keep using the V14 outbox (signing_email_outbox), extended here.
-- External invitations need a different key (no user/notification row exists for a guest), so
-- they have their own queue table, signing_invitation_emails. It uses the same retry, backoff,
-- sanitising and template primitives as the outbox.
--
-- Invitation token payloads are AES-256-GCM encrypted, bound to tenant, participant and token hash.
-- The ciphertext is removed as soon as the e-mail is SENT, or the row reaches a terminal state.
--
-- Delivery is at-least-once. A crash after SMTP acceptance but before the SENT update can cause a
-- duplicate e-mail when the row is recovered.

ALTER TABLE signing_email_outbox
    ADD COLUMN lock_token CHAR(36) NULL,
    ADD COLUMN locked_until TIMESTAMP(6) NULL,
    ADD COLUMN last_error VARCHAR(255) NULL,
    ADD COLUMN last_attempt_at TIMESTAMP(6) NULL,
    ADD INDEX idx_signing_email_outbox_recovery (status, locked_until);

CREATE TABLE signing_email_attempts (
    notification_id BIGINT NOT NULL,
    attempt_number INT NOT NULL,
    started_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    outcome VARCHAR(20) NOT NULL,
    error_summary VARCHAR(255) NULL,
    PRIMARY KEY (notification_id, attempt_number),
    FOREIGN KEY (notification_id) REFERENCES signing_email_outbox(notification_id),
    CHECK (outcome IN ('SENT', 'FAILED', 'SKIPPED', 'RECOVERED', 'RETRY_REQUESTED'))
);

-- Ready timestamp drives reminder scheduling. Existing READY rows are backfilled to "now".
ALTER TABLE signing_participants
    ADD COLUMN ready_at TIMESTAMP(6) NULL;

UPDATE signing_participants
SET ready_at = CURRENT_TIMESTAMP(6)
WHERE status = 'READY' AND ready_at IS NULL;

CREATE TABLE signing_invitation_emails (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    tenant_id BIGINT NOT NULL,
    request_id BIGINT NOT NULL,
    participant_id BIGINT NOT NULL,
    invite_token_hash CHAR(64) NOT NULL,
    kind VARCHAR(16) NOT NULL,
    recipient_email VARCHAR(254) NOT NULL,
    token_ciphertext VARCHAR(512) NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
    attempts INT NOT NULL DEFAULT 0,
    next_attempt TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    lock_token CHAR(36) NULL,
    locked_until TIMESTAMP(6) NULL,
    last_error VARCHAR(255) NULL,
    sent_at TIMESTAMP(6) NULL,
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    UNIQUE (tenant_id, id),
    FOREIGN KEY (tenant_id, request_id) REFERENCES signing_requests(tenant_id, id),
    FOREIGN KEY (participant_id) REFERENCES signing_participants(id),
    INDEX idx_signing_invitation_emails_due (status, next_attempt, locked_until),
    INDEX idx_signing_invitation_emails_participant (participant_id, status),
    CHECK (status IN ('PENDING', 'SENDING', 'SENT', 'FAILED', 'CANCELLED', 'SKIPPED')),
    CHECK (kind IN ('INVITATION', 'RESEND', 'REMINDER'))
);

CREATE TABLE signing_invitation_attempts (
    invitation_email_id BIGINT NOT NULL,
    attempt_number INT NOT NULL,
    started_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    outcome VARCHAR(20) NOT NULL,
    error_summary VARCHAR(255) NULL,
    PRIMARY KEY (invitation_email_id, attempt_number),
    FOREIGN KEY (invitation_email_id) REFERENCES signing_invitation_emails(id),
    CHECK (outcome IN ('SENT', 'FAILED', 'SKIPPED', 'CANCELLED', 'RECOVERED', 'RETRY_REQUESTED'))
);

-- Reminder bookkeeping per READY participant. Advanced with a conditional UPDATE so that
-- concurrent scheduler runs cannot send the same reminder twice.
CREATE TABLE signing_reminder_state (
    participant_id BIGINT NOT NULL PRIMARY KEY,
    tenant_id BIGINT NOT NULL,
    request_id BIGINT NOT NULL,
    reminders_sent INT NOT NULL DEFAULT 0,
    last_sent_at TIMESTAMP(6) NULL,
    FOREIGN KEY (participant_id) REFERENCES signing_participants(id),
    FOREIGN KEY (tenant_id, request_id) REFERENCES signing_requests(tenant_id, id),
    CHECK (reminders_sent >= 0)
);

INSERT INTO permissions (permission_code, description)
VALUES
    ('EMAIL_DELIVERY_READ', 'View e-mail delivery status and history'),
    ('EMAIL_DELIVERY_MANAGE', 'Retry failed e-mail deliveries and resend invitations')
ON DUPLICATE KEY UPDATE
    permission_code = permission_code;

INSERT IGNORE INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
CROSS JOIN permissions p
WHERE r.role_code = 'TENANT_ADMIN'
  AND p.permission_code IN ('EMAIL_DELIVERY_READ', 'EMAIL_DELIVERY_MANAGE');
