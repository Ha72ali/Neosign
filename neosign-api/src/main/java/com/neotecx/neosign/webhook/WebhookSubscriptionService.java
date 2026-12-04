package com.neotecx.neosign.webhook;

import com.neotecx.neosign.crypto.SecretCipher;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import com.neotecx.neosign.security.CurrentUserService;
import com.neotecx.neosign.security.TenantAuthorizationService;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Tenant-scoped webhook subscription management. Every method checks WEBHOOK_READ or WEBHOOK_MANAGE. */
@Service
public class WebhookSubscriptionService {

    private static final String SECRET_CONTEXT_PREFIX = "webhook-secret:tenant:";
    private static final int MAX_NAME = 120;
    private static final int MAX_DELIVERY_PAGE = 200;

    public record SubscriptionView(long id, String name, String targetUrl, List<String> eventTypes,
            boolean active, String secretHint, int secretVersion, Timestamp createdAt, Timestamp updatedAt) {
    }

    /** The only response that carries a plaintext secret. It is never retrievable afterwards. */
    public record SubscriptionWithSecret(SubscriptionView subscription, String secret) {
    }

    public record DeliveryView(long id, long subscriptionId, String eventUuid, String eventType, String status,
            int attempts, Integer lastHttpStatus, String lastError, Timestamp nextAttemptAt, Timestamp deliveredAt,
            Timestamp createdAt) {
    }

    public record SubscriptionRequest(String name, String targetUrl, List<String> eventTypes) {
    }

    private final JdbcTemplate db;
    private final TenantAuthorizationService auth;
    private final CurrentUserService current;
    private final SecretCipher cipher;
    private final WebhookUrlPolicy.HostResolver resolver;
    private final WebhookProperties properties;

    public WebhookSubscriptionService(JdbcTemplate db, TenantAuthorizationService auth, CurrentUserService current,
            SecretCipher cipher, WebhookUrlPolicy.HostResolver resolver, WebhookProperties properties) {
        this.db = db;
        this.auth = auth;
        this.current = current;
        this.cipher = cipher;
        this.resolver = resolver;
        this.properties = properties;
    }

    @Transactional(readOnly = true)
    public List<SubscriptionView> list(long tenantId) {
        requireRead(tenantId);
        return db.query(
            "SELECT id,name,target_url,event_filter,active,secret_hint,secret_version,created_at,updated_at "
                + "FROM webhook_subscriptions WHERE tenant_id=? ORDER BY id DESC LIMIT 200",
            (rs, n) -> view(rs.getLong("id"), rs.getString("name"), rs.getString("target_url"),
                rs.getString("event_filter"), rs.getBoolean("active"), rs.getString("secret_hint"),
                rs.getInt("secret_version"), rs.getTimestamp("created_at"), rs.getTimestamp("updated_at")),
            tenantId);
    }

    @Transactional
    public SubscriptionWithSecret create(long tenantId, SubscriptionRequest request) {
        long userId = requireManage(tenantId);
        requireCipher();
        String name = validateName(request.name());
        String url = validateUrl(request.targetUrl());
        String filter = WebhookEventTypes.normalizeFilter(request.eventTypes());
        String secret = SecretCipher.generateSecret();
        GeneratedKeyHolder key = new GeneratedKeyHolder();
        db.update(conn -> {
            var ps = conn.prepareStatement(
                "INSERT INTO webhook_subscriptions(tenant_id,name,target_url,event_filter,secret_ciphertext,secret_hint,created_by) "
                    + "VALUES(?,?,?,?,?,?,?)", java.sql.Statement.RETURN_GENERATED_KEYS);
            ps.setLong(1, tenantId);
            ps.setString(2, name);
            ps.setString(3, url);
            ps.setString(4, filter);
            ps.setString(5, cipher.encrypt(secret, SECRET_CONTEXT_PREFIX + tenantId));
            ps.setString(6, SecretCipher.hint(secret));
            ps.setLong(7, userId);
            return ps;
        }, key);
        long id = key.getKey().longValue();
        return new SubscriptionWithSecret(find(tenantId, id), secret);
    }

    @Transactional
    public SubscriptionView update(long tenantId, long subscriptionId, SubscriptionRequest request) {
        requireManage(tenantId);
        requireExisting(tenantId, subscriptionId);
        String name = validateName(request.name());
        String url = validateUrl(request.targetUrl());
        String filter = WebhookEventTypes.normalizeFilter(request.eventTypes());
        db.update("UPDATE webhook_subscriptions SET name=?,target_url=?,event_filter=? WHERE tenant_id=? AND id=?",
            name, url, filter, tenantId, subscriptionId);
        return find(tenantId, subscriptionId);
    }

    @Transactional
    public SubscriptionView setActive(long tenantId, long subscriptionId, boolean active) {
        requireManage(tenantId);
        requireExisting(tenantId, subscriptionId);
        db.update("UPDATE webhook_subscriptions SET active=? WHERE tenant_id=? AND id=?", active, tenantId, subscriptionId);
        return find(tenantId, subscriptionId);
    }

