package com.internshipradar.scoring;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import com.internshipradar.profile.Profile;
import org.junit.jupiter.api.Test;

/** R9 and R10 at the unit level: scores, reasons and hard filters for one profile and one posting. */
class KeywordScorerV1Test {

    KeywordScorerV1 scorer = new KeywordScorerV1();

    Profile profile = new Profile(
            "Built a REST API with Spring Boot and PostgreSQL. Comfortable with Docker.",
            List.of("Java", "Python"),
            List.of("New York", "Remote"),
            2029, "bachelors",
            List.of("backend"),
            List.of("security clearance"),
            70, 10);

    @Test
    void scoresSkillsKeywordsLocationAndGradYearWithReasons() {
        Posting posting = new Posting(1, "Acme", "Java Backend Intern", "New York, NY",
                "You'll write Python and SQL, deploy with Docker. Open to students graduating in 2029.");

        ScoreResult result = scorer.score(profile, posting);

        assertThat(result.excluded()).isFalse();
        // Skills: Java in title (2) + Python, Docker in description (1 each) = 4 of 4 needed → 50.
        // "backend" in title 20, location 15, grad year 15.
        assertThat(result.score()).isEqualTo(100);
        assertThat(result.reasons()).containsExactly(
                "Title mentions Java",
                "Matches your skills: Python, Docker",
                "Has your keywords: backend",
                "In New York",
                "For 2029 graduates, like you");
    }

    @Test
    void theSameInputsAlwaysGiveTheSameScore() {
        Posting posting = new Posting(1, "Acme", "Software Intern", "Remote - US", "Java, Python, Docker, Kubernetes");
        ScoreResult first = scorer.score(profile, posting);
        for (int i = 0; i < 5; i++) {
            assertThat(scorer.score(profile, posting)).isEqualTo(first);
        }
    }

    @Test
    void anExcludedKeywordRemovesThePosting() {
        Posting posting = new Posting(1, "Acme", "Java Intern", "New York, NY", "Requires an active security clearance.");
        assertThat(scorer.score(profile, posting))
                .isEqualTo(ScoreResult.excluded("Contains excluded keyword \"security clearance\""));
    }

    @Test
    void theWrongLocationRemovesThePosting() {
        Posting posting = new Posting(1, "Acme", "Java Intern", "Austin, TX", "");
        assertThat(scorer.score(profile, posting).excluded()).isTrue();
        // ...but a posting that doesn't say where it is stays in.
        assertThat(scorer.score(profile, new Posting(2, "Acme", "Java Intern", null, "")).excluded()).isFalse();
    }

    @Test
    void theWrongGraduationYearRemovesThePosting() {
        Posting posting = new Posting(1, "Acme", "Software Engineering Intern (Grad Year: Spring 2028)", "Remote", "");
        assertThat(scorer.score(profile, posting))
                .isEqualTo(ScoreResult.excluded("For 2028 graduates; you graduate in 2029"));
    }

    @Test
    void phdAndMastersPostingsAreRemovedForUndergraduates() {
        assertThat(scorer.score(profile, new Posting(1, "Acme", "PhD Intern, Data Science", "Remote", "")).excluded())
                .isTrue();
        assertThat(scorer.score(profile, new Posting(2, "Acme", "Master's ML Internship", "Remote", "")).excluded())
                .isTrue();
    }

    @Test
    void withNoPreferencesEverythingPassesWithNeutralPoints() {
        Posting posting = new Posting(1, "Acme", "Design Intern", "Austin, TX", "Figma");
        ScoreResult result = scorer.score(Profile.empty(), posting);
        assertThat(result.excluded()).isFalse();
        assertThat(result.score()).isEqualTo(30); // no skills 0, and 10 + 10 + 10 for "no preference"
        assertThat(result.reasons()).containsExactly("No skill or keyword matches");
    }

    @Test
    void partialSkillCoverageGivesPartialPoints() {
        Profile p = new Profile("", List.of("Java", "Python", "SQL", "React", "AWS"), List.of(), null, null,
                List.of(), List.of(), 70, 10);
        Posting posting = new Posting(1, "Acme", "Software Intern", null, "We use Java and SQL.");
        // 2 of the 4 needed → 25, plus 10 each for no keywords, no location preference and no grad year
        assertThat(scorer.score(p, posting).score()).isEqualTo(25 + 10 + 10 + 10);
    }

    @Test
    void skillPointsAreCapped() {
        Profile manySkills = new Profile("", List.of("Java", "Python", "Go", "Rust", "SQL"), List.of(), null, null,
                List.of(), List.of(), 70, 10);
        Posting posting = new Posting(1, "Acme", "Java Python Go Rust SQL Intern", null, "");
        assertThat(scorer.score(manySkills, posting).score()).isEqualTo(50 + 10 + 10 + 10);
    }
}
