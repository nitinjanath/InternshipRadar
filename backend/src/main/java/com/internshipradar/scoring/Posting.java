package com.internshipradar.scoring;

/** The parts of a posting that scorers look at. */
public record Posting(long id, String company, String title, String location, String description, boolean internship) {

    /** A posting classified as an internship (most tests and callers). */
    public Posting(long id, String company, String title, String location, String description) {
        this(id, company, title, location, description, true);
    }

    public String titleOrEmpty() {
        return title == null ? "" : title;
    }

    public String descriptionOrEmpty() {
        return description == null ? "" : description;
    }
}
