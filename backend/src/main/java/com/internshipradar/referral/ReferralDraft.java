package com.internshipradar.referral;

import java.util.ArrayList;
import java.util.List;

import com.internshipradar.autofill.ApplicantDetails;
import com.internshipradar.profile.Profile;

/**
 * R15: a short referral-request message built from a fixed template, filled with the posting and the
 * user's profile. No AI and nothing is sent: the app only shows the text for the user to copy and edit.
 * Anything the app doesn't know stays as a [placeholder] so it's obvious what to fill in.
 */
public final class ReferralDraft {

    public record Job(String title, String company, String url) {
    }

    public record Draft(String subject, String message) {
    }

    private ReferralDraft() {
    }

    public static Draft write(Job job, Profile profile, ApplicantDetails details, List<String> matchingSkills) {
        String first = blank(details.firstName()) ? "[your name]" : details.firstName();
        String fullName = blank(details.firstName()) ? "[Your name]"
                : (details.firstName() + " " + details.lastName()).strip();

        StringBuilder intro = new StringBuilder("I'm ").append(first).append(", ");
        intro.append(switch (profile.degree() == null ? "" : profile.degree()) {
            case "masters" -> "a master's student";
            case "phd" -> "a PhD student";
            default -> "a student";
        });
        if (!blank(details.school())) {
            intro.append(" at ").append(details.school());
        }
        if (!blank(details.major())) {
            intro.append(" studying ").append(details.major());
        }
        if (profile.gradYear() != null) {
            intro.append(" (graduating in ").append(profile.gradYear()).append(")");
        }
        intro.append(".");

        List<String> lines = new ArrayList<>();
        lines.add("Hi [their name],");
        lines.add("");
        lines.add(intro + " I'm applying for the " + job.title() + " role at " + job.company()
                + " and wanted to ask whether you'd be open to referring me.");
        if (!matchingSkills.isEmpty()) {
            lines.add("");
            lines.add("I think I'd be a good fit: I've worked with " + humanList(matchingSkills.subList(0,
                    Math.min(3, matchingSkills.size()))) + ", which the role asks for. [Add one line about a relevant project.]");
        }
        lines.add("");
        lines.add((blank(job.url()) ? "" : "Here's the posting: " + job.url() + ". ")
                + "I'm happy to send my resume or answer any questions, and I completely understand if you can't.");
        lines.add("");
        lines.add("Thanks so much,");
        lines.add(fullName);
        return new Draft("Referral for the " + job.title() + " role at " + job.company() + "?", String.join("\n", lines));
    }

    /** "Java", "Java and SQL", "Java, SQL and React". */
    static String humanList(List<String> items) {
        if (items.size() <= 1) {
            return String.join("", items);
        }
        return String.join(", ", items.subList(0, items.size() - 1)) + " and " + items.get(items.size() - 1);
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }
}
