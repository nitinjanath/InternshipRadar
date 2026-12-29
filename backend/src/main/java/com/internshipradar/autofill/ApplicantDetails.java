package com.internshipradar.autofill;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * The plain facts application forms ask for, used by the Chrome extension to fill them in.
 * Email comes from the account; graduation year and degree come from the profile.
 * Links must be empty or start with http(s)://, so nothing odd gets typed into a form.
 */
public record ApplicantDetails(
        @NotNull @Size(max = 100) String firstName,
        @NotNull @Size(max = 100) String lastName,
        @NotNull @Size(max = 40) String phone,
        @NotNull @Size(max = 120) String city,
        @NotNull @Size(max = 300) @Pattern(regexp = LINK) String linkedinUrl,
        @NotNull @Size(max = 300) @Pattern(regexp = LINK) String githubUrl,
        @NotNull @Size(max = 300) @Pattern(regexp = LINK) String websiteUrl,
        @NotNull @Size(max = 200) String school,
        @NotNull @Size(max = 200) String major,
        @NotNull @Size(max = 20) String gpa,
        Boolean workAuthorized,
        Boolean needsSponsorship) {

    static final String LINK = "^$|^https?://\\S+$";

    public static ApplicantDetails empty() {
        return new ApplicantDetails("", "", "", "", "", "", "", "", "", "", null, null);
    }

    public ApplicantDetails cleaned() {
        return new ApplicantDetails(firstName.strip(), lastName.strip(), phone.strip(), city.strip(),
                linkedinUrl.strip(), githubUrl.strip(), websiteUrl.strip(), school.strip(), major.strip(), gpa.strip(),
                workAuthorized, needsSponsorship);
    }

    /** Personal data: never print it (R20 spirit). */
    @Override
    public String toString() {
        return "ApplicantDetails[hidden]";
    }
}
