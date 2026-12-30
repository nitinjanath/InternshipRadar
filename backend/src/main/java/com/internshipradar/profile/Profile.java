package com.internshipradar.profile;

import java.util.List;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * What the user tells us about themselves (R8). Used as the request and response body of /api/profile.
 * Lists are plain strings like "Java" or "New York"; empty lists mean "no preference".
 */
public record Profile(
        @NotNull @Size(max = 50_000) String resumeText,
        @NotNull @Size(max = 100) List<@Size(max = 60) String> skills,
        @NotNull @Size(max = 30) List<@Size(max = 80) String> locations,
        @Min(2000) @Max(2100) Integer gradYear,
        @Pattern(regexp = "bachelors|masters|phd") String degree,
        @NotNull @Size(max = 50) List<@Size(max = 60) String> includeKeywords,
        @NotNull @Size(max = 50) List<@Size(max = 60) String> excludeKeywords,
        @Min(0) @Max(100) int alertThreshold,
        @Min(0) @Max(50) int dailyAlertCap) {

    public Profile withResumeText(String text) {
        return new Profile(text, skills, locations, gradYear, degree, includeKeywords, excludeKeywords, alertThreshold,
                dailyAlertCap);
    }

    public static Profile empty() {
        return new Profile("", List.of(), List.of(), null, null, List.of(), List.of(), 70, 10);
    }

    /** Trim every entry and drop blanks and repeats, so " java", "Java" and "" don't cause surprises. */
    public Profile cleaned() {
        return new Profile(resumeText == null ? "" : resumeText.strip(), clean(skills), clean(locations), gradYear,
                degree, clean(includeKeywords), clean(excludeKeywords), alertThreshold, dailyAlertCap);
    }

    /** Never print the resume (R20): a record's default toString would include it. */
    @Override
    public String toString() {
        return "Profile[resume=" + (resumeText == null ? 0 : resumeText.length()) + " chars, skills=" + skills.size()
                + ", locations=" + locations + ", gradYear=" + gradYear + "]";
    }

    private static List<String> clean(List<String> values) {
        if (values == null) {
            return List.of();
        }
        var seen = new java.util.LinkedHashMap<String, String>();
        for (String v : values) {
            if (v != null && !v.isBlank()) {
                seen.putIfAbsent(v.strip().toLowerCase(java.util.Locale.ROOT), v.strip());
            }
        }
        return List.copyOf(seen.values());
    }
}
