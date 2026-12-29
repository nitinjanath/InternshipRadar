package com.internshipradar.ingest;

import java.util.List;

import com.internshipradar.alerts.AlertService;
import com.internshipradar.scoring.MatchService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Every radar.fetch.interval (default 30 minutes), fetch every source one after another.
 * Each source runs inside its own try/catch, so one broken source never stops the rest (R6).
 * Turned off in tests with radar.fetch.scheduler-enabled=false.
 */
@Component
@ConditionalOnProperty(name = "radar.fetch.scheduler-enabled", havingValue = "true")
public class FetchScheduler {

    private static final Logger log = LoggerFactory.getLogger(FetchScheduler.class);

    private final SourceRegistry registry;
    private final IngestService ingest;
    private final MatchService matches;
    private final AlertService alerts;

    public FetchScheduler(SourceRegistry registry, IngestService ingest, MatchService matches, AlertService alerts) {
        this.registry = registry;
        this.ingest = ingest;
        this.matches = matches;
        this.alerts = alerts;
    }

    /** Fetch everything, re-score every user against the updated postings, then email new strong matches. */
    @Scheduled(initialDelayString = "${radar.fetch.initial-delay}", fixedDelayString = "${radar.fetch.interval}")
    public void runScheduled() {
        runAll(registry.currentSources());
        try {
            matches.rescoreAll();
        } catch (RuntimeException e) {
            log.error("Re-scoring after the fetch run failed", e);
            return; // alerts read the scores, so don't send any based on stale ones
        }
        try {
            alerts.runAll();
        } catch (RuntimeException e) {
            log.error("Sending alerts after the fetch run failed", e);
        }
    }

    public void runAll(List<SourceRegistry.Entry> entries) {
        log.info("Starting fetch of {} sources", entries.size());
        for (SourceRegistry.Entry entry : entries) {
            try {
                ingest.run(entry.source(), entry.enabled());
            } catch (RuntimeException e) {
                // IngestService already records fetch failures; this only catches bugs like a lost DB connection.
                log.error("Unexpected error while fetching {}", entry.source().id(), e);
            }
        }
        log.info("Finished fetch run");
    }
}
