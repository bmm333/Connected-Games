package com.connectedgames.match.adapters.in.mqtt;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.connectedgames.match.application.port.in.SeatReply;
import com.connectedgames.match.domain.TableId;
import com.connectedgames.match.domain.VenueId;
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
    void theVenueComesFromTheTopic() {
        assertThat(HubMessageParser.venueOf("venues/" + VENUE + "/hub/replies", "replies"))
                .isEqualTo(new VenueId(VENUE));
        assertThat(HubMessageParser.venueOf("venues/" + VENUE + "/hub/presence", "presence"))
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
