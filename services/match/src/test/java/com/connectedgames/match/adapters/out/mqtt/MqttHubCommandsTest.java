package com.connectedgames.match.adapters.out.mqtt;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.integration.mqtt.support.MqttHeaders;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.MessageDeliveryException;

import com.connectedgames.match.application.port.out.CommandNotSentException;
import com.connectedgames.match.application.port.out.SeatCommand;
import com.connectedgames.match.domain.PlayerId;
import com.connectedgames.match.domain.Side;
import com.connectedgames.match.domain.TableId;
import com.connectedgames.match.domain.VenueId;
import com.connectedgames.match.domain.seat.DisplayName;
import com.connectedgames.match.domain.seat.JoinCode;
import com.connectedgames.match.domain.seat.SeatRequestId;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MqttHubCommandsTest {

    private static final UUID COMMAND = UUID.randomUUID();
    private static final UUID VENUE = UUID.randomUUID();
    private static final UUID TABLE = UUID.randomUUID();
    private static final SeatCommand JOIN = new SeatCommand.JoinSide(new SeatRequestId(COMMAND), new VenueId(VENUE),
            new TableId(TABLE), new PlayerId("player-1"), Side.BLUE, new DisplayName("Anna"), new JoinCode("k3v9x2"));
    private static final SeatCommand LEAVE = new SeatCommand.LeaveSide(new SeatRequestId(COMMAND),
            new VenueId(VENUE), new TableId(TABLE), new PlayerId("player-1"));

    private final List<Message<?>> sent = new ArrayList<>();
    private final MessageChannel channel = (message, timeout) -> sent.add(message);

    private JsonNode body() {
        return JsonMapper.builder().build().readTree((String) sent.getFirst().getPayload());
    }

    private static List<String> fieldsOf(JsonNode node) {
        List<String> fields = new ArrayList<>();
        node.propertyNames().forEach(fields::add);
        return fields;
    }

    @Test
    void goesToTheCommandsOfTheTableWithQos1AndNotRetained() {
        new MqttHubCommands(channel).send(JOIN);

        Message<?> message = sent.getFirst();
        assertThat(message.getHeaders().get(MqttHeaders.TOPIC))
                .isEqualTo("venues/" + VENUE + "/tables/" + TABLE + "/commands");
        assertThat(message.getHeaders().get(MqttHeaders.QOS)).isEqualTo(1);
        assertThat(message.getHeaders().get(MqttHeaders.RETAINED)).isEqualTo(false);
    }

    @Test
    void aJoinSideFollowsTheTableCommandContract() {
        new MqttHubCommands(channel).send(JOIN);

        JsonNode body = body();
        assertThat(fieldsOf(body)).containsExactlyInAnyOrder("commandId", "type", "source", "payload");
        assertThat(body.get("commandId").asString()).isEqualTo(COMMAND.toString());
        assertThat(body.get("type").asString()).isEqualTo("JoinSide");
        assertThat(body.get("source").asString()).isEqualTo("APP");
        JsonNode payload = body.get("payload");
        assertThat(fieldsOf(payload)).containsExactlyInAnyOrder("side", "participantId", "displayName", "joinCode");
        assertThat(payload.get("side").asString()).isEqualTo("BLUE");
        assertThat(payload.get("participantId").asString()).isEqualTo("player-1");
        assertThat(payload.get("displayName").asString()).isEqualTo("Anna");
        assertThat(payload.get("joinCode").asString()).isEqualTo("k3v9x2");
    }

    @Test
    void aLeaveSideFollowsTheTableCommandContract() {
        new MqttHubCommands(channel).send(LEAVE);

        JsonNode body = body();
        assertThat(body.get("commandId").asString()).isEqualTo(COMMAND.toString());
        assertThat(body.get("type").asString()).isEqualTo("LeaveSide");
        assertThat(body.get("source").asString()).isEqualTo("APP");
        assertThat(fieldsOf(body.get("payload"))).containsExactly("participantId");
        assertThat(body.get("payload").get("participantId").asString()).isEqualTo("player-1");
    }

    @Test
    void ifTheChannelRefusesTheCallerIsTold() {
        MessageChannel refusing = (message, timeout) -> false;

        assertThatThrownBy(() -> new MqttHubCommands(refusing).send(JOIN))
                .isInstanceOf(CommandNotSentException.class);
    }

    @Test
    void ifTheBrokerIsDownTheCallerIsTold() {
        MessageChannel broken = (message, timeout) -> {
            throw new MessageDeliveryException(message, "not connected");
        };

        assertThatThrownBy(() -> new MqttHubCommands(broken).send(LEAVE))
                .isInstanceOf(CommandNotSentException.class);
    }
}
