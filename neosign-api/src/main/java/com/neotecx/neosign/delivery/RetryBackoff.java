package com.neotecx.neosign.delivery;

/**
 * Exponential retry backoff with bounded jitter.
 *
 * <p>Pure function: the caller supplies the random unit value so the result is
 * deterministic under test. Delay for attempt n is base * 2^(n-1), capped at
 * maxSeconds, then scaled by a factor in [0.8, 1.2) and clamped to maxSeconds.</p>
 */
public final class RetryBackoff {

    private static final int MAX_EXPONENT = 30;

    private RetryBackoff() {
    }

    /**
     * @param attempt       number of attempts already made (1-based, must be >= 1)
     * @param baseSeconds   delay after the first failure (must be >= 1)
     * @param maxSeconds    upper bound for any delay (must be >= baseSeconds)
     * @param jitterUnit    random value in [0, 1)
     * @return delay in seconds (>= 1 and <= maxSeconds)
     */
    public static long delaySeconds(int attempt, long baseSeconds, long maxSeconds, double jitterUnit) {
        if (attempt < 1) {
            throw new IllegalArgumentException("attempt must be >= 1");
        }
        if (baseSeconds < 1 || maxSeconds < baseSeconds) {
            throw new IllegalArgumentException("invalid backoff bounds");
        }
        if (!(jitterUnit >= 0.0 && jitterUnit < 1.0)) {
            throw new IllegalArgumentException("jitterUnit must be in [0, 1)");
        }
        int exponent = Math.min(attempt - 1, MAX_EXPONENT);
        long exponential = baseSeconds * (1L << exponent);
        long capped = Math.min(exponential, maxSeconds);
        double factor = 0.8 + 0.4 * jitterUnit;
        long jittered = Math.round(capped * factor);
        return Math.max(1L, Math.min(jittered, maxSeconds));
    }
}
