-- NeoSign V16: tenant-scoped webhook subsystem.
--
-- Signing secrets are stored encrypted (AES-256-GCM, external key NEOSIGN_ENCRYPTION_KEY).
-- They cannot be hashed because HMAC signing needs the raw secret server-side.
-- Plaintext secrets are returned exactly once, at creation or rotation.
--
-- Event rows are written inside the business transaction (transactional outbox).
-- Deliveries are performed asynchronously by WebhookDeliveryWorker.

INSERT INTO permissions (permission_code, description)
VALUES
    ('WEBHOOK_READ', 'View webhook subscriptions and delivery history'),
    ('WEBHOOK_MANAGE', 'Create, update, rotate and retry webhook subscriptions')
ON DUPLICATE KEY UPDATE
    permission_code = permission_code;

INSERT IGNORE INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
CROSS JOIN permissions p
WHERE r.role_code = 'TENANT_ADMIN'
  AND p.permission_code IN ('WEBHOOK_READ', 'WEBHOOK_MANAGE');

CREATE TABLE webhook_subscriptions (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    tenant_id BIGINT NOT NULL,
    name VARCHAR(120) NOT NULL,
    target_url VARCHAR(2048) NOT NULL,
    event_filter VARCHAR(500) NOT NULL,
    secret_ciphertext VARCHAR(512) NOT NULL,
    secret_hint CHAR(4) NOT NULL,
    secret_version INT NOT NULL DEFAULT 1,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_by BIGINT NOT NULL,
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    UNIQUE (tenant_id, id),
    FOREIGN KEY (tenant_id) REFERENCES tenants(id),
    FOREIGN KEY (created_by) REFERENCES users(id),
    INDEX idx_webhook_subscriptions_tenant_active (tenant_id, active)
);

CREATE TABLE webhook_events (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    event_uuid CHAR(36) NOT NULL,
    tenant_id BIGINT NOT NULL,
    event_type VARCHAR(48) NOT NULL,
    idempotency_key VARCHAR(160) NOT NULL,
    payload JSON NOT NULL,
    occurred_at TIMESTAMP(6) NOT NULL,
    UNIQUE (event_uuid),
    UNIQUE (tenant_id, idempotency_key),
    UNIQUE (tenant_id, id),
    FOREIGN KEY (tenant_id) REFERENCES tenants(id),
    INDEX idx_webhook_events_tenant_type (tenant_id, event_type)
);

CREATE TABLE webhook_deliveries (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    tenant_id BIGINT NOT NULL,
    event_id BIGINT NOT NULL,
    subscription_id BIGINT NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
    attempts INT NOT NULL DEFAULT 0,
    next_attempt_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    locked_until TIMESTAMP(6) NULL,
    lock_token CHAR(36) NULL,
    last_http_status INT NULL,
    last_error VARCHAR(255) NULL,
    delivered_at TIMESTAMP(6) NULL,
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    UNIQUE (event_id, subscription_id),
    UNIQUE (tenant_id, id),
    FOREIGN KEY (tenant_id, event_id) REFERENCES webhook_events(tenant_id, id),
    FOREIGN KEY (tenant_id, subscription_id) REFERENCES webhook_subscriptions(tenant_id, id),
    INDEX idx_webhook_deliveries_due (status, next_attempt_at, locked_until),
    INDEX idx_webhook_deliveries_tenant_status (tenant_id, status, id),
    CHECK (status IN ('PENDING', 'DELIVERED', 'FAILED'))
);

CREATE TABLE webhook_delivery_attempts (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    tenant_id BIGINT NOT NULL,
    delivery_id BIGINT NOT NULL,
    attempt_number INT NOT NULL,
    started_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    finished_at TIMESTAMP(6) NULL,
    outcome VARCHAR(20) NOT NULL,
    http_status INT NULL,
    error_summary VARCHAR(255) NULL,
    UNIQUE (delivery_id, attempt_number),
    FOREIGN KEY (tenant_id, delivery_id) REFERENCES webhook_deliveries(tenant_id, id),
    CHECK (outcome IN ('SUCCESS', 'HTTP_ERROR', 'TIMEOUT', 'BLOCKED', 'NETWORK_ERROR'))
);
