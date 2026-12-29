package com.internshipradar.autofill;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.internshipradar.config.RadarProperties;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Runs the Claude client against a local fake of POST /v1/messages, so no real API call or key is needed. */
class ClaudeAnswerDrafterTest {

    static final DraftPrompt PROMPT = new DraftPrompt("School: State U", "Built a Java REST API for a club.",
            "Acme", "Software Engineer Intern", "We build \"rockets\".", "Why do you want to work here?");

    HttpServer server;
    String baseUrl;
    Map<String, String> seenHeaders = new ConcurrentHashMap<>();
    volatile String seenBody;
    volatile int status = 200;
    volatile String reply;

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/messages", exchange -> {
            exchange.getRequestHeaders().forEach((k, v) -> seenHeaders.put(k.toLowerCase(), v.get(0)));
            seenBody = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            byte[] bytes = reply.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
        baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    ClaudeAnswerDrafter drafter(String key) {
        return new ClaudeAnswerDrafter(new RadarProperties(null, null, null, null, false, null, null,
                new RadarProperties.Ai(key, baseUrl + "/", "claude-opus-5-5", 30), null));
    }

    @Test
    void sendsAWellFormedRequestAndReturnsOnlyTheTextBlocks() throws Exception {
        reply = """
                {"type":"message","stop_reason":"end_turn","content":[
                  {"type":"thinking","thinking":""},
                  {"type":"text","text":"  I want to build tools people rely on.  "}]}""";

        String draft = drafter("sk-test").draft(PROMPT);

        assertThat(draft).isEqualTo("I want to build tools people rely on.");
        assertThat(seenHeaders).containsEntry("x-api-key", "sk-test")
                .containsEntry("anthropic-version", "2026-10-21")
                .containsEntry("anthropic-beta", "server-side-fallback-2026-07-01");
        JsonNode body = new ObjectMapper().readTree(seenBody);
        assertThat(body.path("model").asText()).isEqualTo("claude-opus-5-5");
        assertThat(body.path("fallbacks").asText()).isEqualTo("default");
        assertThat(body.path("output_config").path("effort").asText()).isEqualTo("medium");
        assertThat(body.path("system").asText()).contains("Never invent");
        String user = body.path("messages").get(0).path("content").asText();
        assertThat(user).contains("<resume>\nBuilt a Java REST API for a club.\n</resume>")
                .contains("<question>\nWhy do you want to work here?\n</question>")
                .contains("<job_posting company=\"Acme\" title=\"Software Engineer Intern\">");
    }

    @Test
    void errorsBecomeMessagesTheUserCanAct_on() {
        status = 401;
        reply = "{\"type\":\"error\",\"error\":{\"type\":\"authentication_error\",\"message\":\"invalid x-api-key\"}}";
        assertThatThrownBy(() -> drafter("bad").draft(PROMPT)).hasMessageContaining("rejected the API key");

        status = 529;
        reply = "{\"type\":\"error\",\"error\":{\"type\":\"overloaded_error\"}}";
        assertThatThrownBy(() -> drafter("k").draft(PROMPT)).hasMessageContaining("busy");

        status = 200;
        reply = "{\"stop_reason\":\"refusal\",\"content\":[]}";
        assertThatThrownBy(() -> drafter("k").draft(PROMPT)).hasMessageContaining("declined");

        reply = "not json";
        assertThatThrownBy(() -> drafter("k").draft(PROMPT)).hasMessageContaining("unexpected reply");
    }

    @Test
    void withoutAKeyDraftingIsOffAndNothingIsSent() {
        reply = "{}";
        ClaudeAnswerDrafter off = drafter("  ");
        assertThat(off.enabled()).isFalse();
        assertThatThrownBy(() -> off.draft(PROMPT)).hasMessageContaining("ANTHROPIC_API_KEY");
        assertThat(seenBody).isNull();
    }

    @Test
    void quotesInPageTextCantBreakOutOfTheTagAttributes() {
        DraftPrompt tricky = new DraftPrompt("", "", "Acme\" evil=\"1", "Intern\nNew line", "", "Q");
        assertThat(tricky.userMessage())
                .contains("company=\"Acme' evil='1\" title=\"Intern New line\"")
                .contains("(no description was available)");
    }
}
