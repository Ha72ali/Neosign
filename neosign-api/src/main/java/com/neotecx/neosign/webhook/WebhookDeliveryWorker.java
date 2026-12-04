package com.neotecx.neosign.webhook;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.neotecx.neosign.crypto.SecretCipher;
import com.neotecx.neosign.delivery.ErrorSanitizer;
import com.neotecx.neosign.delivery.RetryBackoff;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Asynchronous webhook delivery. Runs outside any business transaction, so no database lock is
 * held during network I/O. Destinations are validated, then connected to by address only
 * ({@link PinnedHttpPoster}), so the host name is not resolved again after validation.
 *
 * <p>Concurrency: jobs are claimed with a UUID lock token and an expiry. Any worker can reclaim
 * an expired lock, which recovers interrupted deliveries. Completion updates are fenced on the
 * token, so a stale worker cannot overwrite a newer outcome.</p>
 *
 * <p>Delivery is at-least-once. Receivers must de-duplicate on the X-NeoSign-Event-Id header.</p>
 */
@Component
@ConditionalOnProperty(name = "neosign.webhooks.enabled", havingValue = "true")
public class WebhookDeliveryWorker {

    private static final Logger log = LoggerFactory.getLogger(WebhookDeliveryWorker.class);

    private final JdbcTemplate db;
    private final ObjectMapper json;
    private final SecretCipher cipher;
    private final WebhookUrlPolicy.HostResolver resolver;
    private final PinnedHttpPoster poster;
    private final WebhookProperties properties;

    public WebhookDeliveryWorker(JdbcTemplate db, ObjectMapper json, SecretCipher cipher,
            WebhookUrlPolicy.HostResolver resolver, PinnedHttpPoster poster, WebhookProperties properties) {
        this.db = db;
        this.json = json;
        this.cipher = cipher;
        this.resolver = resolver;
        this.poster = poster;
        this.properties = properties;
    }

    @Scheduled(fixedDelayString = "${neosign.webhooks.poll-interval-ms:5000}")
    public void deliverDue() {
        String token = UUID.randomUUID().toString();
        int claimed = db.update(
            "UPDATE webhook_deliveries SET lock_token=?, locked_until=TIMESTAMPADD(SECOND, ?, CURRENT_TIMESTAMP(6)), "
                + "attempts=attempts+1 "
                + "WHERE status='PENDING' AND next_attempt_at<=CURRENT_TIMESTAMP(6) "
                + "AND (locked_until IS NULL OR locked_until<CURRENT_TIMESTAMP(6)) "
                + "ORDER BY next_attempt_at, id LIMIT " + Math.max(1, properties.batchSize()),
            token, properties.lockSeconds());
        if (claimed == 0) {
            return;
        }
        List<Map<String, Object>> jobs = db.queryForList(
            "SELECT id, attempts FROM webhook_deliveries WHERE lock_token=? AND status='PENDING'", token);
        for (Map<String, Object> job : jobs) {
            long deliveryId = ((Number) job.get("id")).longValue();
            int attempt = ((Number) job.get("attempts")).intValue();
            try {
                deliverOne(deliveryId, attempt, token);
            } catch (RuntimeException ex) {
                log.error("Webhook delivery {} failed unexpectedly", deliveryId, ex);
                finishFailure(deliveryId, token, attempt, "Internal delivery error", null, "NETWORK_ERROR", null);
            }
        }
    }

