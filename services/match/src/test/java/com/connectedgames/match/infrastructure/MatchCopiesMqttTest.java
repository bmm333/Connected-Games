package com.connectedgames.match.infrastructure;

import com.connectedgames.match.MatchApplication;
import com.connectedgames.match.MosquittoTestConfiguration;
import com.connectedgames.match.TestcontainersConfiguration;
import com.connectedgames.match.application.port.out.HubStateRepository;
import com.connectedgames.match.domain.VenueId;
import com.connectedgames.match.domain.hub.HubState;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.integration.channel.AbstractMessageChannel;
import org.springframework.integration.mqtt.inbound.MqttPahoMessageDrivenChannelAdapter;
import org.springframework.integration.mqtt.outbound.MqttPahoMessageHandler;
import org.springframework.integration.mqtt.support.MqttHeaders;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.test.util.ReflectionTestUtils;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

@Import({TestcontainersConfiguration.class, MosquittoTestConfiguration.class})
@SpringBootTest
class MatchCopiesMqttTest {

    @Autowired ConfigurableApplicationContext copyA;
    @Autowired PostgreSQLContainer postgres;
    @Value("${match.mqtt.url}") String brokerUrl;

    private ConfigurableApplicationContext copyB;
    private MqttClient hub;
    private final UUID venue = UUID.randomUUID();
    private final Set<String> acked = ConcurrentHashMap.newKeySet();
    private final AtomicInteger ackMessages = new AtomicInteger();

    @BeforeEach
    void startTheSecondCopyAndTheHub() throws Exception {
        copyB = new SpringApplicationBuilder(MatchApplication.class).run(
                "--server.port=0",
                "--spring.datasource.url=" + postgres.getJdbcUrl(),
                "--spring.datasource.username=" + postgres.getUsername(),
                "--spring.datasource.password=" + postgres.getPassword(),
                "--match.mqtt.url=" + brokerUrl);
        hub = new MqttClient(brokerUrl, "test-hub-" + UUID.randomUUID(), null);
        hub.connect();
        hub.subscribe("venues/" + venue + "/hub/ack", 1, (topic, message) -> {
            ackMessages.incrementAndGet();
            String json = new String(message.getPayload(), StandardCharsets.UTF_8);
            acked.add(json.replaceAll(".*\"acknowledged\":\\[\"([^\"]+)\".*", "$1"));
        });
    }

    @AfterEach
    void stopThem() throws Exception {
        hub.disconnect();
        hub.close();
        copyB.close();
    }

    private static AtomicInteger countEventsOf(ConfigurableApplicationContext copy) {
        return countMessagesOf(copy, "matchEventsIn");
    }

    private static AtomicInteger countMessagesOf(ConfigurableApplicationContext copy, String channel) {
        AtomicInteger count = new AtomicInteger();
        ((AbstractMessageChannel) copy.getBean(channel, MessageChannel.class)).addInterceptor(new ChannelInterceptor() {
            @Override
            public Message<?> preSend(Message<?> message, MessageChannel channel) {
                count.incrementAndGet();
                return message;
            }
        });
        return count;
    }

    private AtomicInteger countPresencesOfTheVenue(ConfigurableApplicationContext copy) {
        AtomicInteger count = new AtomicInteger();
        ((AbstractMessageChannel) copy.getBean("hubPresenceIn", MessageChannel.class)).addInterceptor(new ChannelInterceptor() {
            @Override
            public Message<?> preSend(Message<?> message, MessageChannel channel) {
                if (String.valueOf(message.getHeaders().get(MqttHeaders.RECEIVED_TOPIC)).contains(venue.toString())) {
                    count.incrementAndGet();
                }
                return message;
            }
        });
        return count;
    }

    private static List<String> clientIdsOf(ConfigurableApplicationContext copy) {
        return List.of(
                ReflectionTestUtils.invokeMethod(copy.getBean("matchEventsAdapter", MqttPahoMessageDrivenChannelAdapter.class), "getClientId"),
                ReflectionTestUtils.invokeMethod(copy.getBean("hubPresenceAdapter", MqttPahoMessageDrivenChannelAdapter.class), "getClientId"),
                ReflectionTestUtils.invokeMethod(copy.getBean("seatRepliesAdapter", MqttPahoMessageDrivenChannelAdapter.class), "getClientId"),
                ReflectionTestUtils.invokeMethod(copy.getBean("hubStatusAdapter", MqttPahoMessageDrivenChannelAdapter.class), "getClientId"),
                ReflectionTestUtils.invokeMethod(copy.getBean(MqttPahoMessageHandler.class), "getClientId"));
    }

    @Test
    void eachCopyConnectsWithItsOwnClientIds() {
        assertThat(clientIdsOf(copyA)).doesNotContainAnyElementsOf(clientIdsOf(copyB));
    }

