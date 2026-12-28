package com.internshipradar.scoring;

import com.internshipradar.profile.Profile;

/**
 * Ranks a posting for a user. Each implementation has a version string that is stored with every
 * match, so results of different scorers can be compared (R16) and never mixed up.
 * Implementations must be deterministic: the same inputs always give the same result (R9).
 */
public interface Scorer {

    ScoreResult score(Profile profile, Posting posting);

    String version();
}
