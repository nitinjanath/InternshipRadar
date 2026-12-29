package com.internshipradar.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * All app-specific settings, bound from the "radar:" section of application.yml
 * (which in turn reads environment variables).
 */
@ConfigurationProperties("radar")
public record RadarProperties(
        String companiesFile,
        String userAgent,
        Fetch fetch,
        Duration staleAfter,
        boolean cookieSecure,
        Scoring scoring,
        Alerts alerts,
        Ai ai) {

    /** AI drafts for application questions. An empty apiKey switches them off. */
    public record Ai(String apiKey, String baseUrl, String model, int draftsPerDay) {
    }

    public record Alerts(String from, String appUrl, Duration newWithin) {
    }

    public record Scoring(String activeVersion) {
    }

    public record Fetch(
            boolean schedulerEnabled,
            Duration minRequestGap,
            Duration backoffBase,
            Duration backoffMax) {
    }
}
