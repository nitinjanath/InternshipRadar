package com.internshipradar.ingest;

import java.util.List;
import java.util.Locale;

import org.springframework.web.util.HtmlUtils;

/** Small text helpers shared by sources and storage. */
public final class Text {

    private Text() {
    }

    /**
     * Turn a job description in HTML (possibly entity-escaped, as Greenhouse sends it)
     * into readable plain text with line breaks between paragraphs and list items.
     */
    public static String htmlToText(String html) {
        if (html == null || html.isBlank()) {
            return "";
        }
        // Greenhouse escapes the HTML once ("&lt;p&gt;"), so unescape to get real tags first.
        String s = HtmlUtils.htmlUnescape(html);
        s = s.replaceAll("(?i)<br\\s*/?>", "\n")
             .replaceAll("(?i)</(p|div|li|h[1-6]|ul|ol|tr)>", "\n")
             .replaceAll("(?i)<li[^>]*>", "• ")
             .replaceAll("<[^>]+>", "");
        // Now decode entities that were inside the HTML itself, like &amp; or &nbsp;.
        s = HtmlUtils.htmlUnescape(s).replace('\u00A0', ' ');
        s = s.replaceAll("[ \\t]+", " ")
             .replaceAll(" *\\n *", "\n")
             .replaceAll("\\n{3,}", "\n\n");
        return s.strip();
    }

    /**
     * Company name used to recognise the same company written differently:
     * "Scale AI, Inc." and "scale ai" both become "scale ai".
     */
    public static String normalizeCompany(String name) {
        String s = name.toLowerCase(Locale.ROOT)
                .replace("&", " and ")
                .replaceAll("[^a-z0-9 ]", " ")
                .replaceAll("\\s+", " ")
                .strip();
        s = s.replaceAll("( (inc|incorporated|llc|ltd|limited|corp|corporation|co|plc|gmbh))+$", "");
        return s.strip();
    }

    /** null for a blank string, otherwise the string without surrounding spaces. */
    public static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.strip();
    }

    /** Add a place to a location list unless it is blank or already there (case ignored). */
    public static void addPlace(List<String> places, String place) {
        String p = place == null ? "" : place.strip();
        if (!p.isEmpty() && places.stream().noneMatch(p::equalsIgnoreCase)) {
            places.add(p);
        }
    }

    /** Keep stored error text and raw responses to a sensible size. */
    public static String truncate(String s, int maxChars) {
        if (s == null || s.length() <= maxChars) {
            return s;
        }
        return s.substring(0, maxChars) + "… [truncated]";
    }
}
