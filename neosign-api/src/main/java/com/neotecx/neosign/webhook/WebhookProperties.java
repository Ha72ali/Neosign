package com.neotecx.neosign.webhook;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Webhook delivery settings, bound from neosign.webhooks.*. */
@ConfigurationProperties(prefix = "neosign.webhooks")
public record WebhookProperties(
        boolean enabled,
        boolean allowHttp,
        long connectTimeoutMs,
        long responseTimeoutMs,
        int maxAttempts,
        long baseBackoffSeconds,
        long maxBackoffSeconds,
        int batchSize,
        long lockSeconds,
        long pollIntervalMs) {

    public WebhookProperties {
        if (connectTimeoutMs <= 0) {
            connectTimeoutMs = 3000;
        }
        if (responseTimeoutMs <= 0) {
            responseTimeoutMs = 5000;
        }
        if (maxAttempts <= 0) {
            maxAttempts = 8;
        }
        if (baseBackoffSeconds <= 0) {
            baseBackoffSeconds = 30;
        }
        if (maxBackoffSeconds < baseBackoffSeconds) {
            maxBackoffSeconds = 3600;
        }
        if (batchSize <= 0) {
            batchSize = 20;
        }
        if (lockSeconds <= 0) {
            lockSeconds = 120;
        }
        if (pollIntervalMs <= 0) {
            pollIntervalMs = 5000;
        }
    }
}
