package com.internshipradar.autofill;

import static com.internshipradar.ingest.Db.ts;

import java.time.Instant;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class ApplicantDetailsStore {

    private final JdbcClient jdbc;

    public ApplicantDetailsStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<ApplicantDetails> find(long userId) {
        return jdbc.sql("SELECT * FROM applicant_details WHERE user_id = :user")
                .param("user", userId)
                .query((rs, n) -> new ApplicantDetails(rs.getString("first_name"), rs.getString("last_name"),
                        rs.getString("phone"), rs.getString("city"), rs.getString("linkedin_url"),
                        rs.getString("github_url"), rs.getString("website_url"), rs.getString("school"),
                        rs.getString("major"), rs.getString("gpa"), rs.getObject("work_authorized", Boolean.class),
                        rs.getObject("needs_sponsorship", Boolean.class)))
                .optional();
    }

    public void save(long userId, ApplicantDetails d, Instant now) {
        jdbc.sql("""
                INSERT INTO applicant_details (user_id, first_name, last_name, phone, city, linkedin_url, github_url,
                                               website_url, school, major, gpa, work_authorized, needs_sponsorship,
                                               updated_at)
                VALUES (:user, :first, :last, :phone, :city, :linkedin, :github, :website, :school, :major, :gpa,
                        :authorized, :sponsorship, :now)
                ON CONFLICT (user_id) DO UPDATE SET
                    first_name = EXCLUDED.first_name, last_name = EXCLUDED.last_name, phone = EXCLUDED.phone,
                    city = EXCLUDED.city, linkedin_url = EXCLUDED.linkedin_url, github_url = EXCLUDED.github_url,
                    website_url = EXCLUDED.website_url, school = EXCLUDED.school, major = EXCLUDED.major,
                    gpa = EXCLUDED.gpa, work_authorized = EXCLUDED.work_authorized,
                    needs_sponsorship = EXCLUDED.needs_sponsorship, updated_at = EXCLUDED.updated_at
                """)
                .param("user", userId).param("first", d.firstName()).param("last", d.lastName())
                .param("phone", d.phone()).param("city", d.city()).param("linkedin", d.linkedinUrl())
                .param("github", d.githubUrl()).param("website", d.websiteUrl()).param("school", d.school())
                .param("major", d.major()).param("gpa", d.gpa()).param("authorized", d.workAuthorized())
                .param("sponsorship", d.needsSponsorship()).param("now", ts(now))
                .update();
    }
}
