package com.connectedgames.match.adapters.in.mqtt;

import java.util.Collections;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.connectedgames.match.application.port.in.SeatReply;
import com.connectedgames.match.domain.TableId;
import com.connectedgames.match.domain.VenueId;
import com.connectedgames.match.domain.hub.HubStatus;
import com.connectedgames.match.domain.seat.RefusalReason;
import com.connectedgames.match.domain.seat.SeatRequestId;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class HubMessageParserTest {

    private static final UUID VENUE = UUID.randomUUID();
    private static final UUID COMMAND = UUID.randomUUID();
    private static final UUID TABLE = UUID.randomUUID();

    private static String reply(String rest) {
        return "{\"commandId\":\"%s\",\"tableId\":\"%s\"%s}".formatted(COMMAND, TABLE, rest);
    }

    @Test
    void readsAnAcceptedReply() {
        assertThat(HubMessageParser.reply(reply(",\"outcome\":\"ACCEPTED\"")))
                .isEqualTo(new SeatReply.Accepted(new SeatRequestId(COMMAND), new TableId(TABLE)));
    }

    @Test
    void readsARefusalWithItsReason() {
        assertThat(HubMessageParser.reply(reply(",\"outcome\":\"REFUSED\",\"reason\":\"ALREADY_SEATED\"")))
                .isEqualTo(new SeatReply.Refused(new SeatRequestId(COMMAND), new TableId(TABLE),
                        RefusalReason.ALREADY_SEATED));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "not json",
            "[]",
            "\"ACCEPTED\"",
            "{\"tableId\":\"%2$s\",\"outcome\":\"ACCEPTED\"}",
            "{\"commandId\":\"%1$s\",\"outcome\":\"ACCEPTED\"}",
            "{\"commandId\":\"%1$s\",\"tableId\":\"%2$s\"}",
            "{\"commandId\":\"%1$s\",\"tableId\":\"%2$s\",\"outcome\":\"MAYBE\"}",
            "{\"commandId\":\"%1$s\",\"tableId\":\"%2$s\",\"outcome\":\"accepted\"}",
            "{\"commandId\":\"%1$s\",\"tableId\":\"%2$s\",\"outcome\":\"ACCEPTED\",\"joinCode\":\"k3v9\"}",
            "{\"commandId\":\"%1$s\",\"tableId\":\"%2$s\",\"outcome\":\"ACCEPTED\",\"reason\":\"BAD_CODE\"}",
            "{\"commandId\":\"%1$s\",\"tableId\":\"%2$s\",\"outcome\":\"REFUSED\"}",
            "{\"commandId\":\"%1$s\",\"tableId\":\"%2$s\",\"outcome\":\"REFUSED\",\"reason\":\"NO_ANSWER\"}",
            "{\"commandId\":\"%1$s\",\"tableId\":\"%2$s\",\"outcome\":\"REFUSED\",\"reason\":\"TIRED\"}",
            "{\"commandId\":\"%1$s\",\"tableId\":\"%2$s\",\"outcome\":\"REFUSED\",\"reason\":null}",
            "{\"commandId\":\"not-a-uuid\",\"tableId\":\"%2$s\",\"outcome\":\"ACCEPTED\"}",
            "{\"commandId\":\"%1$s\",\"tableId\":7,\"outcome\":\"ACCEPTED\"}",
            "{\"commandId\":\"%1$s\",\"tableId\":\"%2$s\",\"outcome\":true}",
            "{\"commandId\":\"%1$s\",\"commandId\":\"%1$s\",\"tableId\":\"%2$s\",\"outcome\":\"ACCEPTED\"}"})
    void aReplyThatIsNotOfTheContractIsRefused(String template) {
        String json = template.formatted(COMMAND, TABLE);

        assertThatThrownBy(() -> HubMessageParser.reply(json)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void readsThePresence() {
        assertThat(HubMessageParser.online("{\"online\":true}")).isTrue();
        assertThat(HubMessageParser.online("{\"online\":false}")).isFalse();
    }

    @Test
    void aClearedPresenceIsOffline() {
        assertThat(HubMessageParser.online("")).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"not json", "{}", "true", "{\"online\":\"true\"}", "{\"online\":1}", "{\"online\":null}",
            "{\"online\":true,\"since\":\"2026-12-29T20:00:00Z\"}"})
    void aPresenceThatIsNotOfTheContractIsRefused(String json) {
        assertThatThrownBy(() -> HubMessageParser.online(json)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void readsTheStatus() {
        UUID other = UUID.randomUUID();

        HubStatus status = HubMessageParser.status("""
                {"version":"1.4.0","tables":["%s","%s"],"pendingEvents":12,"localBroker":false}"""
                .formatted(TABLE, other));

        assertThat(status).isEqualTo(new HubStatus("1.4.0", List.of(new TableId(TABLE), new TableId(other)), 12,
                false));
    }

    @Test
    void readsTheStatusOfAHubWithoutTablesNorBacklog() {
        assertThat(HubMessageParser.status("{\"version\":\"dev\",\"tables\":[],\"pendingEvents\":0,\"localBroker\":true}"))
                .isEqualTo(new HubStatus("dev", List.of(), 0, true));
    }

    @Test
    void theStatusKeepsTheTablesOfTheBiggestHub() {
        String tables = String.join(",", Collections.nCopies(64, "\"" + TABLE + "\""));

        HubStatus status = HubMessageParser.status(
                "{\"version\":\"1\",\"tables\":[" + tables + "],\"pendingEvents\":0,\"localBroker\":true}");

        assertThat(status.tables()).hasSize(64);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "",
            "not json",
            "[]",
            "{}",
            "{\"tables\":[],\"pendingEvents\":0,\"localBroker\":true}",
            "{\"version\":\"1\",\"pendingEvents\":0,\"localBroker\":true}",
            "{\"version\":\"1\",\"tables\":[],\"localBroker\":true}",
            "{\"version\":\"1\",\"tables\":[],\"pendingEvents\":0}",
            "{\"version\":\"\",\"tables\":[],\"pendingEvents\":0,\"localBroker\":true}",
            "{\"version\":1,\"tables\":[],\"pendingEvents\":0,\"localBroker\":true}",
            "{\"version\":null,\"tables\":[],\"pendingEvents\":0,\"localBroker\":true}",
            "{\"version\":\"1\",\"tables\":\"%1$s\",\"pendingEvents\":0,\"localBroker\":true}",
            "{\"version\":\"1\",\"tables\":[\"table-5\"],\"pendingEvents\":0,\"localBroker\":true}",
            "{\"version\":\"1\",\"tables\":[7],\"pendingEvents\":0,\"localBroker\":true}",
            "{\"version\":\"1\",\"tables\":[null],\"pendingEvents\":0,\"localBroker\":true}",
            "{\"version\":\"1\",\"tables\":[],\"pendingEvents\":-1,\"localBroker\":true}",
            "{\"version\":\"1\",\"tables\":[],\"pendingEvents\":1.5,\"localBroker\":true}",
            "{\"version\":\"1\",\"tables\":[],\"pendingEvents\":\"3\",\"localBroker\":true}",
            "{\"version\":\"1\",\"tables\":[],\"pendingEvents\":99999999999999999999,\"localBroker\":true}",
            "{\"version\":\"1\",\"tables\":[],\"pendingEvents\":0,\"localBroker\":\"yes\"}",
            "{\"version\":\"1\",\"tables\":[],\"pendingEvents\":0,\"localBroker\":null}",
            "{\"version\":\"1\",\"tables\":[],\"pendingEvents\":0,\"localBroker\":true,\"online\":true}",
            "{\"version\":\"1\",\"version\":\"2\",\"tables\":[],\"pendingEvents\":0,\"localBroker\":true}"})
    void aStatusThatIsNotOfTheContractIsRefused(String template) {
        String json = template.formatted(TABLE);

        assertThatThrownBy(() -> HubMessageParser.status(json)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aStatusWithTooManyTablesOrATooLongVersionIsRefused() {
        String tables = String.join(",", Collections.nCopies(65, "\"" + TABLE + "\""));

        assertThatThrownBy(() -> HubMessageParser.status(
                "{\"version\":\"1\",\"tables\":[" + tables + "],\"pendingEvents\":0,\"localBroker\":true}"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> HubMessageParser.status("{\"version\":\"" + "v".repeat(65)
                + "\",\"tables\":[],\"pendingEvents\":0,\"localBroker\":true}"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void theVenueComesFromTheTopic() {
        assertThat(HubMessageParser.venueOf("venues/" + VENUE + "/hub/replies", "replies"))
                .isEqualTo(new VenueId(VENUE));
        assertThat(HubMessageParser.venueOf("venues/" + VENUE + "/hub/presence", "presence"))
                .isEqualTo(new VenueId(VENUE));
        assertThat(HubMessageParser.venueOf("venues/" + VENUE + "/hub/status", "status"))
                .isEqualTo(new VenueId(VENUE));
    }

    @ParameterizedTest
    @ValueSource(strings = {"venues/%s/hub/ack", "venues/%s/hub/replies/more", "venues/not-a-uuid/hub/replies",
            "places/%s/hub/replies", "venues/%s/hubs/replies", "venues//hub/replies"})
    void aTopicThatIsNotOfRepliesIsRefused(String template) {
        String topic = template.formatted(VENUE);

        assertThatThrownBy(() -> HubMessageParser.venueOf(topic, "replies"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
