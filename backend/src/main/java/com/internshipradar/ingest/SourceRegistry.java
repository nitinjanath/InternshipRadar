package com.internshipradar.ingest;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import com.internshipradar.config.RadarProperties;
import com.internshipradar.ingest.ashby.AshbySource;
import com.internshipradar.ingest.github.GitHubListSource;
import com.internshipradar.ingest.greenhouse.GreenhouseSource;
import com.internshipradar.ingest.lever.LeverSource;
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
        List<PostingSource> sources = new ArrayList<>();
        companies.greenhouseTokens().forEach(token -> sources.add(new GreenhouseSource(token, http)));
        companies.leverSites().forEach((site, company) -> sources.add(new LeverSource(site, company, http)));
        companies.ashbyBoards().forEach((board, company) -> sources.add(new AshbySource(board, company, http)));
        companies.githubLists().forEach(repo -> sources.add(new GitHubListSource(repo, http)));
        return sources.stream()
                .map(source -> new Entry(source, !companies.disabledSourceIds().contains(source.id())))
                .toList();
    }
}
