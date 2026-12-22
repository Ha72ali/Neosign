
package com.neotecx.neosign.security;

import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

import org.springframework.stereotype.Service;

@Service
public class LoginRateLimitService {

    private static final int MAX_ATTEMPTS = 5;
    private static final int MAX_ENTRIES = 10_000;

    private static final Duration WINDOW =
        Duration.ofMinutes(15);

    private final Map<String, AttemptRecord> attempts =
        new HashMap<>();

    public synchronized boolean allowLogin(String ip, String email) {
        if (ip == null || ip.isBlank() || email == null || email.isBlank()) {
            return false;
        }
        // Charge the IP first, so blocked clients cannot fill account buckets.
        return allowAttempt("ip:" + ip, 50)
            && allowAttempt("account:" + email, MAX_ATTEMPTS);
    }

    public synchronized boolean allowAttempt(String key) {
        return allowAttempt(key, MAX_ATTEMPTS);
    }

    private boolean allowAttempt(String key, int limit) {

        if (key == null || key.isBlank()) {
            return false;
        }

        Instant now = Instant.now();

        AttemptRecord record = attempts.get(key);

        if (record != null &&
                !now.isBefore(record.expiresAt())) {
            attempts.remove(key);
            record = null;
        }

        if (record == null) {

            if (attempts.size() >= MAX_ENTRIES) {
                removeExpiredEntries(now);
            }

            if (attempts.size() >= MAX_ENTRIES) {
                return false;
            }

            attempts.put(
                key,
                new AttemptRecord(1, now.plus(WINDOW))
            );

            return true;
        }

        if (record.count() >= limit) {
            return false;
        }

        attempts.put(
            key,
            new AttemptRecord(
                record.count() + 1,
                record.expiresAt()
            )
        );

        return true;
    }

    private void removeExpiredEntries(Instant now) {

        Iterator<Map.Entry<String, AttemptRecord>> iterator =
            attempts.entrySet().iterator();

        while (iterator.hasNext()) {

            AttemptRecord record =
                iterator.next().getValue();

            if (!now.isBefore(record.expiresAt())) {
                iterator.remove();
            }
        }
    }

    private record AttemptRecord(
        int count,
        Instant expiresAt
    ) {}
}
