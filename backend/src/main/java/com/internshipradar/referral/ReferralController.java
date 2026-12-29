package com.internshipradar.referral;

import java.util.ArrayList;
import java.util.List;

import com.internshipradar.auth.CurrentUser;
import com.internshipradar.autofill.ApplicantDetails;
import com.internshipradar.autofill.ApplicantDetailsStore;
import com.internshipradar.profile.Profile;
import com.internshipradar.profile.ProfileStore;
import com.internshipradar.scoring.SkillVocabulary;
import com.internshipradar.scoring.TextMatch;
import com.internshipradar.web.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** GET /api/draft/referral?postingId= (R15). Returns text to show; it is never sent anywhere. */
@RestController
public class ReferralController {

    private record PostingText(String title, String company, String url, String description) {
    }

    private final JdbcClient jdbc;
    private final ProfileStore profiles;
    private final ApplicantDetailsStore details;

    public ReferralController(JdbcClient jdbc, ProfileStore profiles, ApplicantDetailsStore details) {
        this.jdbc = jdbc;
        this.profiles = profiles;
        this.details = details;
    }

    @GetMapping("/api/draft/referral")
    public ReferralDraft.Draft referral(@AuthenticationPrincipal CurrentUser user, @RequestParam long postingId) {
        PostingText posting = jdbc.sql("""
                SELECT p.title, c.name AS company, p.url, p.description_text
                FROM postings p JOIN companies c ON c.id = p.company_id WHERE p.id = :id
                """)
                .param("id", postingId)
                .query((rs, n) -> new PostingText(rs.getString("title"), rs.getString("company"), rs.getString("url"),
                        rs.getString("description_text")))
                .optional()
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "No such posting"));
        Profile profile = profiles.find(user.id()).orElse(Profile.empty());
        ApplicantDetails applicant = details.find(user.id()).orElse(ApplicantDetails.empty());

        // Skills the user has that the posting mentions, title first.
        List<String> skills = SkillVocabulary.effectiveSkills(profile.skills(), profile.resumeText());
        List<String> matching = new ArrayList<>(TextMatch.findAll(posting.title(), skills));
        for (String skill : TextMatch.findAll(posting.description() == null ? "" : posting.description(), skills)) {
            if (!matching.contains(skill)) {
                matching.add(skill);
            }
        }
        return ReferralDraft.write(new ReferralDraft.Job(posting.title(), posting.company(), posting.url()),
                profile, applicant, matching);
    }
}