    /** Issues a new secret. The old secret stops being used immediately for new deliveries. */
    @Transactional
    public SubscriptionWithSecret rotateSecret(long tenantId, long subscriptionId) {
        requireManage(tenantId);
        requireCipher();
        requireExisting(tenantId, subscriptionId);
        String secret = SecretCipher.generateSecret();
        db.update("UPDATE webhook_subscriptions SET secret_ciphertext=?,secret_hint=?,secret_version=secret_version+1 "
                + "WHERE tenant_id=? AND id=?",
            cipher.encrypt(secret, SECRET_CONTEXT_PREFIX + tenantId), SecretCipher.hint(secret), tenantId, subscriptionId);
        return new SubscriptionWithSecret(find(tenantId, subscriptionId), secret);
    }

    @Transactional(readOnly = true)
    public List<DeliveryView> deliveries(long tenantId, long subscriptionId, int limit) {
        requireRead(tenantId);
        requireExisting(tenantId, subscriptionId);
        int bounded = Math.max(1, Math.min(limit, MAX_DELIVERY_PAGE));
        return db.query(
            "SELECT d.id,d.subscription_id,e.event_uuid,e.event_type,d.status,d.attempts,d.last_http_status,d.last_error,"
                + "d.next_attempt_at,d.delivered_at,d.created_at FROM webhook_deliveries d "
                + "JOIN webhook_events e ON e.tenant_id=d.tenant_id AND e.id=d.event_id "
                + "WHERE d.tenant_id=? AND d.subscription_id=? ORDER BY d.id DESC LIMIT " + bounded,
            (rs, n) -> new DeliveryView(rs.getLong("id"), rs.getLong("subscription_id"), rs.getString("event_uuid"),
                rs.getString("event_type"), rs.getString("status"), rs.getInt("attempts"),
                (Integer) rs.getObject("last_http_status"), rs.getString("last_error"),
                rs.getTimestamp("next_attempt_at"), rs.getTimestamp("delivered_at"), rs.getTimestamp("created_at")),
            tenantId, subscriptionId);
    }

    /**
     * Manual retry grants exactly one further attempt. The attempt counter is not reset, so the
     * attempt history stays unique per delivery.
     */
    @Transactional
    public void retryDelivery(long tenantId, long deliveryId) {
        requireManage(tenantId);
        String status;
        try {
            status = db.queryForObject("SELECT status FROM webhook_deliveries WHERE tenant_id=? AND id=?",
                String.class, tenantId, deliveryId);
        } catch (EmptyResultDataAccessException ex) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Delivery not found");
        }
        if (!"FAILED".equals(status)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Only failed deliveries can be retried");
        }
        db.update("UPDATE webhook_deliveries SET status='PENDING',next_attempt_at=CURRENT_TIMESTAMP(6) "
            + "WHERE tenant_id=? AND id=? AND status='FAILED'", tenantId, deliveryId);
    }

    private long requireRead(long tenantId) {
        long userId = current.requireCurrentUserId();
        auth.requirePermission(userId, tenantId, "WEBHOOK_READ");
        return userId;
    }

    private long requireManage(long tenantId) {
        long userId = current.requireCurrentUserId();
        auth.requirePermission(userId, tenantId, "WEBHOOK_MANAGE");
        return userId;
    }

    private void requireCipher() {
        if (!cipher.isConfigured()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                "Webhook secret encryption is not configured");
        }
    }

    private void requireExisting(long tenantId, long subscriptionId) {
        Integer count = db.queryForObject("SELECT COUNT(*) FROM webhook_subscriptions WHERE tenant_id=? AND id=?",
            Integer.class, tenantId, subscriptionId);
        if (count == null || count == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Subscription not found");
        }
    }

    private SubscriptionView find(long tenantId, long subscriptionId) {
        return db.queryForObject(
            "SELECT id,name,target_url,event_filter,active,secret_hint,secret_version,created_at,updated_at "
                + "FROM webhook_subscriptions WHERE tenant_id=? AND id=?",
            (rs, n) -> view(rs.getLong("id"), rs.getString("name"), rs.getString("target_url"),
                rs.getString("event_filter"), rs.getBoolean("active"), rs.getString("secret_hint"),
                rs.getInt("secret_version"), rs.getTimestamp("created_at"), rs.getTimestamp("updated_at")),
            tenantId, subscriptionId);
    }

    private static SubscriptionView view(long id, String name, String url, String filter, boolean active,
            String hint, int version, Timestamp created, Timestamp updated) {
        return new SubscriptionView(id, name, url, List.of(filter.split(",")), active, hint, version, created, updated);
    }

    private static String validateName(String name) {
        if (name == null || name.isBlank() || name.trim().length() > MAX_NAME) {
            throw new IllegalArgumentException("Name is required and must be at most " + MAX_NAME + " characters");
        }
        return name.trim();
    }

    private String validateUrl(String url) {
        WebhookUrlPolicy.validate(url, properties.allowHttp(), resolver);
        return url.trim();
    }
}
