package com.internshipradar.ingest;

import java.time.Duration;

/**
 * How long to leave a failing source alone: base, 2×base, 4×base, ... capped at max.
 * With the defaults (15 min base, 12 h max): 15m, 30m, 1h, 2h, 4h, 8h, 12h, 12h, ...
 */
public record BackoffPolicy(Duration base, Duration max) {

    public Duration delayAfter(int consecutiveFailures) {
        if (consecutiveFailures <= 0) {
            return Duration.ZERO;
        }
        // Cap the exponent so the multiplication can't overflow; max caps the result anyway.
        int exponent = Math.min(consecutiveFailures - 1, 20);
        Duration delay = base.multipliedBy(1L << exponent);
        return delay.compareTo(max) > 0 ? max : delay;
    }
}
