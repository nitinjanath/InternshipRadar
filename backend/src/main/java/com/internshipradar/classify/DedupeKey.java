package com.internshipradar.classify;

import java.util.Locale;

import com.internshipradar.ingest.Text;

/**
 * The key that recognises the same job listed on different sources (R3):
 * normalized company | normalized title | city.
 *
 * "Software Engineering Intern (Summer 2027)" at "Acme, Inc." in "San Francisco, CA" and
 * "Software Engineering Intern - Summer 2027" at "ACME" in "San Francisco, California, USA"
 * both become "acme|software engineering intern summer 2027|san francisco".
 */
public final class DedupeKey {

    private DedupeKey() {
    }

    public static String of(String company, String title, String location) {
        return Text.normalizeCompany(company == null ? "" : company) + "|" + normalizeTitle(title) + "|" + city(location);
    }

    static String normalizeTitle(String title) {
        if (title == null) {
            return "";
        }
        return title.toLowerCase(Locale.ROOT)
                .replace("&", " and ")
                .replaceAll("[^a-z0-9+#]", " ")   // keep + and # for C++ / C#
                .replaceAll("\\s+", " ")
                .strip();
    }

    /**
     * The first place named, up to the first comma, semicolon or slash: "San Francisco, CA" → "san francisco".
     * A leading work mode is dropped first, so "Hybrid - New York, NY" and "New York, NY" give the same city.
     */
    static String city(String location) {
        if (location == null) {
            return "";
        }
        String place = location.replaceFirst("(?i)^\\s*(hybrid|remote|on-?site|in-office)\\s*[-–:]\\s*", "");
        String first = place.split("[,;/|]", 2)[0];
        return first.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9 ]", " ").replaceAll("\\s+", " ").strip();
    }
}
