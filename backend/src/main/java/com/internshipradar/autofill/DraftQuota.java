package com.internshipradar.autofill;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;

import com.internshipradar.config.RadarProperties;
import org.springframework.stereotype.Component;

/**
 * A simple per-user daily limit on AI drafts, so a stuck button or a leaked token can't run up the API bill.
 * Kept in memory: a restart resets it, which is fine for a cost guard.
 */
@Component
public class DraftQuota {

    private record Day(LocalDate date, int used) {
    }

    private final Map<Long, Day> usage = new HashMap<>();
    private final int perDay;
    private final Clock clock;

    public DraftQuota(RadarProperties props, Clock clock) {
        this.perDay = props.ai().draftsPerDay();
        this.clock = clock;
    }

    /** Counts one draft and returns true, or returns false if today's limit is used up. */
    public synchronized boolean tryUse(long userId) {
        LocalDate today = LocalDate.ofInstant(clock.instant(), ZoneOffset.UTC);
        Day day = usage.get(userId);
        int used = day == null || !day.date().equals(today) ? 0 : day.used();
        if (used >= perDay) {
            return false;
        }
        usage.put(userId, new Day(today, used + 1));
        return true;
    }

    /** Drop the user's count, e.g. when their account is deleted. */
    public synchronized void forget(long userId) {
        usage.remove(userId);
    }

    public int perDay() {
        return perDay;
    }
}
