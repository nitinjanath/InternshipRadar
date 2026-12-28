package com.internshipradar.classify;

import java.util.regex.Pattern;

/**
 * Decides whether a posting is an internship (R5), using plain rules on the title and description.
 *
 * 1. Title says intern / internship / co-op, and isn't one of the known look-alikes
 *    ("Intern Program Manager", "Co-op Marketing") → internship.
 * 2. Title only hints at a student role ("Student Researcher", "Summer 2027") and the
 *    description says "intern" or "internship" → internship.
 * 3. Otherwise → not an internship.
 *
 * Word boundaries (\b) are what stop "Internal", "International" and "Internet" from matching "intern".
 */
public final class InternshipClassifier {

    private static final Pattern TITLE_INTERN = Pattern.compile(
            "\\b(intern|internship|internships|co-?op|summer analyst|summer associate)\\b",
            Pattern.CASE_INSENSITIVE);

    /** Jobs that are about interns or use the word differently, but aren't internships. */
    private static final Pattern TITLE_LOOKALIKE = Pattern.compile(
            "\\b(intern(ship)?s? (program|programs|recruiter|recruiting|coordinator|manager))\\b"
                    + "|\\bco-?op (marketing|advertising|funds?)\\b",
            Pattern.CASE_INSENSITIVE);

    private static final Pattern TITLE_STUDENT_HINT = Pattern.compile(
            "\\b(student|undergrad(uate)?|(summer|fall|spring|winter) 20\\d\\d)\\b",
            Pattern.CASE_INSENSITIVE);

    private static final Pattern DESCRIPTION_INTERN = Pattern.compile(
            "\\b(intern|internship|co-?op)\\b",
            Pattern.CASE_INSENSITIVE);

    private InternshipClassifier() {
    }

    public static boolean isInternship(String title, String description) {
        if (title == null || title.isBlank()) {
            return false;
        }
        if (TITLE_LOOKALIKE.matcher(title).find()) {
            return false;
        }
        if (TITLE_INTERN.matcher(title).find()) {
            return true;
        }
        return TITLE_STUDENT_HINT.matcher(title).find()
                && description != null
                && DESCRIPTION_INTERN.matcher(description).find();
    }
}