    private void deliverOne(long deliveryId, int attempt, String token) {
        List<Map<String, Object>> rows = db.queryForList(
            "SELECT d.tenant_id, e.event_uuid, e.event_type, e.payload, e.occurred_at, "
                + "s.target_url, s.secret_ciphertext, s.active "
                + "FROM webhook_deliveries d "
                + "JOIN webhook_events e ON e.tenant_id=d.tenant_id AND e.id=d.event_id "
                + "JOIN webhook_subscriptions s ON s.tenant_id=d.tenant_id AND s.id=d.subscription_id "
                + "WHERE d.id=? AND d.lock_token=?", deliveryId, token);
        if (rows.isEmpty()) {
            log.warn("Webhook delivery {} lost its lock before delivery", deliveryId);
            return;
        }
        Map<String, Object> row = rows.get(0);
        long tenantId = ((Number) row.get("tenant_id")).longValue();
        if (!Boolean.TRUE.equals(row.get("active"))) {
            finishFailure(deliveryId, token, attempt, "Subscription is inactive", null, null, null);
            return;
        }
        Instant started = Instant.now();
        String eventUuid = (String) row.get("event_uuid");
        String eventType = (String) row.get("event_type");

        byte[] body;
        String secret;
        try {
            Timestamp occurred = (Timestamp) row.get("occurred_at");
            Map<String, Object> envelope = new LinkedHashMap<>();
            envelope.put("id", eventUuid);
            envelope.put("type", eventType);
            envelope.put("tenantId", tenantId);
            envelope.put("occurredAt", occurred.toInstant().toString());
            envelope.put("data", json.readTree((String) row.get("payload")));
            body = json.writeValueAsBytes(envelope);
            secret = cipher.decrypt((String) row.get("secret_ciphertext"), "webhook-secret:tenant:" + tenantId);
        } catch (Exception ex) {
            finishFailure(deliveryId, token, attempt, "Payload preparation failed", null, "NETWORK_ERROR", started);
            return;
        }

        WebhookUrlPolicy.ResolvedTarget target;
        try {
            target = WebhookUrlPolicy.validate((String) row.get("target_url"), properties.allowHttp(), resolver);
        } catch (WebhookUrlPolicy.UnsafeDestinationException ex) {
            finishFailure(deliveryId, token, attempt, ex.getMessage(), null, "BLOCKED", started);
            return;
        }

        long timestamp = Instant.now().getEpochSecond();
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("Content-Type", "application/json; charset=utf-8");
        headers.put("User-Agent", "NeoSign-Webhook/1.0");
        headers.put("X-NeoSign-Event-Id", eventUuid);
        headers.put("X-NeoSign-Event-Type", eventType);
        headers.put("X-NeoSign-Timestamp", Long.toString(timestamp));
        headers.put(WebhookSigner.HEADER, WebhookSigner.signatureHeader(secret, timestamp, body));
        try {
            PinnedHttpPoster.Result result = poster.post(target, headers, body);
            int status = result.statusCode();
            if (status >= 200 && status < 300) {
                finishSuccess(deliveryId, token, attempt, status, started);
            } else {
                finishFailure(deliveryId, token, attempt, "Receiver responded with HTTP " + status, status,
                    "HTTP_ERROR", started);
            }
        } catch (PinnedHttpPoster.TransportException ex) {
            finishFailure(deliveryId, token, attempt, ex.getMessage(), null, ex.outcome(), started);
        }
    }

    private void finishSuccess(long deliveryId, String token, int attempt, int status, Instant started) {
        recordAttempt(deliveryId, attempt, started, "SUCCESS", status, null);
        int updated = db.update(
            "UPDATE webhook_deliveries SET status='DELIVERED', delivered_at=CURRENT_TIMESTAMP(6), last_http_status=?, "
                + "last_error=NULL, lock_token=NULL, locked_until=NULL WHERE id=? AND lock_token=?",
            status, deliveryId, token);
        if (updated != 1) {
            log.warn("Webhook delivery {} outcome not recorded: lock was lost", deliveryId);
        }
    }

    private void finishFailure(long deliveryId, String token, int attempt, String reason, Integer status,
            String outcome, Instant started) {
        if (outcome != null) {
            recordAttempt(deliveryId, attempt, started == null ? Instant.now() : started, outcome, status, reason);
        }
        boolean terminal = attempt >= properties.maxAttempts();
        long delay = RetryBackoff.delaySeconds(attempt, properties.baseBackoffSeconds(),
            properties.maxBackoffSeconds(), ThreadLocalRandom.current().nextDouble());
        int updated = db.update(
            "UPDATE webhook_deliveries SET status=?, last_http_status=?, last_error=?, "
                + "next_attempt_at=TIMESTAMPADD(SECOND, ?, CURRENT_TIMESTAMP(6)), lock_token=NULL, locked_until=NULL "
                + "WHERE id=? AND lock_token=?",
            terminal ? "FAILED" : "PENDING", status, ErrorSanitizer.sanitize(reason), delay, deliveryId, token);
        if (updated != 1) {
            log.warn("Webhook delivery {} failure not recorded: lock was lost", deliveryId);
        }
    }

    private void recordAttempt(long deliveryId, int attempt, Instant started, String outcome, Integer status,
            String error) {
        Long tenantId = db.queryForObject("SELECT tenant_id FROM webhook_deliveries WHERE id=?", Long.class, deliveryId);
        db.update(
            "INSERT INTO webhook_delivery_attempts(tenant_id,delivery_id,attempt_number,started_at,finished_at,outcome,"
                + "http_status,error_summary) VALUES(?,?,?,?,CURRENT_TIMESTAMP(6),?,?,?)",
            tenantId, deliveryId, attempt, Timestamp.from(started), outcome, status,
            error == null ? null : ErrorSanitizer.sanitize(error));
    }
}
