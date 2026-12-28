package com.internshipradar.ingest;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

import com.internshipradar.config.RadarProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Runs one fetch of one source from start to finish: check the on/off switch and backoff,
 * fetch, save, and record the result in sources and fetch_log.
 */
@Service
public class IngestService {

    public enum Outcome { SUCCESS, FAILED, SKIPPED_DISABLED, SKIPPED_BACKOFF }

    private static final Logger log = LoggerFactory.getLogger(IngestService.class);

    private final SourceStore sources;
    private final PostingStore postings;
    private final FetchLogStore fetchLog;
    private final BackoffPolicy backoff;
    private final Clock clock;

    public IngestService(SourceStore sources, PostingStore postings, FetchLogStore fetchLog,
                         RadarProperties props, Clock clock) {
        this.sources = sources;
        this.postings = postings;
        this.fetchLog = fetchLog;
        this.backoff = new BackoffPolicy(props.fetch().backoffBase(), props.fetch().backoffMax());
        this.clock = clock;
    }

    public Outcome run(PostingSource source, boolean enabled) {
        String id = source.id();
        sources.register(id, source.displayName(), enabled);
        if (!enabled) {
            return Outcome.SKIPPED_DISABLED;
        }
        SourceStore.SourceState state = sources.find(id).orElseThrow();
        Instant start = clock.instant();
        if (state.nextAttemptAt() != null && start.isBefore(state.nextAttemptAt())) {
            log.debug("Skipping {} until {} (backing off after {} failures)", id, state.nextAttemptAt(),
                    state.consecutiveFailures());
            return Outcome.SKIPPED_BACKOFF;
        }

        long logId = fetchLog.start(id, start);
        try {
            List<RawPosting> fetched = source.fetch();
            IngestCounts counts = postings.upsertAll(id, fetched, clock.instant());
            Instant end = clock.instant();
            sources.recordSuccess(id, end);
            fetchLog.succeed(logId, end, counts);
            log.info("Fetched {}: {} postings ({} new, {} updated, {} closed)", id, counts.fetched(),
                    counts.inserted(), counts.updated(), counts.closed());
            return Outcome.SUCCESS;
        } catch (SourceException | RuntimeException e) {
            // Any failure, expected or not, is recorded against this source only.
            int failures = state.consecutiveFailures() + 1;
            Instant end = clock.instant();
            Instant retryAt = end.plus(backoff.delayAfter(failures));
            String raw = e instanceof SourceException se ? se.rawResponse() : null;
            sources.recordFailure(id, failures, retryAt);
            fetchLog.fail(logId, end, e.getMessage(), raw);
            log.warn("Fetch of {} failed ({} in a row, next try after {}): {}", id, failures, retryAt, e.getMessage());
            return Outcome.FAILED;
        }
    }
}
