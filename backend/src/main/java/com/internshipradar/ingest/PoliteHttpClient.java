package com.internshipradar.ingest;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;

import com.internshipradar.config.RadarProperties;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * The only way sources make HTTP requests. It is "polite" in two ways:
 * every request carries a descriptive User-Agent, and requests to the same host are spaced
 * at least minRequestGap apart, so we never hammer a site.
 */
@Component
public class PoliteHttpClient {

    private final HttpClient client = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();
    private final String userAgent;
    private final Duration minGap;
    private final Map<String, Long> lastRequestAtByHost = new HashMap<>();

    @Autowired // the constructor Spring uses; the other one is for tests
    public PoliteHttpClient(RadarProperties props) {
        this(props.userAgent(), props.fetch().minRequestGap());
    }

    public PoliteHttpClient(String userAgent, Duration minGap) {
        this.userAgent = userAgent;
        this.minGap = minGap;
    }

    /** GET a URL and return the body. Any non-2xx status becomes a SourceException. */
    public String get(String url) throws SourceException {
        URI uri = URI.create(url);
        waitForTurn(uri.getHost());
        HttpRequest request = HttpRequest.newBuilder(uri)
                .timeout(Duration.ofSeconds(60))
                .header("User-Agent", userAgent)
                .header("Accept", "application/json, text/plain, */*")
                .GET()
                .build();
        try {
            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() / 100 != 2) {
                throw new SourceException("HTTP " + response.statusCode() + " from " + uri.getHost(), response.body());
            }
            return response.body();
        } catch (IOException e) {
            throw new SourceException("Network error contacting " + uri.getHost() + ": " + e.getMessage(), null, e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new SourceException("Interrupted while contacting " + uri.getHost(), null, e);
        }
    }

    /** Sleep, if needed, so this host sees at most one request per minGap. */
    private synchronized void waitForTurn(String host) throws SourceException {
        long now = System.nanoTime();
        Long last = lastRequestAtByHost.get(host);
        if (last != null) {
            long waitNanos = last + minGap.toNanos() - now;
            if (waitNanos > 0) {
                try {
                    Thread.sleep(Duration.ofNanos(waitNanos));
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new SourceException("Interrupted while waiting to contact " + host, null, e);
                }
            }
        }
        lastRequestAtByHost.put(host, System.nanoTime());
    }
}
