package com.internshipradar;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration;

// Spring Boot would otherwise create a demo user and print its password to the log (R20).
@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
public class InternshipRadarApplication {

    public static void main(String[] args) {
        SpringApplication.run(InternshipRadarApplication.class, args);
    }
}
