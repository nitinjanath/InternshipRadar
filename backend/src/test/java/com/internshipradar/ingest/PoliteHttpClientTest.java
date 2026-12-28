package com.internshipradar.ingest;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.time.Duration;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

class PoliteHttpClientTest {

    @Test
    void requestsToTheSameHostAreSpacedOut() throws Exception {
        HttpServer server = startServer();
        try {
            String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/";
            PoliteHttpClient http = new PoliteHttpClient("TestAgent/1.0", Duration.ofMillis(300));

            long start = System.nanoTime();
            http.get(url);
            http.get(url);
            http.get(url);
            Duration elapsed = Duration.ofNanos(System.nanoTime() - start);

            // Three requests need at least two gaps between them.
            assertThat(elapsed).isGreaterThanOrEqualTo(Duration.ofMillis(600));
        } finally {
            server.stop(0);
        }
    }

    private static HttpServer startServer() throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            exchange.sendResponseHeaders(200, 2);
            exchange.getResponseBody().write("{}".getBytes());
            exchange.close();
        });
        server.start();
        return server;
    }
}
