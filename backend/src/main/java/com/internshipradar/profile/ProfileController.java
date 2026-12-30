package com.internshipradar.profile;

import java.io.IOException;
import java.time.Clock;

import com.internshipradar.auth.CurrentUser;
import com.internshipradar.scoring.MatchService;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * GET and PUT /api/profile for the logged-in user, and POST /api/profile/resume to upload a resume file.
 * Saving either way re-scores all postings for that user.
 */
@RestController
public class ProfileController {

    private final ProfileStore profiles;
    private final MatchService matches;
    private final Clock clock;

    public ProfileController(ProfileStore profiles, MatchService matches, Clock clock) {
        this.profiles = profiles;
        this.matches = matches;
        this.clock = clock;
    }

    @GetMapping("/api/profile")
    public Profile get(@AuthenticationPrincipal CurrentUser user) {
        return profiles.find(user.id()).orElse(Profile.empty());
    }

    @PutMapping("/api/profile")
    public Profile save(@AuthenticationPrincipal CurrentUser user, @Valid @RequestBody Profile body) {
        Profile cleaned = body.cleaned();
        profiles.save(user.id(), cleaned, clock.instant());
        matches.rescoreUser(user.id());
        return cleaned;
    }

    /** Reads the uploaded file's text into the profile; the rest of the profile is unchanged. */
    @PostMapping("/api/profile/resume")
    public Profile uploadResume(@AuthenticationPrincipal CurrentUser user, @RequestParam("file") MultipartFile file)
            throws IOException {
        String text = ResumeReader.read(file.getOriginalFilename(), file.getBytes());
        Profile current = profiles.find(user.id()).orElse(Profile.empty());
        return save(user, current.withResumeText(text));
    }
}
