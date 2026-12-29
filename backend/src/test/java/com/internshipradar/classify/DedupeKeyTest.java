package com.internshipradar.classify;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class DedupeKeyTest {

    @Test
    void theSameJobWrittenDifferentlyGetsTheSameKey() {
        String a = DedupeKey.of("Acme, Inc.", "Software Engineering Intern (Summer 2027)", "San Francisco, CA");
        String b = DedupeKey.of("ACME", "Software Engineering Intern - Summer 2027", "San Francisco, California, USA");

        assertThat(a).isEqualTo(b).isEqualTo("acme|software engineering intern summer 2027|san francisco");
    }

    @Test
    void differentCitiesOrTitlesGetDifferentKeys() {
        String sf = DedupeKey.of("Acme", "SWE Intern", "San Francisco, CA");
        assertThat(DedupeKey.of("Acme", "SWE Intern", "New York, NY")).isNotEqualTo(sf);
        assertThat(DedupeKey.of("Acme", "Data Intern", "San Francisco, CA")).isNotEqualTo(sf);
    }

    @Test
    void aLeadingWorkModeIsNotPartOfTheCity() {
        assertThat(DedupeKey.city("Hybrid - New York, NY")).isEqualTo("new york");
        assertThat(DedupeKey.city("Remote: Austin, TX")).isEqualTo("austin");
        assertThat(DedupeKey.city("On-site – Seattle")).isEqualTo("seattle");
        assertThat(DedupeKey.city("Remote")).isEqualTo("remote");     // nothing else to go on
        assertThat(DedupeKey.city("Remote, US")).isEqualTo("remote");
    }

    @Test
    void keepsLanguageNamesWithSymbols() {
        assertThat(DedupeKey.normalizeTitle("C++ / C# Intern")).isEqualTo("c++ c# intern");
    }

    @Test
    void handlesMissingParts() {
        assertThat(DedupeKey.of("Acme", "Intern", null)).isEqualTo("acme|intern|");
    }
}
