package com.connectedgames.match;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import com.connectedgames.match.application.port.out.HubStateRepository;
import com.connectedgames.match.domain.TableId;
import com.connectedgames.match.domain.VenueId;
import com.connectedgames.match.domain.hub.HubState;
import com.connectedgames.match.domain.hub.HubStatus;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

@Import({TestcontainersConfiguration.class, MosquittoTestConfiguration.class})
@SpringBootTest
@AutoConfigureMockMvc
class SeatMqttIntegrationTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final byte[] ONLINE = "{\"online\":true}".getBytes(StandardCharsets.UTF_8);
    private static final byte[] OFFLINE = "{\"online\":false}".getBytes(StandardCharsets.UTF_8);

    @Autowired MockMvc mvc;
    @Autowired HubStateRepository hubs;
    @Value("${match.mqtt.url}") String brokerUrl;

    private final UUID venue = UUID.randomUUID();
    private final UUID table = UUID.randomUUID();
    private final String player = UUID.randomUUID().toString();
    private final BlockingQueue<Received> commands = new LinkedBlockingQueue<>();
    private final ExecutorService replies = Executors.newSingleThreadExecutor();
    private volatile String answer = "{\"outcome\":\"ACCEPTED\"}";
    private MqttClient hub;

    private record Received(String topic, JsonNode body) {}

    @BeforeEach
    void connectTheHub() throws Exception {
        hub = new MqttClient(brokerUrl, "seat-hub-" + UUID.randomUUID(), null);
        hub.connect();
        hub.subscribe("venues/" + venue + "/tables/+/commands", 1, (topic, message) -> {
            JsonNode body = JSON.readTree(new String(message.getPayload(), StandardCharsets.UTF_8));
            commands.add(new Received(topic, body));
            String outcome = answer;
            if (outcome != null) {
                replies.execute(() -> reply(venue, body.get("commandId").asString(), outcome));
            }
        });
    }

    @AfterEach
    void disconnectTheHub() throws Exception {
        replies.shutdownNow();
        if (hub.isConnected()) {
            hub.publish("venues/" + venue + "/hub/presence", new byte[0], 1, true);
            hub.disconnect();
        }
        hub.close();
    }

    private void reply(UUID fromVenue, String commandId, String outcome) {
        String json = "{\"commandId\":\"%s\",\"tableId\":\"%s\",%s".formatted(commandId, table, outcome.substring(1));
        try {
            hub.publish("venues/" + fromVenue + "/hub/replies", json.getBytes(StandardCharsets.UTF_8), 1, false);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private void hubSays(byte[] presence) throws Exception {
        hub.publish("venues/" + venue + "/hub/presence", presence, 1, true);
    }

    private void hubIsOnline() throws Exception {
        hubSays(ONLINE);
        waitUntil(() -> storedOnline(venue), "the service knows the hub is online");
    }

    private boolean storedOnline(UUID of) {
        return hubs.findByVenue(new VenueId(of)).map(HubState::online).orElse(false);
    }

    private static void waitUntil(BooleanSupplier condition, String what) throws Exception {
        long deadline = System.currentTimeMillis() + 10_000;
        while (!condition.getAsBoolean()) {
            assertThat(System.currentTimeMillis()).as(what + " within 10 seconds").isLessThan(deadline);
            Thread.sleep(50);
        }
    }

    private RequestPostProcessor guest(String playerId) {
        return jwt().jwt(token -> token.claim("kind", "GUEST").claim("playerId", playerId));
    }

    private MockHttpServletResponse take(String side, String displayName) throws Exception {
        return mvc.perform(post("/tables/{id}/seats", table).with(guest(player))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"venueId\":\"%s\",\"side\":\"%s\",\"joinCode\":\"k3v9x2\",\"displayName\":\"%s\"}"
                                .formatted(venue, side, displayName)))
                .andReturn().getResponse();
    }

    private static String idOf(MockHttpServletResponse response) throws Exception {
        return JSON.readTree(response.getContentAsString()).get("id").asString();
    }

    private JsonNode read(String requestId, String playerId) throws Exception {
        MockHttpServletResponse response = mvc.perform(get("/seat-requests/{id}", requestId).with(guest(playerId)))
                .andReturn().getResponse();
        return response.getStatus() == 200 ? JSON.readTree(response.getContentAsString()) : null;
    }

    private JsonNode answered(String requestId) throws Exception {
        long deadline = System.currentTimeMillis() + 10_000;
        while (System.currentTimeMillis() < deadline) {
            JsonNode request = read(requestId, player);
            if (!request.get("status").asString().equals("PENDING")) {
                return request;
            }
            Thread.sleep(50);
        }
        throw new AssertionError("no answer of the hub within 10 seconds");
    }

    private Received nextCommand() throws Exception {
        Received command = commands.poll(10, TimeUnit.SECONDS);
        assertThat(command).as("a command on the topic of the table within 10 seconds").isNotNull();
        return command;
    }

    @Test
    void aPlayerTakesASeatAndTheHubAcceptsIt() throws Exception {
        hubIsOnline();

        MockHttpServletResponse response = take("BLUE", "  Anna  ");

        assertThat(response.getStatus()).isEqualTo(202);
        String id = idOf(response);
        Received command = nextCommand();
        assertThat(command.topic()).isEqualTo("venues/%s/tables/%s/commands".formatted(venue, table));
        assertThat(command.body().get("commandId").asString()).isEqualTo(id);
        assertThat(command.body().get("type").asString()).isEqualTo("JoinSide");
        assertThat(command.body().get("source").asString()).isEqualTo("APP");
        assertThat(command.body().get("payload").get("side").asString()).isEqualTo("BLUE");
        assertThat(command.body().get("payload").get("participantId").asString()).isEqualTo(player);
        assertThat(command.body().get("payload").get("displayName").asString()).isEqualTo("Anna");
        assertThat(command.body().get("payload").get("joinCode").asString()).isEqualTo("k3v9x2");
        assertThat(answered(id).get("status").asString()).isEqualTo("ACCEPTED");
    }

    @Test
    void theRefusalOfTheHubReachesThePlayer() throws Exception {
        answer = "{\"outcome\":\"REFUSED\",\"reason\":\"SIDE_TAKEN\"}";
        hubIsOnline();

        String id = idOf(take("RED", "Anna"));
        JsonNode request = answered(id);

        assertThat(request.get("status").asString()).isEqualTo("REFUSED");
        assertThat(request.get("reason").asString()).isEqualTo("SIDE_TAKEN");
    }

    @Test
    void aPlayerLeavesItsSeat() throws Exception {
        hubIsOnline();

        MockHttpServletResponse response = mvc.perform(delete("/tables/{id}/seats/mine", table).with(guest(player))
                .param("venueId", venue.toString())).andReturn().getResponse();

        assertThat(response.getStatus()).isEqualTo(202);
        Received command = nextCommand();
        assertThat(command.body().get("type").asString()).isEqualTo("LeaveSide");
        assertThat(command.body().get("payload").get("participantId").asString()).isEqualTo(player);
        assertThat(answered(idOf(response)).get("status").asString()).isEqualTo("ACCEPTED");
    }

    @Test
    void untilTheHubAnswersTheRequestIsPending() throws Exception {
        answer = null;
        hubIsOnline();

        String id = idOf(take("RED", "Anna"));
        nextCommand();

        assertThat(read(id, player).get("status").asString()).isEqualTo("PENDING");
    }

    @Test
    void theHubOfAnotherVenueCannotAnswer() throws Exception {
        answer = null;
        hubIsOnline();
        String id = idOf(take("RED", "Anna"));
        nextCommand();

        reply(UUID.randomUUID(), id, "{\"outcome\":\"ACCEPTED\"}");
        Thread.sleep(1_000);
        assertThat(read(id, player).get("status").asString()).isEqualTo("PENDING");

        reply(venue, id, "{\"outcome\":\"ACCEPTED\"}");
        assertThat(answered(id).get("status").asString()).isEqualTo("ACCEPTED");
    }

    @Test
    void anotherPlayerCannotReadTheRequest() throws Exception {
        hubIsOnline();

        String id = idOf(take("RED", "Anna"));

        assertThat(read(id, UUID.randomUUID().toString())).isNull();
    }

    @Test
    void aHubNeverSeenIsOffline() throws Exception {
        MockHttpServletResponse response = take("RED", "Anna");

        assertThat(response.getStatus()).isEqualTo(503);
        assertThat(commands.poll(1, TimeUnit.SECONDS)).isNull();
    }

    @Test
    void whenTheHubSaysItIsOfflineNobodyTakesASeat() throws Exception {
        hubIsOnline();

        hubSays(OFFLINE);
        waitUntil(() -> !storedOnline(venue), "the service knows the hub is offline");

        assertThat(take("RED", "Anna").getStatus()).isEqualTo(503);
        assertThat(commands.poll(1, TimeUnit.SECONDS)).isNull();
    }

    @Test
    void aHubSilentForMoreThanThreeMinutesRefusesTheSeats() throws Exception {
        hubIsOnline();
        hubs.recordStatus(new VenueId(venue), new HubStatus("1.4.0", List.of(new TableId(table)), 0, true),
                Instant.now().minus(HubState.MAX_SILENCE).minusSeconds(30));

        assertThat(take("RED", "Anna").getStatus()).isEqualTo(503);
        assertThat(commands.poll(1, TimeUnit.SECONDS)).isNull();

        hub.publish("venues/" + venue + "/hub/status", """
                {"version":"1.4.0","tables":["%s"],"pendingEvents":0,"localBroker":true}""".formatted(table)
                .getBytes(StandardCharsets.UTF_8), 1, false);
        waitUntil(() -> hubs.findByVenue(new VenueId(venue)).orElseThrow().isOnlineAt(Instant.now()),
                "the service hears the hub again");

        assertThat(take("RED", "Anna").getStatus()).isEqualTo(202);
        assertThat(nextCommand().body().get("type").asString()).isEqualTo("JoinSide");
    }

    @Test
    void theLastWillOfAHubThatDiesMakesItOffline() throws Exception {
        UUID otherVenue = UUID.randomUUID();
        String presence = "venues/" + otherVenue + "/hub/presence";
        MqttClient dying = new MqttClient(brokerUrl, "dying-hub-" + UUID.randomUUID(), null);
        MqttConnectOptions options = new MqttConnectOptions();
        options.setWill(presence, OFFLINE, 1, true);
        dying.connect(options);
        dying.publish(presence, ONLINE, 1, true);
        waitUntil(() -> storedOnline(otherVenue), "the service knows the hub is online");

        dying.disconnectForcibly(0, 0, false);
        dying.close();

        waitUntil(() -> !storedOnline(otherVenue), "the service knows the hub died");
        hub.publish(presence, new byte[0], 1, true);
    }
}
