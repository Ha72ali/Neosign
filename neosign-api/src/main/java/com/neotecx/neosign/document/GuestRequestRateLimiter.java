package com.neotecx.neosign.document;

import java.util.HashMap;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Fixed-window per-client-IP limiter for the unauthenticated guest signing endpoints.
 * Every guest request counts, so token guessing is throttled as well as normal use.
 * State is in memory: each application instance enforces its own limit. A shared store
 * is required for a strict global limit across multiple instances.
 */
@Component
public class GuestRequestRateLimiter {

    private static final long WINDOW_MILLIS = 60_000L;
    private static final int MAX_TRACKED_CLIENTS = 50_000;

    private final int maxRequestsPerMinute;
    private final Map<String, long[]> windows = new HashMap<>();

    public GuestRequestRateLimiter(
            @Value("${neosign.guest.max-requests-per-minute:30}") int maxRequestsPerMinute) {
        this.maxRequestsPerMinute = maxRequestsPerMinute;
    }

    /** Returns true when the request is within the limit and records it. */
    public synchronized boolean allow(String clientIp) {
        if (clientIp == null || clientIp.isBlank()) {
            return false;
        }
        long now = System.currentTimeMillis();
        long[] window = windows.get(clientIp);
        if (window == null || now - window[0] >= WINDOW_MILLIS) {
            if (window == null && windows.size() >= MAX_TRACKED_CLIENTS) {
                windows.values().removeIf(w -> now - w[0] >= WINDOW_MILLIS);
                if (windows.size() >= MAX_TRACKED_CLIENTS) {
                    return false;
                }
            }
            windows.put(clientIp, new long[] {now, 1});
            return true;
        }
        if (window[1] >= maxRequestsPerMinute) {
            return false;
        }
        window[1]++;
        return true;
    }
}
