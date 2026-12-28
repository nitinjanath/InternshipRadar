package com.internshipradar.scoring;

/** The parts of a posting that scorers look at. */
public record Posting(long id, String company, String title, String location, String description) {

    public String titleOrEmpty() {
        return title == null ? "" : title;
    }

    public String descriptionOrEmpty() {
        return description == null ? "" : description;
    }
}
