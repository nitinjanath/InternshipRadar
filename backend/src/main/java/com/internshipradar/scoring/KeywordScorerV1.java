package com.internshipradar.scoring;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import com.internshipradar.profile.Profile;
import org.springframework.stereotype.Component;

/**
 * keyword-v1: hard filters first, then points that add up to at most 100.
 *
 *   Skills            up to 50   coverage: a skill in the title counts 2, in the description 1;
 *                                4 or more (or all your skills, if you have fewer) = 50
 *   Include keywords  up to 20   20 per keyword in the title, 10 per keyword in the description;
 *                                10 if you haven't set any
 *   Location          up to 15   15 if it matches a preference; 10 if you have none; 5 if not stated
 *   Graduation year   up to 15   15 if the posting names your year; 10 if it doesn't say
 *
 * "No preference" gets middle points rather than zero, so an empty profile field neither helps nor
 * hurts a posting. Skills are the ones you list plus technical terms found in your resume.
 */
@Component
public class KeywordScorerV1 implements Scorer {

    static final String VERSION = "keyword-v1";

    @Override
    public String version() {
        return VERSION;
    }

    @Override
    public ScoreResult score(Profile profile, Posting posting) {
        Optional<String> excluded = HardFilters.exclusionReason(profile, posting);
        if (excluded.isPresent()) {
            return ScoreResult.excluded(excluded.get());
        }

        List<String> reasons = new ArrayList<>();
        String title = posting.titleOrEmpty();
        String description = posting.descriptionOrEmpty();

        // Skills
        List<String> skills = SkillVocabulary.effectiveSkills(profile.skills(), profile.resumeText());
        List<String> inTitle = TextMatch.findAll(title, skills);
        List<String> inDescription = new ArrayList<>(TextMatch.findAll(description, skills));
        inDescription.removeAll(inTitle); // a skill in the title already counts more; don't count it twice
        int hits = 2 * inTitle.size() + inDescription.size();
        int target = Math.max(1, Math.min(4, skills.size()));
        int skillPoints = skills.isEmpty() ? 0 : (int) Math.round(50.0 * Math.min(1.0, (double) hits / target));
        if (!inTitle.isEmpty()) {
            reasons.add("Title mentions " + list(inTitle));
        }
        if (!inDescription.isEmpty()) {
            reasons.add("Matches your skills: " + list(inDescription));
        }

        // Include keywords
        List<String> keywordsInTitle = TextMatch.findAll(title, profile.includeKeywords());
        List<String> keywordsInDescription = new ArrayList<>(TextMatch.findAll(description, profile.includeKeywords()));
        keywordsInDescription.removeAll(keywordsInTitle);
        int keywordPoints = profile.includeKeywords().isEmpty()
                ? 10
                : Math.min(20, 20 * keywordsInTitle.size() + 10 * keywordsInDescription.size());
        List<String> keywordHits = new ArrayList<>(keywordsInTitle);
        keywordHits.addAll(keywordsInDescription);
        if (!keywordHits.isEmpty()) {
            reasons.add("Has your keywords: " + list(keywordHits));
        }

        // Location
        int locationPoints;
        Optional<String> place = LocationMatcher.match(profile.locations(), posting.location());
        if (place.isPresent()) {
            locationPoints = 15;
            reasons.add("In " + place.get());
        } else {
            // No preference, or the posting doesn't say (a wrong location was already excluded).
            locationPoints = profile.locations().isEmpty() ? 10 : 5;
        }

        // Graduation year (a mismatch was already excluded by the hard filters)
        int gradPoints = 10;
        if (profile.gradYear() != null) {
            Optional<int[]> range = Eligibility.gradYearRange(posting.title(), posting.description());
            if (range.isPresent()) {
                gradPoints = 15;
                reasons.add("For " + HardFilters.years(range.get()) + " graduates, like you");
            }
        }

        if (reasons.isEmpty()) {
            reasons.add("No skill or keyword matches");
        }
        return ScoreResult.scored(skillPoints + keywordPoints + locationPoints + gradPoints, reasons);
    }

    /** "Java, Python, SQL" or "Java, Python, SQL and 2 more". */
    private static String list(List<String> items) {
        if (items.size() <= 4) {
            return String.join(", ", items);
        }
        return String.join(", ", items.subList(0, 4)) + " and " + (items.size() - 4) + " more";
    }
}
