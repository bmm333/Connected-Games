package com.connectedgames.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.context.TestPropertySource;

@TestPropertySource(properties = "gateway.max-request-size=1KB")
class GatewayRequestSizeTest extends GatewayHarness {

    private static final String PATH = "/api/tournament/tournaments";

    private static String body(int bytes) {
        return "x".repeat(bytes);
    }

    private HttpResponse<String> post(HttpRequest.BodyPublisher body, String token) throws Exception {
        HttpRequest.Builder request = request("GET", PATH, token, null)
                .header("Content-Type", "application/json")
                .POST(body);
        return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private static HttpRequest.BodyPublisher chunked(String body) {
        return HttpRequest.BodyPublishers
                .ofInputStream(() -> new ByteArrayInputStream(body.getBytes(StandardCharsets.UTF_8)));
    }

    private static void tooLarge(HttpResponse<String> response) {
        assertThat(response.statusCode()).as(response.body()).isEqualTo(413);
        assertThat(response.headers().firstValue("Content-Type").orElse("")).startsWith("application/problem+json");
        assertThat(response.body()).contains("\"status\":413");
        assertThat(reached()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 1023, 1024})
    void aBodyUpToTheLimitPasses(int bytes) throws Exception {
        HttpResponse<String> response = post(HttpRequest.BodyPublishers.ofString(body(bytes)), TestIdentity.player());

        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        assertThat(TOURNAMENT.received().get(0).body()).hasSize(bytes);
    }

    @ParameterizedTest
    @ValueSource(ints = {1025, 20000})
    void aLargerBodyIsRefused(int bytes) throws Exception {
        tooLarge(post(HttpRequest.BodyPublishers.ofString(body(bytes)), TestIdentity.player()));
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 1024})
    void aBodyOfUnknownLengthUpToTheLimitArrivesWhole(int bytes) throws Exception {
        String sent = "à".repeat(bytes / 2) + "x".repeat(bytes % 2);

        HttpResponse<String> response = post(chunked(sent), TestIdentity.player());

        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        assertThat(TOURNAMENT.received().get(0).body()).isEqualTo(sent);
    }

    @ParameterizedTest
    @ValueSource(ints = {1025, 20000})
    void aBodyOfUnknownLengthOverTheLimitIsRefused(int bytes) throws Exception {
        tooLarge(post(chunked(body(bytes)), TestIdentity.player()));
    }

    @Test
    void theSizeIsCheckedBeforeTheToken() throws Exception {
        tooLarge(post(HttpRequest.BodyPublishers.ofString(body(2000)), null));
    }

    @Test
    void aCallWithoutABodyIsNotTouched() throws Exception {
        assertThat(send("GET", PATH, TestIdentity.player()).statusCode()).isEqualTo(200);
    }
}
