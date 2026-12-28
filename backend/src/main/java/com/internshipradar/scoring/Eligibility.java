package com.internshipradar.scoring;

import java.util.Optional;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads who a posting is for, from its own wording:
 * - graduation years ("Grad Year: Spring 2028", "graduating between December 2027 and June 2028")
 * - degree level ("PhD Intern", "Master's Data Science Internship", "MBA Intern")
 */
public final class Eligibility {

    /** A graduation phrase followed (within the same sentence) by the text that may hold years. */
    private static final Pattern GRAD_PHRASE = Pattern.compile(
            "(graduat\\w*|grad year|grad date|class of)([^.;\\n]{0,100})", Pattern.CASE_INSENSITIVE);
    private static final Pattern YEAR = Pattern.compile("\\b20\\d\\d\\b");

    private static final Pattern PHD = Pattern.compile("\\bph\\.?d\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern MASTERS = Pattern.compile("\\b(master'?s|mba)\\b", Pattern.CASE_INSENSITIVE);

    private Eligibility() {
    }

    /** Range of graduation years the posting mentions, e.g. [2027, 2028]; empty if it doesn't say. */
    public static Optional<int[]> gradYearRange(String title, String description) {
        TreeSet<Integer> years = new TreeSet<>();
        for (String text : new String[] {title, description}) {
            if (text == null) {
                continue;
            }
            Matcher phrase = GRAD_PHRASE.matcher(text);
            while (phrase.find()) {
                Matcher year = YEAR.matcher(phrase.group(2));
                while (year.find()) {
                    years.add(Integer.parseInt(year.group()));
                }
            }
        }
        return years.isEmpty() ? Optional.empty() : Optional.of(new int[] {years.first(), years.last()});
    }

    /** "phd", "masters" or empty, from the title only (descriptions often mention degrees in passing). */
    public static Optional<String> requiredDegree(String title) {
        if (title == null) {
            return Optional.empty();
        }
        if (PHD.matcher(title).find()) {
            return Optional.of("phd");
        }
        if (MASTERS.matcher(title).find()) {
            return Optional.of("masters");
        }
        return Optional.empty();
    }

    /** Does someone with this degree qualify? A PhD student qualifies for Master's roles too. */
    public static boolean degreeQualifies(String userDegree, String required) {
        if (userDegree == null || required == null) {
            return true;
        }
        return switch (required) {
            case "phd" -> userDegree.equals("phd");
            case "masters" -> userDegree.equals("masters") || userDegree.equals("phd");
            default -> true;
        };
    }
}
