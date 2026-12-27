package com.neotecx.neosign.webhook;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Transactional outbox writer. Called from inside business transactions: it only inserts
 * rows and never performs HTTP. Idempotent per (tenant, idempotency key).
 */
@Component
public class WebhookEventPublisher {

    private static final Set<String> ALLOWED_DATA_KEYS = Set.of(
        "requestId", "participantId", "documentId", "versionNumber", "action", "status"
    );

    private final JdbcTemplate db;
    private final ObjectMapper json;

    public WebhookEventPublisher(JdbcTemplate db, ObjectMapper json) {
        this.db = db;
        this.json = json;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void publish(long tenantId, String eventType, String idempotencyKey, Map<String, Object> data) {
        if (!WebhookEventTypes.ALL.contains(eventType)) {
            throw new IllegalArgumentException("Unsupported event type: " + eventType);
        }
        Integer matching = db.queryForObject(
            "SELECT COUNT(*) FROM webhook_subscriptions WHERE tenant_id=? AND active=TRUE AND FIND_IN_SET(?, event_filter) > 0",
            Integer.class, tenantId, eventType);
        if (matching == null || matching == 0) {
            return;
        }
        db.update(
            "INSERT INTO webhook_events(event_uuid,tenant_id,event_type,idempotency_key,payload,occurred_at) VALUES(?,?,?,?,?,?) "
                + "ON DUPLICATE KEY UPDATE id=webhook_events.id",
            UUID.randomUUID().toString(), tenantId, eventType, idempotencyKey, minimise(data),
            Timestamp.from(Instant.now()));
        Long eventId = db.queryForObject(
            "SELECT id FROM webhook_events WHERE tenant_id=? AND idempotency_key=?",
            Long.class, tenantId, idempotencyKey);
        db.update(
            "INSERT INTO webhook_deliveries(tenant_id,event_id,subscription_id) "
                + "SELECT s.tenant_id, ?, s.id FROM webhook_subscriptions s "
                + "WHERE s.tenant_id=? AND s.active=TRUE AND FIND_IN_SET(?, s.event_filter) > 0 "
                + "ON DUPLICATE KEY UPDATE id=webhook_deliveries.id",
            eventId, tenantId, eventType);
    }

    /** Payload minimisation: only whitelisted identifiers and status codes leave the system. */
    String minimise(Map<String, Object> data) {
        Map<String, Object> safe = new LinkedHashMap<>();
        if (data != null) {
            for (Map.Entry<String, Object> entry : data.entrySet()) {
                if (ALLOWED_DATA_KEYS.contains(entry.getKey()) && entry.getValue() != null) {
                    safe.put(entry.getKey(), entry.getValue());
                }
            }
        }
        try {
            return json.writeValueAsString(safe);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Webhook payload could not be serialised", ex);
        }
    }
}
