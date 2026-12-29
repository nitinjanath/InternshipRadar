package com.internshipradar;

import java.util.ArrayList;
import java.util.List;

import com.internshipradar.alerts.AlertMailer;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/** Replaces the SMTP mailer in integration tests with one that just remembers what it was asked to send. */
@TestConfiguration(proxyBeanMethods = false)
public class TestMailConfig {

    @Bean
    @Primary
    RecordingMailer recordingMailer() {
        return new RecordingMailer();
    }

    public static class RecordingMailer implements AlertMailer {

        public record Sent(String to, String subject, String body) {
        }

        private final List<Sent> sent = new ArrayList<>();
        private volatile RuntimeException failure;
        private volatile long delayMillis;

        @Override
        public void send(String to, String subject, String body) {
            if (delayMillis > 0) {
                try {
                    Thread.sleep(delayMillis); // widens the window in which two runs overlap
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
            if (failure != null) {
                throw failure;
            }
            synchronized (sent) {
                sent.add(new Sent(to, subject, body));
            }
        }

        public List<Sent> sent() {
            synchronized (sent) {
                return List.copyOf(sent);
            }
        }

        public void reset() {
            synchronized (sent) {
                sent.clear();
            }
            failure = null;
            delayMillis = 0;
        }

        public void failWith(RuntimeException e) {
            failure = e;
        }

        public void delay(long millis) {
            delayMillis = millis;
        }
    }
}
