package com.internshipradar.scoring;

import java.util.List;
import java.util.Optional;

import com.internshipradar.profile.Profile;

/**
 * Rules that remove a posting before any scoring (R10). Shared by every scorer, so changing scorers
 * never changes which postings a user is eligible for.
 */
public final class HardFilters {

    private HardFilters() {
    }

    /** The reason the posting is excluded for this user, or empty if it passes. */
    public static Optional<String> exclusionReason(Profile profile, Posting posting) {
        List<String> excluded = profile.excludeKeywords();
        for (String text : new String[] {posting.titleOrEmpty(), posting.company(), posting.descriptionOrEmpty()}) {
            List<String> found = TextMatch.findAll(text, excluded);
            if (!found.isEmpty()) {
                return Optional.of("Contains excluded keyword \"" + found.get(0) + "\"");
            }
        }

        // A posting with no location given isn't excluded: we can't tell.
        if (!profile.locations().isEmpty() && posting.location() != null && !posting.location().isBlank()
                && LocationMatcher.match(profile.locations(), posting.location()).isEmpty()) {
            return Optional.of("Not in your preferred locations");
        }

        Optional<String> degree = Eligibility.requiredDegree(posting.title());
        if (degree.isPresent() && !Eligibility.degreeQualifies(profile.degree(), degree.get())) {
            return Optional.of("For " + (degree.get().equals("phd") ? "PhD" : "Master's/MBA") + " students");
        }

        if (profile.gradYear() != null) {
            Optional<int[]> range = Eligibility.gradYearRange(posting.title(), posting.description());
            if (range.isPresent() && (profile.gradYear() < range.get()[0] || profile.gradYear() > range.get()[1])) {
                return Optional.of("For " + years(range.get()) + " graduates; you graduate in " + profile.gradYear());
            }
        }
        return Optional.empty();
    }

    static String years(int[] range) {
        return range[0] == range[1] ? String.valueOf(range[0]) : range[0] + "–" + range[1];
    }
}
