package com.connectedgames.match;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;

import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.ApplicationEvent;
import org.springframework.context.ApplicationListener;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.integration.mqtt.event.MqttConnectionFailedEvent;
import org.springframework.integration.mqtt.event.MqttSubscribedEvent;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import com.connectedgames.match.application.port.out.HubStateRepository;
import com.connectedgames.match.domain.VenueId;
import com.connectedgames.match.domain.hub.HubState;
import com.connectedgames.match.domain.hub.HubStatus;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

@Import({TestcontainersConfiguration.class, MosquittoTestConfiguration.class})
@SpringBootTest
@AutoConfigureMockMvc
class HubMonitoringIntegrationTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final byte[] ONLINE = "{\"online\":true}".getBytes(StandardCharsets.UTF_8);
    private static final byte[] OFFLINE = "{\"online\":false}".getBytes(StandardCharsets.UTF_8);

    @Autowired MockMvc mvc;
    @Autowired HubStateRepository hubs;
    @Autowired JdbcTemplate jdbc;
    @Autowired ConfigurableApplicationContext context;
    @Value("${match.mqtt.url}") String brokerUrl;

    private final UUID venue = UUID.randomUUID();
    private final UUID table = UUID.randomUUID();
    private final Instant start = Instant.now();
    private final BlockingQueue<JsonNode> acks = new LinkedBlockingQueue<>();
    private MqttClient hub;

    @BeforeEach
    void connectTheHub() throws Exception {
        hub = new MqttClient(brokerUrl, "monitored-hub-" + UUID.randomUUID(), null);
        MqttConnectOptions options = new MqttConnectOptions();
        options.setWill(presence(), OFFLINE, 1, true);
        hub.connect(options);
        hub.subscribe("venues/" + venue + "/hub/ack", 1,
                (topic, message) -> acks.add(JSON.readTree(new String(message.getPayload(), StandardCharsets.UTF_8))));
    }

    @AfterEach
    void disconnectTheHub() throws Exception {
        if (hub.isConnected()) {
            hub.publish(presence(), new byte[0], 1, true);
            hub.disconnect();
        }
        hub.close();
    }

    private String presence() {
        return "venues/" + venue + "/hub/presence";
    }

    private void says(byte[] online) throws Exception {
        hub.publish(presence(), online, 1, true);
    }

    private void sendsStatus(String json) throws Exception {
        hub.publish("venues/" + venue + "/hub/status", json.getBytes(StandardCharsets.UTF_8), 1, false);
    }

    private String status(String version, int pendingEvents) {
        return """
                {"version":"%s","tables":["%s"],"pendingEvents":%d,"localBroker":true}"""
                .formatted(version, table, pendingEvents);
    }

    private RequestPostProcessor manager(UUID of) {
        return jwt().jwt(token -> token.claim("kind", "USER").claim("playerId", UUID.randomUUID().toString())
                .claim("roles", List.of(Map.of("role", "VENUE_MANAGER", "venueId", of.toString(),
                        "organizationId", UUID.randomUUID().toString()))));
    }

    private RequestPostProcessor admin() {
        return jwt().jwt(token -> token.claim("kind", "USER").claim("playerId", UUID.randomUUID().toString())
                .claim("roles", List.of(Map.of("role", "PLATFORM_ADMIN"))));
    }

    private MockHttpServletResponse read(String path, RequestPostProcessor token) throws Exception {
        return mvc.perform(get(path).with(token)).andReturn().getResponse();
    }

    private JsonNode hubState() throws Exception {
        MockHttpServletResponse response = read("/venues/" + venue + "/hub", manager(venue));
        return response.getStatus() == 200 ? JSON.readTree(response.getContentAsString()) : null;
    }

    private JsonNode hubStateWhen(Predicate<JsonNode> condition, String what) throws Exception {
        long deadline = System.currentTimeMillis() + 10_000;
        while (System.currentTimeMillis() < deadline) {
            JsonNode state = hubState();
            if (state != null && condition.test(state)) {
                return state;
            }
            Thread.sleep(50);
        }
        throw new AssertionError(what + " within 10 seconds");
    }

    private static Instant instant(JsonNode node, String field) {
        return Instant.parse(node.get(field).asString());
    }

    @Test
    void theManagerSeesItsHubOnlineWithItsLastStatusAndTheTimesOfTheCloud() throws Exception {
        says(ONLINE);
        JsonNode online = hubStateWhen(state -> state.get("online").booleanValue(), "the hub online");
        assertThat(online.has("lastStatusAt")).isFalse();

        sendsStatus(status("1.4.0", 3));
        JsonNode state = hubStateWhen(node -> node.has("lastStatusAt"), "the status of the hub");

        assertThat(state.get("online").booleanValue()).isTrue();
        assertThat(state.get("since").asString()).isEqualTo(online.get("since").asString());
        assertThat(state.get("version").asString()).isEqualTo("1.4.0");
        assertThat(state.get("tables").get(0).asString()).isEqualTo(table.toString());
        assertThat(state.get("pendingEvents").asInt()).isEqualTo(3);
        assertThat(state.get("localBroker").booleanValue()).isTrue();
        assertThat(instant(state, "since")).isAfterOrEqualTo(start.minusSeconds(1));
        assertThat(instant(state, "lastStatusAt")).isAfterOrEqualTo(instant(state, "since"));
    }

    @Test
    void aHubThatDiesIsOfflineAndKeepsItsLastStatus() throws Exception {
        says(ONLINE);
        sendsStatus(status("1.4.0", 7));
        JsonNode alive = hubStateWhen(state -> state.get("online").booleanValue() && state.has("lastStatusAt"),
                "the hub online with its status");

        hub.disconnectForcibly(0, 0, false);

        JsonNode dead = hubStateWhen(state -> !state.get("online").booleanValue(), "the last will of the hub");
        assertThat(instant(dead, "since")).isAfter(instant(alive, "since"));
        assertThat(dead.get("lastStatusAt").asString()).isEqualTo(alive.get("lastStatusAt").asString());
        assertThat(dead.get("pendingEvents").asInt()).isEqualTo(7);
    }

    @Test
    void aStatusDoesNotMakeAnOfflineHubOnline() throws Exception {
        says(OFFLINE);
        hubStateWhen(state -> !state.get("online").booleanValue(), "the hub offline");

        sendsStatus(status("1.4.0", 0));

        JsonNode state = hubStateWhen(node -> node.has("lastStatusAt"), "the status of the hub");
        assertThat(state.get("online").booleanValue()).isFalse();
    }

    @Test
    void aBrokenStatusIsDroppedAndTheNextOneIsKept() throws Exception {
        says(ONLINE);
        hubStateWhen(state -> state.get("online").booleanValue(), "the hub online");

        sendsStatus("{\"version\":\"broken\",\"tables\":[],\"pendingEvents\":-1,\"localBroker\":true}");
        sendsStatus(status("1.4.1", 0));

        JsonNode state = hubStateWhen(node -> node.has("lastStatusAt"), "the status of the hub");
        assertThat(state.get("version").asString()).isEqualTo("1.4.1");
    }

    @Test
    void aHubSilentForMoreThanThreeMinutesIsOfflineUntilItSpeaksAgain() throws Exception {
        says(ONLINE);
        hubStateWhen(state -> state.get("online").booleanValue(), "the hub online");
        Instant lastStatus = Instant.now().truncatedTo(ChronoUnit.MILLIS).minus(HubState.MAX_SILENCE)
                .minusSeconds(30);
        hubs.recordStatus(new VenueId(venue), new HubStatus("1.4.0", List.of(), 0, true), lastStatus);

        JsonNode silent = hubState();
        assertThat(silent.get("online").booleanValue()).isFalse();
        assertThat(instant(silent, "lastStatusAt")).isEqualTo(lastStatus);
        JsonNode listed = JSON.readTree(read("/hubs", admin()).getContentAsString()).valueStream()
                .filter(node -> node.get("venueId").asString().equals(venue.toString())).findFirst().orElseThrow();
        assertThat(listed.get("online").booleanValue()).isFalse();

        sendsStatus(status("1.4.1", 0));

        JsonNode back = hubStateWhen(state -> state.get("online").booleanValue(), "the hub online again");
        assertThat(back.get("version").asString()).isEqualTo("1.4.1");
        assertThat(instant(back, "lastStatusAt")).isAfter(lastStatus);
    }

    @Test
    void aPresenceThatCannotBeStoredIsReadAgainByThePresenceClientAlone() throws Exception {
        Object presenceAdapter = context.getBean("hubPresenceAdapter");
        List<Object> lost = new CopyOnWriteArrayList<>();
        List<Object> subscribed = new CopyOnWriteArrayList<>();
        ApplicationListener<ApplicationEvent> events = event -> {
            if (event instanceof MqttConnectionFailedEvent) {
                lost.add(event.getSource());
            } else if (event instanceof MqttSubscribedEvent) {
                subscribed.add(event.getSource());
            }
        };
        context.addApplicationListener(events);
        try {
            jdbc.execute("alter table match.hub_state add constraint refuse_test_venue check (venue_id <> '%s')"
                    .formatted(venue));
            try {
                says(ONLINE);
                long deadline = System.currentTimeMillis() + 10_000;
                while (!lost.contains(presenceAdapter) && System.currentTimeMillis() < deadline) {
                    Thread.sleep(50);
                }
                assertThat(lost).as("the presence client dropped its connection within 10 seconds")
                        .contains(presenceAdapter);
                assertThat(hubState()).isNull();
            } finally {
                jdbc.execute("alter table match.hub_state drop constraint refuse_test_venue");
            }

            hubStateWhen(state -> state.get("online").booleanValue(), "the retained presence read again");

            assertThat(lost).containsOnly(presenceAdapter);
            assertThat(subscribed).containsOnly(presenceAdapter);
        } finally {
            context.removeApplicationListener(events);
        }
    }

    @Test
    void aHubThatNeverConnectedIsNotFound() throws Exception {
        assertThat(read("/venues/" + UUID.randomUUID() + "/hub", admin()).getStatus()).isEqualTo(404);
    }

    @Test
    void theManagerOfAnotherVenueDoesNotSeeTheHub() throws Exception {
        says(ONLINE);
        hubStateWhen(state -> state.get("online").booleanValue(), "the hub online");

        assertThat(read("/venues/" + venue + "/hub", manager(UUID.randomUUID())).getStatus()).isEqualTo(403);
        assertThat(read("/hubs", manager(venue)).getStatus()).isEqualTo(403);
    }

    @Test
    void thePlatformAdminSeesTheHubAmongAllTheHubs() throws Exception {
        says(ONLINE);
        hubStateWhen(state -> state.get("online").booleanValue(), "the hub online");

        JsonNode hubs = JSON.readTree(read("/hubs", admin()).getContentAsString());

        assertThat(hubs.valueStream().map(node -> node.get("venueId").asString())).contains(venue.toString());
        List<Boolean> online = hubs.valueStream().map(node -> node.get("online").booleanValue()).toList();
        assertThat(online).isSortedAccordingTo(Boolean::compare);
    }

    @Test
    void theActivityOfTheTablesComesFromTheEventsAsTheyArrived() throws Exception {
        UUID match = UUID.randomUUID();
        UUID event = UUID.randomUUID();
        hub.publish("venues/%s/tables/%s/matches/%s/events".formatted(venue, table, match), """
                {"eventId":"%s","tenantId":"acme","venueId":"%s","tableId":"%s","matchId":"%s",
                 "seq":1,"type":"MatchStarted","occurredAt":"2020-01-01T00:00:00Z","source":"CAMERA",
                 "payload":{"gameTypeId":"00000000-0000-4000-8000-0000000000b1","mode":"INDIVIDUAL","pointsToWin":5,
                 "sides":[{"side":"RED"},{"side":"BLUE"}]}}""".formatted(event, venue, table, match)
                .getBytes(StandardCharsets.UTF_8), 1, false);
        JsonNode ack = acks.poll(10, TimeUnit.SECONDS);
        assertThat(ack).as("an ack within 10 seconds").isNotNull();
        assertThat(ack.get("acknowledged").get(0).asString()).isEqualTo(event.toString());

        MockHttpServletResponse response = read("/venues/" + venue + "/tables/activity", manager(venue));

        assertThat(response.getStatus()).isEqualTo(200);
        JsonNode tables = JSON.readTree(response.getContentAsString());
        assertThat(tables).hasSize(1);
        assertThat(tables.get(0).get("tableId").asString()).isEqualTo(table.toString());
        assertThat(tables.get(0).get("currentMatchId").asString()).isEqualTo(match.toString());
        assertThat(instant(tables.get(0), "lastEventAt")).isAfterOrEqualTo(start.minusSeconds(1));
    }
}
