package com.internshipradar.scoring;

import java.util.Collection;
import java.util.List;

import com.internshipradar.profile.Profile;

/**
 * Ranks a posting for a user. Each implementation has a version string that is stored with every
 * match, so results of different scorers can be compared (R16) and never mixed up.
 * Implementations must be deterministic: the same inputs always give the same result (R9).
 */
public interface Scorer {

    ScoreResult score(Profile profile, Posting posting);

    String version();

    /**
     * Called once before a batch of score() calls, outside any database transaction, so a scorer can do
     * slow work up front (embedding-v2 computes embeddings here). Return false if the scorer can't run
     * now: it is then skipped for this batch and its earlier results are kept.
     */
    default boolean prepare(List<Posting> postings, Collection<Profile> profiles) {
        return true;
    }
}
