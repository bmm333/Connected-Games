package com.connectedgames.match.infrastructure;

import com.connectedgames.match.MatchApplication;
import com.connectedgames.match.MosquittoTestConfiguration;
import com.connectedgames.match.TestcontainersConfiguration;
import com.connectedgames.match.application.port.out.MatchChangeNotifier;
import com.connectedgames.match.domain.MatchId;
import com.connectedgames.match.domain.TableId;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

@Import({TestcontainersConfiguration.class, MosquittoTestConfiguration.class})
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class MatchCopiesLiveTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final int GOALS = 10;

    @Autowired PostgreSQLContainer postgres;
    @Autowired PlatformTransactionManager transactions;
    @Autowired MatchChangeNotifier notifier;
    @LocalServerPort int portA;
    @Value("${match.mqtt.url}") String brokerUrl;

    private final UUID venue = UUID.randomUUID();
    private HttpClient http;
    private UUID table;
    private UUID match;
    private final BlockingQueue<String> acks = new LinkedBlockingQueue<>();
    private ConfigurableApplicationContext copyB;
    private MqttClient hub;

    @BeforeAll
    void startTheSecondCopyAndTheHub() throws Exception {
        copyB = new SpringApplicationBuilder(MatchApplication.class).run(
                "--server.port=0",
                "--spring.datasource.url=" + postgres.getJdbcUrl(),
                "--spring.datasource.username=" + postgres.getUsername(),
                "--spring.datasource.password=" + postgres.getPassword(),
                "--match.mqtt.url=" + brokerUrl);
        hub = new MqttClient(brokerUrl, "live-copies-hub-" + UUID.randomUUID(), null);
        hub.connect();
        hub.subscribe("venues/" + venue + "/hub/ack", 1,
                (topic, message) -> acks.add(new String(message.getPayload(), StandardCharsets.UTF_8)));
    }

    @AfterAll
    void stopThem() throws Exception {
        hub.disconnect();
        hub.close();
        copyB.close();
    }

    @BeforeEach
    void takeAnotherTable() {
        http = HttpClient.newHttpClient();
        table = UUID.randomUUID();
        match = UUID.randomUUID();
    }

    @AfterEach
    void closeTheScreens() {
        http.shutdownNow();
    }

    private BlockingQueue<JsonNode> openAScreenOn(int port) {
        BlockingQueue<JsonNode> screen = new LinkedBlockingQueue<>();
        HttpRequest request = HttpRequest.newBuilder(
                        URI.create("http://localhost:%d/api/match/tables/%s/live".formatted(port, table)))
                .header("Accept", "text/event-stream").build();
        http.sendAsync(request, HttpResponse.BodyHandlers.ofLines()).thenAccept(response -> {
            try (Stream<String> lines = response.body()) {
                lines.filter(line -> line.startsWith("data:"))
                        .forEach(line -> screen.add(JSON.readTree(line.substring("data:".length()))));
            }
        });
        return screen;
    }

    private int portB() {
        return copyB.getEnvironment().getRequiredProperty("local.server.port", Integer.class);
    }

    private void publish(int seq, String type, String payload) throws Exception {
        String json = """
                {"eventId":"%s","tenantId":"acme","venueId":"%s","tableId":"%s","matchId":"%s",
                 "seq":%d,"type":"%s","occurredAt":"2026-11-16T20:00:00Z","source":"CAMERA","payload":%s}"""
                .formatted(UUID.randomUUID(), venue, table, match, seq, type, payload);
        hub.publish("venues/%s/tables/%s/matches/%s/events".formatted(venue, table, match),
                json.getBytes(StandardCharsets.UTF_8), 1, false);
        assertThat(acks.poll(10, TimeUnit.SECONDS)).as("ack of event " + seq).isNotNull();
    }

    private void startTheMatch() throws Exception {
        publish(1, "MatchStarted", """
                {"gameTypeId":"00000000-0000-4000-8000-0000000000b1","mode":"INDIVIDUAL","pointsToWin":50,
                 "sides":[{"side":"RED"},{"side":"BLUE"}]}""");
    }

    private void cancelTheMatch(int seq) throws Exception {
        publish(seq, "MatchEnded", """
                {"reason":"CANCELLED","finalScore":[{"side":"RED","score":0},{"side":"BLUE","score":0}]}""");
    }

    private static void waitForRed(BlockingQueue<JsonNode> screen, int score) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
        JsonNode last = null;
        while (System.nanoTime() < deadline) {
            JsonNode next = screen.poll(200, TimeUnit.MILLISECONDS);
            if (next != null) {
                last = next;
                if (red(next) == score) {
                    return;
                }
            }
        }
        throw new AssertionError("RED never got to " + score + " on the screen, last seen: " + last);
    }

    private static int red(JsonNode match) {
        for (JsonNode side : match.get("sides")) {
            if (side.get("side").asString().equals("RED")) {
                return side.get("score").asInt();
            }
        }
        throw new AssertionError("no side RED");
    }

    private void stopTheConnectionsThatListen() throws Exception {
        try (var connection = postgres.createConnection("");
             var statement = connection.createStatement();
             var killed = statement.executeQuery("""
                     SELECT count(*) FROM (SELECT pg_terminate_backend(pid) FROM pg_stat_activity
                     WHERE application_name = 'match-changes') AS stopped""")) {
            killed.next();
            assertThat(killed.getInt(1)).as("one connection that listens per copy").isEqualTo(2);
        }
    }

    @Test
    void everyGoalReachesTheScreensOfBothCopies() throws Exception {
        BlockingQueue<JsonNode> onA = openAScreenOn(portA);
        BlockingQueue<JsonNode> onB = openAScreenOn(portB());
        startTheMatch();
        waitForRed(onA, 0);
        waitForRed(onB, 0);

        for (int goal = 1; goal <= GOALS; goal++) {
            publish(goal + 1, "GoalScored", "{\"side\":\"RED\"}");
            waitForRed(onA, goal);
            waitForRed(onB, goal);
        }
    }

    @Test
    void aGoalScoredWhileACopyDoesNotListenIsShownWhenItListensAgain() throws Exception {
        BlockingQueue<JsonNode> onA = openAScreenOn(portA);
        BlockingQueue<JsonNode> onB = openAScreenOn(portB());
        startTheMatch();
        waitForRed(onA, 0);
        waitForRed(onB, 0);

        stopTheConnectionsThatListen();
        publish(2, "GoalScored", "{\"side\":\"RED\"}");

        waitForRed(onA, 1);
        waitForRed(onB, 1);
    }

    @Test
    void aMatchThatEndsWhileACopyDoesNotListenIsShownAsEnded() throws Exception {
        BlockingQueue<JsonNode> onA = openAScreenOn(portA);
        BlockingQueue<JsonNode> onB = openAScreenOn(portB());
        startTheMatch();
        waitForRed(onA, 0);
        waitForRed(onB, 0);

        stopTheConnectionsThatListen();
        cancelTheMatch(2);

        waitForTheEnd(onA);
        waitForTheEnd(onB);
    }

    @Test
    void aScreenOpenedDuringTheMatchSeesTheEndItMissed() throws Exception {
        startTheMatch();
        BlockingQueue<JsonNode> onA = openAScreenOn(portA);
        BlockingQueue<JsonNode> onB = openAScreenOn(portB());
        waitForRed(onA, 0);
        waitForRed(onB, 0);

        stopTheConnectionsThatListen();
        cancelTheMatch(2);

        waitForTheEnd(onA);
        waitForTheEnd(onB);
    }

    @Test
    void anEventThatIsRolledBackIsNotShown() throws Exception {
        BlockingQueue<JsonNode> onA = openAScreenOn(portA);
        startTheMatch();
        waitForRed(onA, 0);

        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            notifier.matchChanged(new TableId(table), new MatchId(match));
            status.setRollbackOnly();
        });
        assertThat(onA.poll(1, TimeUnit.SECONDS)).isNull();

        new TransactionTemplate(transactions).executeWithoutResult(
                status -> notifier.matchChanged(new TableId(table), new MatchId(match)));
        assertThat(onA.poll(10, TimeUnit.SECONDS)).isNotNull();
    }

    private static void waitForTheEnd(BlockingQueue<JsonNode> screen) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
        while (System.nanoTime() < deadline) {
            JsonNode next = screen.poll(200, TimeUnit.MILLISECONDS);
            if (next != null && !next.get("status").asString().equals("IN_PROGRESS")) {
                return;
            }
        }
        throw new AssertionError("the end of the match never got to the screen");
    }
}
