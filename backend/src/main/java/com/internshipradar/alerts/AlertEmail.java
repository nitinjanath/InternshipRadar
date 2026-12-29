package com.internshipradar.alerts;

import java.util.List;

/** Writes the subject and plain-text body of one alert email. Pure functions, so they are easy to test. */
public final class AlertEmail {

    /** One posting in an alert email. */
    public record Item(long postingId, String company, String title, String location, String url, int score,
                       List<String> reasons) {
    }

    private AlertEmail() {
    }

    public static String subject(List<Item> items) {
        Item top = items.get(0);
        if (items.size() == 1) {
            return "New match (" + top.score() + "): " + top.title() + " at " + top.company();
        }
        return items.size() + " new internship matches, top: " + top.title() + " at " + top.company();
    }

    public static String body(List<Item> items, String appUrl) {
        StringBuilder b = new StringBuilder();
        b.append(items.size() == 1 ? "A new posting" : items.size() + " new postings")
                .append(" scored at or above your alert threshold.\n\n");
        for (Item item : items) {
            b.append(item.score()).append("  ").append(item.title()).append(" at ").append(item.company()).append('\n');
            if (item.location() != null && !item.location().isBlank()) {
                b.append("    ").append(item.location()).append('\n');
            }
            if (!item.reasons().isEmpty()) {
                b.append("    ").append(String.join(" · ", item.reasons())).append('\n');
            }
            if (item.url() != null) {
                b.append("    ").append(item.url()).append('\n');
            }
            b.append('\n');
        }
        b.append("Open Internship Radar: ").append(appUrl).append('\n')
                .append("Change your alert threshold or daily limit on your Profile page (a limit of 0 turns alerts off).\n");
        return b.toString();
    }
}
