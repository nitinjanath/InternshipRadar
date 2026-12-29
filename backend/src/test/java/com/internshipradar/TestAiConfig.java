package com.internshipradar;

import java.util.ArrayList;
import java.util.List;

import com.internshipradar.autofill.AnswerDrafter;
import com.internshipradar.autofill.DraftPrompt;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/** Replaces the Claude drafter in integration tests, so tests never call the real API or need a key. */
@TestConfiguration(proxyBeanMethods = false)
public class TestAiConfig {

    @Bean
    @Primary
    FakeDrafter fakeDrafter() {
        return new FakeDrafter();
    }

    public static class FakeDrafter implements AnswerDrafter {
        public final List<DraftPrompt> prompts = new ArrayList<>();
        public volatile boolean enabled = true;

        @Override
        public boolean enabled() {
            return enabled;
        }

        @Override
        public synchronized String draft(DraftPrompt prompt) {
            prompts.add(prompt);
            return "Draft answer for " + prompt.company();
        }

        public synchronized void reset() {
            prompts.clear();
            enabled = true;
        }
    }
}
