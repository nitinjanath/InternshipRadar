package com.internshipradar.scoring;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

/** The skills gap on a posting's details: what you have that it asks for, and what you don't. */
class SkillGapTest {

    @Test
    void splitsThePostingsSkillsIntoHaveAndMissing() {
        SkillGap.Result gap = SkillGap.compare(List.of("Java", "SQL", "Figma"),
                "Backend intern. You'll write Java and SQL, deploy with Docker and Kubernetes on AWS.", "Acme");
        assertThat(gap.matched()).containsExactly("Java", "SQL");
        assertThat(gap.missing()).containsExactlyInAnyOrder("Docker", "Kubernetes", "AWS");
    }

    @Test
    void ignoresCaseAndOrdinaryWords() {
        SkillGap.Result gap = SkillGap.compare(List.of("python"), "Strong Python skills, great communication, a go-getter.", "Acme");
        assertThat(gap.matched()).containsExactly("python");
        assertThat(gap.missing()).isEmpty(); // "go" and "communication" aren't vocabulary terms
    }

    @Test
    void handlesAMissingDescription() {
        assertThat(SkillGap.compare(List.of("Java"), null, null)).isEqualTo(new SkillGap.Result(List.of(), List.of()));
    }

    @Test
    void theCompanysOwnNameIsNotAMissingSkill() {
        SkillGap.Result gap = SkillGap.compare(List.of("Java"), "Join Figma! Experience with Figma plugins and Kotlin.", "Figma");
        assertThat(gap.missing()).containsExactly("Kotlin");
    }
}
