package com.internshipradar.ingest;

import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.yaml.snakeyaml.Yaml;

/**
 * Reads config/companies.yml, the list of job boards the user wants watched:
 *
 * <pre>
 * greenhouse:
 *   - asana
 *   - databricks
 * disabled:              # optional: source ids to switch off without deleting them
 *   - greenhouse:databricks
 * </pre>
 */
public record CompaniesFile(List<String> greenhouseTokens, Set<String> disabledSourceIds) {

    private static final Logger log = LoggerFactory.getLogger(CompaniesFile.class);

    /** Board tokens go into a URL, so only allow the characters real tokens use. */
    private static final Pattern VALID_TOKEN = Pattern.compile("[a-z0-9][a-z0-9_-]*");

    public static CompaniesFile empty() {
        return new CompaniesFile(List.of(), Set.of());
    }

    public static CompaniesFile load(Path path) {
        if (!Files.exists(path)) {
            log.warn("Companies file {} not found; no company boards will be fetched", path.toAbsolutePath());
            return empty();
        }
        try (Reader reader = Files.newBufferedReader(path)) {
            Object parsed = new Yaml().load(reader);
            if (!(parsed instanceof Map<?, ?> map)) {
                return empty();
            }
            List<String> tokens = new ArrayList<>();
            for (String token : stringList(map.get("greenhouse"))) {
                String t = token.strip().toLowerCase();
                if (VALID_TOKEN.matcher(t).matches()) {
                    tokens.add(t);
                } else {
                    log.warn("Ignoring invalid Greenhouse board token '{}' in {}", token, path);
                }
            }
            return new CompaniesFile(List.copyOf(tokens), Set.copyOf(stringList(map.get("disabled"))));
        } catch (IOException | RuntimeException e) {
            log.error("Could not read companies file {}: {}", path, e.getMessage());
            return empty();
        }
    }

    private static List<String> stringList(Object value) {
        if (!(value instanceof List<?> list)) {
            return List.of();
        }
        return list.stream().filter(v -> v != null).map(Object::toString).toList();
    }
}
