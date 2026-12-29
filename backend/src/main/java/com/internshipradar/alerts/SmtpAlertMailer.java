package com.internshipradar.alerts;

import com.internshipradar.config.RadarProperties;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

/** The real mailer: plain-text email over SMTP, configured by the spring.mail settings. */
@Component
public class SmtpAlertMailer implements AlertMailer {

    private final JavaMailSender sender;
    private final String from;

    public SmtpAlertMailer(JavaMailSender sender, RadarProperties props) {
        this.sender = sender;
        this.from = props.alerts().from();
    }

    @Override
    public void send(String to, String subject, String body) {
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(to);
        message.setSubject(subject);
        message.setText(body);
        sender.send(message);
    }
}
