package com.internshipradar.scoring;

import com.internshipradar.classify.PostingRecomputer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Once the app has started: re-apply classification rules to stored postings, then re-score everyone,
 * in that order (scores depend on which postings are visible).
 */
@Component
public class StartupTasks {

    private static final Logger log = LoggerFactory.getLogger(StartupTasks.class);

    private final PostingRecomputer recomputer;
    private final MatchService matches;

    public StartupTasks(PostingRecomputer recomputer, MatchService matches) {
        this.recomputer = recomputer;
        this.matches = matches;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void run() {
        // A failure here is logged, not thrown: the app should still start, and the next fetch run re-scores.
        try {
            int changed = recomputer.recomputeAll();
            log.info("Recomputed internship flags and dedupe keys: {} postings changed", changed);
            matches.rescoreAll();
        } catch (RuntimeException e) {
            log.error("Start-up re-scoring failed; the next fetch run will try again", e);
        }
    }
}
