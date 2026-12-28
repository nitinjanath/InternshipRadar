package com.internshipradar.applications;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;

import org.junit.jupiter.api.Test;

class ApplicationRulesTest {

    Instant earlier = Instant.parse("2027-01-10T00:00:00Z");
    Instant now = Instant.parse("2027-01-15T00:00:00Z");

    @Test
    void aResponseStatusRecordsTheFirstResponseTime() {
        assertThat(ApplicationRules.respondedAt("interviewing", null, now)).isEqualTo(now);
        assertThat(ApplicationRules.respondedAt("offer", earlier, now)).isEqualTo(earlier); // keeps the first time
        assertThat(ApplicationRules.respondedAt("rejected", null, now)).isEqualTo(now);
    }

    @Test
    void movingBackToSavedOrAppliedClearsIt() {
        assertThat(ApplicationRules.respondedAt("applied", earlier, now)).isNull();
        assertThat(ApplicationRules.respondedAt("saved", earlier, now)).isNull();
    }

    @Test
    void withdrawingKeepsWhateverItWas() {
        assertThat(ApplicationRules.respondedAt("withdrawn", earlier, now)).isEqualTo(earlier);
        assertThat(ApplicationRules.respondedAt("withdrawn", null, now)).isNull();
    }
}
