package com.internshipradar.ingest;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CompaniesFileTest {

    @TempDir Path dir;

    @Test
    void readsBoardsReposAndDisabledIds() throws IOException {
        Path file = dir.resolve("companies.yml");
        Files.writeString(file, """
                greenhouse:
                  - Asana
                  - databricks
                  - "../../etc/passwd"
                lever:
                  palantir: Palantir
                  zoox:
                  "../x": Bad
                ashby:
                  - OpenAI
                github_lists:
                  - vanshb03/Summer2027-Internships
                  - "not a repo"
                  - "../etc"
                disabled:
                  - greenhouse:databricks
                """);

        CompaniesFile companies = CompaniesFile.load(file);

        assertThat(companies.greenhouseTokens()).containsExactly("asana", "databricks");
        assertThat(companies.leverSites()).containsExactly(
                Map.entry("palantir", "Palantir"), Map.entry("zoox", "zoox"));
        assertThat(companies.ashbyBoards()).containsExactly(Map.entry("openai", "openai"));
        assertThat(companies.githubLists()).containsExactly("vanshb03/Summer2027-Internships");
        assertThat(companies.disabledSourceIds()).containsExactly("greenhouse:databricks");
    }

    @Test
    void aMissingOrEmptyFileMeansNoSources() throws IOException {
        assertThat(CompaniesFile.load(dir.resolve("nope.yml")).greenhouseTokens()).isEmpty();

        Path empty = dir.resolve("empty.yml");
        Files.writeString(empty, "");
        assertThat(CompaniesFile.load(empty).greenhouseTokens()).isEmpty();
    }
}
