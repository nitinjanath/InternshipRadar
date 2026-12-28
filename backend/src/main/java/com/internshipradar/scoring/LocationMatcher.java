package com.internshipradar.scoring;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Does a posting's location match one of the user's preferred locations?
 * A preference matches if the posting's location contains it ("new york" matches "New York, NY").
 * Two preferences are special: "Remote" matches any remote posting, and "US" (or "USA",
 * "United States") matches postings in the United States, including "Austin, TX" style locations.
 */
public final class LocationMatcher {

    private static final Pattern US_WORDS = Pattern.compile(
            "united states|\\busa\\b|\\bu\\.s\\.|\\bus\\b", Pattern.CASE_INSENSITIVE);
    /** ", TX" style state codes; capitals only, so "Remote, or hybrid" isn't read as Oregon. */
    private static final Pattern US_STATE_CODE = Pattern.compile(
            ",\\s*(AL|AK|AZ|AR|CA|CO|CT|DE|FL|GA|HI|ID|IL|IN|IA|KS|KY|LA|ME|MD|MA|MI|MN|MS|MO|MT|NE|NV|NH|NJ|NM|"
                    + "NY|NC|ND|OH|OK|OR|PA|RI|SC|SD|TN|TX|UT|VT|VA|WA|WV|WI|WY|DC)\\b");
    private static final List<String> US_NAMES = List.of("us", "usa", "u.s.", "united states", "united states of america");

    private LocationMatcher() {
    }

    /** Canadian provinces, so "Toronto, ON, CA" isn't read as California. */
    private static final Pattern CANADA = Pattern.compile(
            "canada|,\\s*(ON|QC|BC|AB|MB|SK|NS|NB|NL|PE)\\b", Pattern.CASE_INSENSITIVE);
    /** Postings list several places separated by these. */
    private static final Pattern PLACE_SEPARATOR = Pattern.compile("[;•|]| / | or ");

    /** The first preference that matches, if any. */
    public static Optional<String> match(List<String> preferences, String location) {
        if (location == null || location.isBlank()) {
            return Optional.empty();
        }
        String loc = location.toLowerCase(Locale.ROOT);
        for (String pref : preferences) {
            String p = pref.toLowerCase(Locale.ROOT).strip();
            boolean hit = US_NAMES.contains(p) ? inUs(location) : !p.isEmpty() && loc.contains(p);
            if (hit) {
                return Optional.of(pref);
            }
        }
        return Optional.empty();
    }

    /** True if any of the places listed is in the US. */
    static boolean inUs(String location) {
        for (String place : PLACE_SEPARATOR.split(location)) {
            if (CANADA.matcher(place).find()) {
                continue;
            }
            if (US_WORDS.matcher(place).find() || US_STATE_CODE.matcher(place).find()) {
                return true;
            }
        }
        return false;
    }
}
