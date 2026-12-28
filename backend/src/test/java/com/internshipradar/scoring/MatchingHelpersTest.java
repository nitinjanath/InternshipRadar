package com.internshipradar.scoring;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;

class MatchingHelpersTest {

    @Test
    void textMatchFindsWholeWordsIncludingSymbols() {
        assertThat(TextMatch.contains("Experience with Java and SQL", "java")).isTrue();
        assertThat(TextMatch.contains("JavaScript only", "Java")).isFalse();
        assertThat(TextMatch.contains("Modern C++ and C#", "C++")).isTrue();
        assertThat(TextMatch.contains("Modern C++ and C#", "C#")).isTrue();
        assertThat(TextMatch.contains("We use Go and gRPC", "Go")).isTrue();
        assertThat(TextMatch.contains("go to market strategy", "Go")).isFalse(); // short terms are case-sensitive
        assertThat(TextMatch.contains("Node.js services", "Node.js")).isTrue();
        // All-caps terms and a few product names must match exactly, or English words would count.
        assertThat(TextMatch.contains("Design a REST API", "REST")).isTrue();
        assertThat(TextMatch.contains("work with the rest of the team", "REST")).isFalse();
        assertThat(TextMatch.contains("Advanced Excel skills", "Excel")).isTrue();
        assertThat(TextMatch.contains("you will excel here", "Excel")).isFalse();
        assertThat(TextMatch.contains("java and python", "Java")).isTrue();
    }

    @Test
    void findAllReturnsTermsInListOrderInOnePass() {
        assertThat(TextMatch.findAll("We use SQL, java and C++ daily. Go is a plus.", List.of("Java", "Go", "Rust", "C++", "SQL")))
                .containsExactly("Java", "Go", "C++", "SQL");
        assertThat(TextMatch.findAll("go home", List.of("Go"))).isEmpty();
        assertThat(TextMatch.findAll(null, List.of("Java"))).isEmpty();
        assertThat(TextMatch.findAll("Java", List.of())).isEmpty();
    }

    @Test
    void resumeTermsAreAddedToListedSkills() {
        assertThat(SkillVocabulary.effectiveSkills(List.of("Java"), "Built apps in java, React and PostgreSQL"))
                .containsExactly("Java", "React", "PostgreSQL");
        // Ordinary words in a resume don't turn into skills.
        assertThat(SkillVocabulary.effectiveSkills(List.of(), "I excel at the rest of my networking in Spring 2027"))
                .isEmpty();
    }

    @Test
    void locationPreferences() {
        assertThat(LocationMatcher.match(List.of("new york"), "New York, NY")).contains("new york");
        assertThat(LocationMatcher.match(List.of("Remote"), "Remote - US: All locations")).contains("Remote");
        assertThat(LocationMatcher.match(List.of("US"), "Austin, TX")).contains("US");
        assertThat(LocationMatcher.match(List.of("US"), "San Mateo, CA United States")).contains("US");
        assertThat(LocationMatcher.match(List.of("US"), "Toronto, ON")).isEmpty();
        assertThat(LocationMatcher.match(List.of("US"), "Toronto, ON, CA")).isEmpty();      // CA = Canada here
        assertThat(LocationMatcher.match(List.of("US"), "Toronto, ON; San Francisco, CA")).contains("US");
        assertThat(LocationMatcher.match(List.of("US"), "Vancouver, BC, Canada")).isEmpty();
        assertThat(LocationMatcher.match(List.of("US"), "London, UK")).isEmpty();
        assertThat(LocationMatcher.match(List.of("US"), "Remote, or hybrid")).isEmpty();
        assertThat(LocationMatcher.match(List.of("Boston"), null)).isEmpty();
    }

    @Test
    void graduationYearsAreReadFromWording() {
        assertThat(Eligibility.gradYearRange("Software Engineering Intern (Grad Year: Spring 2028)", null))
                .hasValueSatisfying(r -> assertThat(r).containsExactly(2028, 2028));
        assertThat(Eligibility.gradYearRange("Intern",
                "Candidates graduating between December 2027 and June 2028. Summer 2027 internship."))
                .hasValueSatisfying(r -> assertThat(r).containsExactly(2027, 2028));
        // A year that isn't about graduating doesn't count.
        assertThat(Eligibility.gradYearRange("Software Engineer Intern (Summer 2027)", "Join us in 2027."))
                .isEqualTo(Optional.empty());
    }

    @Test
    void degreeRequirementsComeFromTheTitle() {
        assertThat(Eligibility.requiredDegree("PhD Intern, AI Applied Scientist")).contains("phd");
        assertThat(Eligibility.requiredDegree("Master's Data Science Internship 2027")).contains("masters");
        assertThat(Eligibility.requiredDegree("Investment Analyst MBA Intern")).contains("masters");
        assertThat(Eligibility.requiredDegree("Software Engineering Intern")).isEmpty();
        assertThat(Eligibility.degreeQualifies("phd", "masters")).isTrue();
        assertThat(Eligibility.degreeQualifies("bachelors", "phd")).isFalse();
        assertThat(Eligibility.degreeQualifies(null, "phd")).isTrue(); // unknown degree: don't exclude
    }
}
