package com.internshipradar.scoring;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Finds terms in text as whole words: "Java" matches "Java, Python" but not "JavaScript".
 * Terms with symbols (C++, C#, Node.js) work.
 *
 * Most terms ignore capitalisation ("java" finds "Java"). Some must match exactly as written, because
 * in lower case they are ordinary words:
 * - one- or two-letter terms ("Go" vs "go to market"),
 * - all-capital terms ("REST" vs "the rest of the team", "SQL", "AWS"),
 * - a few product names that are also English words ("Excel" vs "you will excel").
 *
 * Speed matters: re-scoring checks ~20 terms against ~5,000 descriptions of several KB each.
 * So all terms are combined into ONE pattern and each text is scanned once, instead of once per term.
 * Combined patterns are cached, because the same profile's terms are used for every posting.
 */
public final class TextMatch {

    /** "Not preceded/followed by a letter, digit, + or #": a word boundary that also works for C++ and C#. */
    private static final String BEFORE = "(?<![\\p{L}\\p{N}+#])";
    private static final String AFTER = "(?![\\p{L}\\p{N}+#])";

    private static final Set<String> EXACT_CASE_WORDS = Set.of("Excel", "Spark", "Swift", "Unity", "Dart", "Rust", "Flutter");

    private static final int CACHE_SIZE = 256;
    private static final Map<List<String>, Pattern> CACHE = Collections.synchronizedMap(
            new LinkedHashMap<>(CACHE_SIZE, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<List<String>, Pattern> eldest) {
                    return size() > CACHE_SIZE;
                }
            });

    private TextMatch() {
    }

    public static boolean contains(String text, String term) {
        return !findAll(text, List.of(term)).isEmpty();
    }

    /** The terms that occur in the text, in the order of the terms list. */
    public static List<String> findAll(String text, List<String> terms) {
        if (text == null || text.isEmpty() || terms.isEmpty()) {
            return List.of();
        }
        Set<String> foundLower = new LinkedHashSet<>();
        Set<String> foundExact = new LinkedHashSet<>();
        Matcher m = CACHE.computeIfAbsent(List.copyOf(terms), TextMatch::compile).matcher(text);
        while (m.find()) {
            foundExact.add(m.group());
            foundLower.add(m.group().toLowerCase(Locale.ROOT));
        }
        List<String> found = new ArrayList<>();
        for (String term : terms) {
            String t = term.strip();
            // An exact-case term only counts if it appeared with exactly that capitalisation.
            boolean present = exactCase(t) ? foundExact.contains(t) : foundLower.contains(t.toLowerCase(Locale.ROOT));
            if (present) {
                found.add(term);
            }
        }
        return found;
    }

    private static Pattern compile(List<String> terms) {
        List<String> longTerms = new ArrayList<>();   // matched ignoring case
        List<String> shortTerms = new ArrayList<>();  // matched exactly as written
        // Longest first, so "Spring Boot" is preferred over "Spring" at the same position.
        terms.stream()
                .map(String::strip)
                .filter(t -> !t.isEmpty())
                .distinct()
                .sorted(Comparator.comparingInt(String::length).reversed())
                .forEach(t -> (exactCase(t) ? shortTerms : longTerms).add(Pattern.quote(t)));
        List<String> alternatives = new ArrayList<>();
        if (!longTerms.isEmpty()) {
            alternatives.add("(?i:" + String.join("|", longTerms) + ")");
        }
        alternatives.addAll(shortTerms);
        if (alternatives.isEmpty()) {
            return Pattern.compile("(?!)"); // matches nothing
        }
        return Pattern.compile(BEFORE + "(?:" + String.join("|", alternatives) + ")" + AFTER);
    }

    static boolean exactCase(String term) {
        boolean hasLetter = term.chars().anyMatch(Character::isLetter);
        boolean allCaps = hasLetter && term.chars().noneMatch(Character::isLowerCase);
        return term.length() <= 2 || allCaps || EXACT_CASE_WORDS.contains(term);
    }
}
