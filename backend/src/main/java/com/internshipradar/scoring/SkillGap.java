package com.internshipradar.scoring;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Which skills a posting asks for that you have, and which you don't (shown on the posting's details).
 * "Asks for" means the posting's title or description mentions the skill. You have a skill if it's in your
 * profile's skills or your resume. Missing ones only come from the shared vocabulary, so ordinary words in
 * a description never show up as gaps, and neither does the company's own name (Figma at Figma).
 */
public final class SkillGap {

    public record Result(List<String> matched, List<String> missing) {
    }

    private SkillGap() {
    }

    public static Result compare(List<String> yourSkills, String postingText, String company) {
        String companyName = company == null ? "" : company.strip().toLowerCase(Locale.ROOT);
        String text = postingText == null ? "" : postingText;
        List<String> matched = TextMatch.findAll(text, yourSkills);
        Set<String> have = yourSkills.stream().map(s -> s.toLowerCase(Locale.ROOT)).collect(Collectors.toSet());
        List<String> missing = new ArrayList<>();
        for (String term : TextMatch.findAll(text, SkillVocabulary.TERMS)) {
            String lower = term.toLowerCase(Locale.ROOT);
            if (!have.contains(lower) && !lower.equals(companyName)) {
                missing.add(term);
            }
        }
        return new Result(matched, missing);
    }
}
