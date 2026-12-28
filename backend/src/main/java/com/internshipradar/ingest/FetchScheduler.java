package com.internshipradar.ingest;

import java.util.List;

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

    public FetchScheduler(SourceRegistry registry, IngestService ingest) {
        this.registry = registry;
        this.ingest = ingest;
    }

    @Scheduled(initialDelayString = "${radar.fetch.initial-delay}", fixedDelayString = "${radar.fetch.interval}")
    public void runScheduled() {
        runAll(registry.currentSources());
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
