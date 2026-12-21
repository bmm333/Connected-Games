package com.connectedgames.match.infrastructure;

import com.connectedgames.match.MatchApplication;
import com.connectedgames.match.MosquittoTestConfiguration;
import com.connectedgames.match.TestcontainersConfiguration;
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
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.test.util.ReflectionTestUtils;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.nio.charset.StandardCharsets;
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
        AtomicInteger count = new AtomicInteger();
        ((AbstractMessageChannel) copy.getBean("matchEventsIn", MessageChannel.class)).addInterceptor(new ChannelInterceptor() {
            @Override
            public Message<?> preSend(Message<?> message, MessageChannel channel) {
                count.incrementAndGet();
                return message;
            }
        });
        return count;
    }

    private static List<String> clientIdsOf(ConfigurableApplicationContext copy) {
        return List.of(
                ReflectionTestUtils.invokeMethod(copy.getBean(MqttPahoMessageDrivenChannelAdapter.class), "getClientId"),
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
}