    @Test
    void eachEventGoesToOneCopyAndNoneIsLost() throws Exception {
        AtomicInteger byA = countEventsOf(copyA);
        AtomicInteger byB = countEventsOf(copyB);
        Set<String> sent = ConcurrentHashMap.newKeySet();

        for (int i = 0; i < 20; i++) {
            UUID table = UUID.randomUUID();
            UUID match = UUID.randomUUID();
            UUID event = UUID.randomUUID();
            sent.add(event.toString());
            hub.publish("venues/%s/tables/%s/matches/%s/events".formatted(venue, table, match), """
                    {"eventId":"%s","tenantId":"acme","venueId":"%s","tableId":"%s","matchId":"%s",
                     "seq":1,"type":"MatchStarted","occurredAt":"2026-11-16T20:00:00Z","source":"CAMERA",
                     "payload":{"gameTypeId":"00000000-0000-4000-8000-0000000000b1","mode":"INDIVIDUAL","pointsToWin":5,
                     "sides":[{"side":"RED"},{"side":"BLUE"}]}}""".formatted(event, venue, table, match)
                    .getBytes(StandardCharsets.UTF_8), 1, false);
        }
        long deadline = System.currentTimeMillis() + 10_000;
        while (acked.size() < 20 && System.currentTimeMillis() < deadline) {
            Thread.sleep(50);
        }
        Thread.sleep(1_000);

        assertThat(acked).isEqualTo(sent);
        assertThat(ackMessages.get()).isEqualTo(20);
        assertThat(byA.get() + byB.get()).isEqualTo(20);
        assertThat(byA.get()).isPositive();
        assertThat(byB.get()).isPositive();
    }

    @Test
    void everyCopyKnowsWhetherTheHubIsOnline() throws Exception {
        String presence = "venues/" + venue + "/hub/presence";
        hub.publish(presence, "{\"online\":true}".getBytes(StandardCharsets.UTF_8), 1, true);
        try {
            long deadline = System.currentTimeMillis() + 10_000;
            while (!(onlineFor(copyA) && onlineFor(copyB)) && System.currentTimeMillis() < deadline) {
                Thread.sleep(50);
            }

            assertThat(onlineFor(copyA)).isTrue();
            assertThat(onlineFor(copyB)).isTrue();
        } finally {
            hub.publish(presence, new byte[0], 1, true);
        }
    }

    private boolean onlineFor(ConfigurableApplicationContext copy) {
        HubState state = stateFor(copy);
        return state != null && state.online();
    }

    private HubState stateFor(ConfigurableApplicationContext copy) {
        return copy.getBean(HubStateRepository.class).findByVenue(new VenueId(venue)).orElse(null);
    }

    @Test
    void bothCopiesHearThePresenceButOnlyTheFirstOneSetsTheTime() throws Exception {
        AtomicInteger byA = countPresencesOfTheVenue(copyA);
        AtomicInteger byB = countPresencesOfTheVenue(copyB);
        String presence = "venues/" + venue + "/hub/presence";
        hub.publish(presence, "{\"online\":true}".getBytes(StandardCharsets.UTF_8), 1, true);
        try {
            long deadline = System.currentTimeMillis() + 10_000;
            while (stateFor(copyA) == null && System.currentTimeMillis() < deadline) {
                Thread.sleep(20);
            }
            Instant first = stateFor(copyA).since();
            while ((byA.get() < 1 || byB.get() < 1) && System.currentTimeMillis() < deadline) {
                Thread.sleep(20);
            }
            Thread.sleep(500);

            assertThat(byA.get()).isEqualTo(1);
            assertThat(byB.get()).isEqualTo(1);
            assertThat(stateFor(copyB)).isEqualTo(new HubState(new VenueId(venue), true, first, null, null));
        } finally {
            hub.publish(presence, new byte[0], 1, true);
        }
    }

    @Test
    void eachHubStatusGoesToOneCopy() throws Exception {
        AtomicInteger byA = countMessagesOf(copyA, "hubStatusIn");
        AtomicInteger byB = countMessagesOf(copyB, "hubStatusIn");

        for (int i = 0; i < 20; i++) {
            hub.publish("venues/" + venue + "/hub/status", """
                    {"version":"1.4.%d","tables":[],"pendingEvents":%d,"localBroker":true}"""
                    .formatted(i, i).getBytes(StandardCharsets.UTF_8), 1, false);
        }
        long deadline = System.currentTimeMillis() + 10_000;
        while (byA.get() + byB.get() < 20 && System.currentTimeMillis() < deadline) {
            Thread.sleep(50);
        }
        Thread.sleep(1_000);

        assertThat(byA.get() + byB.get()).isEqualTo(20);
        assertThat(byA.get()).isPositive();
        assertThat(byB.get()).isPositive();
        assertThat(stateFor(copyA).online()).isFalse();
        assertThat(stateFor(copyA).status()).isNotNull();
    }

    @Test
    void eachSeatReplyGoesToOneCopy() throws Exception {
        AtomicInteger byA = countMessagesOf(copyA, "seatRepliesIn");
        AtomicInteger byB = countMessagesOf(copyB, "seatRepliesIn");

        for (int i = 0; i < 20; i++) {
            hub.publish("venues/" + venue + "/hub/replies", """
                    {"commandId":"%s","tableId":"%s","outcome":"ACCEPTED"}"""
                    .formatted(UUID.randomUUID(), UUID.randomUUID()).getBytes(StandardCharsets.UTF_8), 1, false);
        }
        long deadline = System.currentTimeMillis() + 10_000;
        while (byA.get() + byB.get() < 20 && System.currentTimeMillis() < deadline) {
            Thread.sleep(50);
        }
        Thread.sleep(1_000);

        assertThat(byA.get() + byB.get()).isEqualTo(20);
        assertThat(byA.get()).isPositive();
        assertThat(byB.get()).isPositive();
    }
}
