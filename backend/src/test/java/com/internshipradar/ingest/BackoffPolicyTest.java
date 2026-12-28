package com.internshipradar.ingest;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;

import org.junit.jupiter.api.Test;

class BackoffPolicyTest {

    BackoffPolicy policy = new BackoffPolicy(Duration.ofMinutes(15), Duration.ofHours(12));

    @Test
    void delaysDoubleAndAreCapped() {
        assertThat(policy.delayAfter(0)).isEqualTo(Duration.ZERO);
        assertThat(policy.delayAfter(1)).isEqualTo(Duration.ofMinutes(15));
        assertThat(policy.delayAfter(2)).isEqualTo(Duration.ofMinutes(30));
        assertThat(policy.delayAfter(3)).isEqualTo(Duration.ofHours(1));
        assertThat(policy.delayAfter(7)).isEqualTo(Duration.ofHours(12));
        assertThat(policy.delayAfter(1000)).isEqualTo(Duration.ofHours(12));
    }
}
