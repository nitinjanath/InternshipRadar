package com.internshipradar.classify;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Acceptance check for R5: a table of sample titles, including tricky look-alikes. */
class InternshipClassifierTest {

    @ParameterizedTest(name = "{0} → {1}")
    @CsvSource(delimiter = '|', textBlock = """
            Software Engineering Intern (Summer 2027)                        | true
            [2027] Analytics Data Product Intern                             | true
            PhD Intern, AI Applied Scientist (2027)                          | true
            Software Engineering Internship - London                         | true
            Undergrad Software Engineering Intern (Grad Year: Spring 2028)   | true
            Machine Learning Intern 2027 (Dublin)                            | true
            Co-op, Software Developer (Fall 2027)                            | true
            Fall 2027 Coop: Hardware Engineering                             | true
            Intern - Finance                                                 | true
            Recruiting Intern                                                | true
            Summer Analyst, Investment Banking                               | true
            Internal Tools Engineer                                          | false
            Senior Software Engineer, Backend (Identity International)       | false
            Internet Infrastructure Engineer                                 | false
            Intern Program Manager (12 month contract)                       | false
            University Recruiter, Interns                                    | false
            Co-op Marketing Manager                                          | false
            Software Engineer, New Grad 2027                                 | false
            Internal Audit Manager                                           | false
            Interior Designer                                                | false
            Data Scientist                                                   | false
            Engineering Manager, Early Talent                                | false
            """)
    void classifiesTitles(String title, boolean expected) {
        assertThat(InternshipClassifier.isInternship(title, "")).isEqualTo(expected);
    }

    @Test
    void aStudentTitleCountsOnlyIfTheDescriptionSaysInternship() {
        assertThat(InternshipClassifier.isInternship("Student Researcher (Summer 2027)",
                "This 12-week internship is for current students.")).isTrue();
        assertThat(InternshipClassifier.isInternship("Student Researcher (Summer 2027)",
                "A part-time research role.")).isFalse();
        // A description mentioning interns doesn't make a regular job an internship.
        assertThat(InternshipClassifier.isInternship("Senior Data Engineer",
                "You will mentor our summer interns.")).isFalse();
    }

    @Test
    void handlesMissingTitle() {
        assertThat(InternshipClassifier.isInternship(null, "internship")).isFalse();
        assertThat(InternshipClassifier.isInternship(" ", "internship")).isFalse();
    }
}
