package com.internshipradar.alerts;

/**
 * Sends one email. AlertService talks to this small interface instead of to Spring's mail classes,
 * so tests can swap in a fake that records emails instead of sending them.
 */
public interface AlertMailer {

    /** Throws a RuntimeException if the mail server doesn't accept the email. */
    void send(String to, String subject, String body);
}
