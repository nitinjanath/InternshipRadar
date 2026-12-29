package com.internshipradar.referral;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import com.internshipradar.autofill.ApplicantDetails;
import com.internshipradar.profile.Profile;
import org.junit.jupiter.api.Test;

/** R15: the referral template, filled from the posting and profile, with placeholders for what's unknown. */
class ReferralDraftTest {

    static final ReferralDraft.Job JOB = new ReferralDraft.Job("Software Engineer Intern", "Acme", "https://acme.com/jobs/1");

    @Test
    void fillsInWhatTheAppKnows() {
        Profile profile = new Profile("", List.of(), List.of(), 2029, "bachelors", List.of(), List.of(), 70, 10);
        ApplicantDetails ada = new ApplicantDetails("Ada", "Lovelace", "", "", "", "", "", "UT Austin", "Computer Science",
                "", null, null);

        ReferralDraft.Draft draft = ReferralDraft.write(JOB, profile, ada, List.of("Java", "SQL", "React", "Go"));

        assertThat(draft.subject()).isEqualTo("Referral for the Software Engineer Intern role at Acme?");
        assertThat(draft.message())
                .startsWith("Hi [their name],")
                .contains("I'm Ada, a student at UT Austin studying Computer Science (graduating in 2029).")
                .contains("the Software Engineer Intern role at Acme")
                .contains("I've worked with Java, SQL and React,") // at most three skills
                .doesNotContain("Go,")
                .contains("https://acme.com/jobs/1")
                .endsWith("Thanks so much,\nAda Lovelace");
    }

    @Test
    void leavesPlaceholdersForWhatItDoesntKnow() {
        ReferralDraft.Draft draft = ReferralDraft.write(new ReferralDraft.Job("Data Intern", "Beta", null),
                Profile.empty(), ApplicantDetails.empty(), List.of());

        assertThat(draft.message())
                .contains("I'm [your name], a student.")
                .doesNotContain("I've worked with")
                .doesNotContain("Here's the posting")
                .endsWith("[Your name]");
    }

    @Test
    void humanLists() {
        assertThat(ReferralDraft.humanList(List.of("Java"))).isEqualTo("Java");
        assertThat(ReferralDraft.humanList(List.of("Java", "SQL"))).isEqualTo("Java and SQL");
    }
}
