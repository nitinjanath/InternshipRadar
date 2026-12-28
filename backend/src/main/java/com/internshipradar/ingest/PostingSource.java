package com.internshipradar.ingest;

import java.util.List;

/**
 * One place postings come from. Adding a new kind of source means writing one class that
 * implements this interface; the scheduler, storage and UI don't change.
 */
public interface PostingSource {

    /** Stable id stored in the database, e.g. "greenhouse:asana". Never change it once used. */
    String id();

    /** Fetch every posting currently listed. Throw SourceException if the source can't be read. */
    List<RawPosting> fetch() throws SourceException;

    /** Human-friendly name for the health page. */
    default String displayName() {
        return id();
    }
}
