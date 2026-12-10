package com.neotecx.neosign.document;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class GuestRequestRateLimiterTest {

    @Test
    void allowsRequestsUpToTheLimitThenRejects() {
        GuestRequestRateLimiter limiter = new GuestRequestRateLimiter(3);
        assertTrue(limiter.allow("203.0.113.10"));
        assertTrue(limiter.allow("203.0.113.10"));
        assertTrue(limiter.allow("203.0.113.10"));
        assertFalse(limiter.allow("203.0.113.10"));
    }

    @Test
    void limitIsPerClientAddress() {
        GuestRequestRateLimiter limiter = new GuestRequestRateLimiter(1);
        assertTrue(limiter.allow("203.0.113.10"));
        assertFalse(limiter.allow("203.0.113.10"));
        assertTrue(limiter.allow("203.0.113.11"));
    }

    @Test
    void rejectsMissingClientAddress() {
        GuestRequestRateLimiter limiter = new GuestRequestRateLimiter(5);
        assertFalse(limiter.allow(null));
        assertFalse(limiter.allow("  "));
    }
}
