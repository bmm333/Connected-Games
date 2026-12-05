package com.connectedgames.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "gateway.http.read-timeout=1s")
class GatewayFailureTest {

    private static final FakeService MATCH = new FakeService("match");
    private static final FakeService TOURNAMENT = new FakeService("tournament");
    private static final FakeService BROKEN = new FakeService("catalog");
    private static final int CLOSED = closedPort();

    @DynamicPropertySource
    static void services(DynamicPropertyRegistry registry) {
        registry.add("gateway.services.match", MATCH::url);
        registry.add("gateway.services.tournament", TOURNAMENT::url);
        registry.add("gateway.services.catalog", BROKEN::url);
        registry.add("gateway.services.stats", () -> "http://localhost:" + CLOSED);
        TestIdentity.trust(registry);
    }

    @Value("${local.server.port}")
    private int port;

    private final HttpClient http = HttpClient.newHttpClient();

    private static int closedPort() {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void pause(Duration duration) {
        try {
            Thread.sleep(duration);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    @BeforeEach
    void forget() {
        MATCH.reset();
        TOURNAMENT.reset();
        BROKEN.reset();
    }

    private HttpRequest.Builder request(String path) {
        return HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Authorization", "Bearer " + TestIdentity.player());
    }

    private HttpResponse<String> get(String path) throws Exception {
        return http.send(request(path).build(), HttpResponse.BodyHandlers.ofString());
    }

    private static void problem(HttpResponse<String> response, int status) {
        assertThat(response.statusCode()).as(response.body()).isEqualTo(status);
        assertThat(response.headers().firstValue("Content-Type").orElse("")).startsWith("application/problem+json");
        assertThat(response.body()).contains("\"status\":" + status).doesNotContain("localhost");
    }

    @Test
    void aServiceThatIsDownIsUnavailable() throws Exception {
        problem(get("/api/stats/leaderboards"), 503);
    }

    @Test
    void aServiceThatDoesNotAnswerInTimeIsATimeout() throws Exception {
        TOURNAMENT.answers(exchange -> {
            pause(Duration.ofSeconds(3));
            FakeService.reply(exchange, 200, "application/json", "{}");
        });

        problem(get("/api/tournament/tournaments"), 504);
    }

    @Test
    void aServiceThatHangsUpIsABadGateway() throws Exception {
        BROKEN.answers(exchange -> exchange.close());

        problem(get("/api/catalog/organizations"), 502);
    }

    @Test
    void theOtherServicesKeepAnswering() throws Exception {
        get("/api/stats/leaderboards");

        assertThat(get("/api/tournament/tournaments").statusCode()).isEqualTo(200);
    }

    @Test
    void theEventsOfAMatchArriveAsTheyHappenAndOutliveTheTimeout() throws Exception {
        MATCH.answers(exchange -> {
            exchange.getResponseHeaders().set("Content-Type", "text/event-stream");
            exchange.sendResponseHeaders(200, 0);
            OutputStream out = exchange.getResponseBody();
            out.write("data: first\n\n".getBytes(StandardCharsets.UTF_8));
            out.flush();
            pause(Duration.ofSeconds(3));
            out.write("data: second\n\n".getBytes(StandardCharsets.UTF_8));
            out.flush();
            exchange.close();
        });
        Instant start = Instant.now();

        HttpResponse<InputStream> response = http.send(
                request("/api/match/tables/abc/live").header("Accept", "text/event-stream").build(),
                HttpResponse.BodyHandlers.ofInputStream());

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue("Content-Type").orElse("")).startsWith("text/event-stream");
        List<String> events = new ArrayList<>();
        List<Long> arrivals = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(response.body(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.startsWith("data:")) {
                    events.add(line);
                    arrivals.add(Duration.between(start, Instant.now()).toMillis());
                }
            }
        }
        assertThat(events).containsExactly("data: first", "data: second");
        assertThat(arrivals.get(0)).isLessThan(2000);
        assertThat(arrivals.get(1)).isGreaterThanOrEqualTo(2500);
    }

    @Test
    void onlyTheLiveStreamIsAllowedToLast() throws Exception {
        MATCH.answers(exchange -> {
            pause(Duration.ofSeconds(3));
            FakeService.reply(exchange, 200, "application/json", "{}");
        });

        problem(get("/api/match/tables/abc/current-match"), 504);
    }
}
