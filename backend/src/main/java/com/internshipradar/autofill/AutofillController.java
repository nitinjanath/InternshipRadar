package com.internshipradar.autofill;

import java.time.Clock;
import java.time.Instant;

import com.internshipradar.auth.CurrentUser;
import com.internshipradar.profile.Profile;
import com.internshipradar.profile.ProfileStore;
import com.internshipradar.web.ApiException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Autofill for application forms. The web app manages the details and the extension token; the Chrome
 * extension reads the details and asks for drafts through /api/autofill/extension/..., signed in with that
 * token. Nothing here submits anything: the extension only fills fields, and the user presses Submit.
 */
@RestController
public class AutofillController {

    /** What the extension needs to fill a form. */
    public record FillData(String email, ApplicantDetails details, Integer gradYear, String degree,
                           boolean aiDraftsEnabled) {
    }

    public record DraftRequest(
            @NotBlank @Size(max = 2000) String question,
            @Size(max = 200) String company,
            @Size(max = 300) String jobTitle,
            @Size(max = 20_000) String jobDescription) {
    }

    public record Draft(String draft) {
    }

    public record TokenStatus(boolean connected, Instant createdAt, Instant lastUsedAt, boolean aiDraftsEnabled,
                              int draftsPerDay) {
    }

    public record NewToken(String token) {
    }

    private final ApplicantDetailsStore details;
    private final ProfileStore profiles;
    private final ExtensionTokenStore tokens;
    private final AnswerDrafter drafter;
    private final DraftQuota quota;
    private final Clock clock;

    public AutofillController(ApplicantDetailsStore details, ProfileStore profiles, ExtensionTokenStore tokens,
                              AnswerDrafter drafter, DraftQuota quota, Clock clock) {
        this.details = details;
        this.profiles = profiles;
        this.tokens = tokens;
        this.drafter = drafter;
        this.quota = quota;
        this.clock = clock;
    }

    // ----- Used by the web app (login cookie) -----

    @GetMapping("/api/autofill/details")
    public ApplicantDetails getDetails(@AuthenticationPrincipal CurrentUser user) {
        return details.find(user.id()).orElse(ApplicantDetails.empty());
    }

    @PutMapping("/api/autofill/details")
    public ApplicantDetails saveDetails(@AuthenticationPrincipal CurrentUser user,
                                        @Valid @RequestBody ApplicantDetails body) {
        ApplicantDetails cleaned = body.cleaned();
        details.save(user.id(), cleaned, clock.instant());
        return cleaned;
    }

    @GetMapping("/api/autofill/token")
    public TokenStatus tokenStatus(@AuthenticationPrincipal CurrentUser user) {
        var status = tokens.status(user.id());
        return new TokenStatus(status.isPresent(), status.map(s -> s[0]).orElse(null),
                status.map(s -> s[1]).orElse(null), drafter.enabled(), quota.perDay());
    }

    /** Makes a new extension token, replacing any old one. The raw token is only ever in this response. */
    @PostMapping("/api/autofill/token")
    @ResponseStatus(HttpStatus.CREATED)
    public NewToken newToken(@AuthenticationPrincipal CurrentUser user) {
        return new NewToken(tokens.create(user.id()));
    }

    @DeleteMapping("/api/autofill/token")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void revokeToken(@AuthenticationPrincipal CurrentUser user) {
        tokens.revoke(user.id());
    }

    @PostMapping("/api/autofill/draft")
    public Draft draft(@AuthenticationPrincipal CurrentUser user, @Valid @RequestBody DraftRequest body) {
        return new Draft(draftFor(user, body));
    }

    // ----- Used by the Chrome extension (extension token) -----

    @GetMapping("/api/autofill/extension/fill-data")
    public FillData fillData(@AuthenticationPrincipal CurrentUser user) {
        Profile profile = profiles.find(user.id()).orElse(Profile.empty());
        return new FillData(user.email(), getDetails(user), profile.gradYear(), profile.degree(), drafter.enabled());
    }

    @PostMapping("/api/autofill/extension/draft")
    public Draft extensionDraft(@AuthenticationPrincipal CurrentUser user, @Valid @RequestBody DraftRequest body) {
        return new Draft(draftFor(user, body));
    }

    private String draftFor(CurrentUser user, DraftRequest body) {
        if (!drafter.enabled()) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE,
                    "AI drafts are switched off: set ANTHROPIC_API_KEY and restart the app.");
        }
        Profile profile = profiles.find(user.id()).orElse(Profile.empty());
        if (profile.resumeText().isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Add your resume text on the Profile page first.");
        }
        if (!quota.tryUse(user.id())) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS,
                    "You've used today's " + quota.perDay() + " AI drafts. The limit resets at midnight UTC.");
        }
        ApplicantDetails d = getDetails(user);
        DraftPrompt prompt = new DraftPrompt(studentSummary(d, profile), profile.resumeText(),
                orEmpty(body.company()), orEmpty(body.jobTitle()), orEmpty(body.jobDescription()),
                body.question().strip());
        try {
            return drafter.draft(prompt);
        } catch (AnswerDrafter.DraftException e) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, e.getMessage());
        }
    }

    /** One line per known fact, e.g. "School: UT Austin". Unknown facts are left out. */
    static String studentSummary(ApplicantDetails d, Profile p) {
        StringBuilder b = new StringBuilder();
        String name = (d.firstName() + " " + d.lastName()).strip();
        line(b, "Name", name);
        line(b, "School", d.school());
        line(b, "Major", d.major());
        line(b, "Degree", p.degree());
        line(b, "Graduation year", p.gradYear() == null ? "" : p.gradYear().toString());
        line(b, "Based in", d.city());
        return b.isEmpty() ? "(no details given)" : b.toString().strip();
    }

    private static void line(StringBuilder b, String label, String value) {
        if (value != null && !value.isBlank()) {
            b.append(label).append(": ").append(value).append('\n');
        }
    }

    private static String orEmpty(String s) {
        return s == null ? "" : s.strip();
    }
}
