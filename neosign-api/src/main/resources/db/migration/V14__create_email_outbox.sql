CREATE TABLE signing_email_outbox (
 notification_id BIGINT PRIMARY KEY,
 status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
 attempts INT NOT NULL DEFAULT 0,
 next_attempt TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
 sent_at TIMESTAMP(6) NULL,
 FOREIGN KEY(notification_id) REFERENCES signing_notifications(id),
 INDEX(status,next_attempt),
 CHECK(status IN ('PENDING','SENDING','SENT','FAILED','SKIPPED'))
);