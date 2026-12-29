package com.internshipradar.ingest;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import com.internshipradar.config.RadarProperties;
import com.internshipradar.ingest.github.GitHubListSource;
import com.internshipradar.ingest.greenhouse.GreenhouseSource;
import org.springframework.stereotype.Component;

/**
 * Builds the list of sources to fetch. It re-reads companies.yml every time, so editing
 * the file takes effect at the next scheduled run without restarting the app.
 */
@Component
public class SourceRegistry {

    /** A source plus whether the user has it switched on. */
    public record Entry(PostingSource source, boolean enabled) {
    }

    private final RadarProperties props;
    private final PoliteHttpClient http;

    public SourceRegistry(RadarProperties props, PoliteHttpClient http) {
        this.props = props;
        this.http = http;
    }

    public List<Entry> currentSources() {
        CompaniesFile companies = CompaniesFile.load(Path.of(props.companiesFile()));
        List<Entry> entries = new ArrayList<>();
        for (String token : companies.greenhouseTokens()) {
            PostingSource source = new GreenhouseSource(token, http);
            entries.add(new Entry(source, !companies.disabledSourceIds().contains(source.id())));
        }
        for (String repo : companies.githubLists()) {
            PostingSource source = new GitHubListSource(repo, http);
            entries.add(new Entry(source, !companies.disabledSourceIds().contains(source.id())));
        }
        return entries;
    }
}
