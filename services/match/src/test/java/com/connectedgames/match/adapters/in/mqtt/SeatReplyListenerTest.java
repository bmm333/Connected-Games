package com.connectedgames.match.adapters.in.mqtt;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.connectedgames.match.application.port.in.RecordSeatReplyUseCase;
import com.connectedgames.match.application.port.in.SeatReply;
import com.connectedgames.match.domain.TableId;
import com.connectedgames.match.domain.VenueId;
import com.connectedgames.match.domain.seat.SeatRequestId;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

class SeatReplyListenerTest {

    private static final UUID VENUE = UUID.randomUUID();
    private static final UUID COMMAND = UUID.randomUUID();
    private static final UUID TABLE = UUID.randomUUID();
    private static final String TOPIC = "venues/" + VENUE + "/hub/replies";
    private static final String ACCEPTED = """
            {"commandId":"%s","tableId":"%s","outcome":"ACCEPTED"}""".formatted(COMMAND, TABLE);

    private final List<VenueId> venues = new ArrayList<>();
    private final List<SeatReply> replies = new ArrayList<>();
    private final RecordSeatReplyUseCase recording = (venue, reply) -> {
        venues.add(venue);
        replies.add(reply);
        return true;
    };

    @Test
    void aReplyIsRecordedForTheVenueOfTheTopic() {
        new SeatReplyListener(recording).onMessage(TOPIC, ACCEPTED);

        assertThat(venues).containsExactly(new VenueId(VENUE));
        assertThat(replies).containsExactly(new SeatReply.Accepted(new SeatRequestId(COMMAND), new TableId(TABLE)));
    }

    @Test
    void aBrokenReplyIsDropped() {
        new SeatReplyListener(recording).onMessage(TOPIC, "{\"commandId\":\"" + COMMAND + "\"}");

        assertThat(replies).isEmpty();
    }

    @Test
    void aReplyOnAnotherTopicIsDropped() {
        new SeatReplyListener(recording).onMessage("venues/" + VENUE + "/hub/ack", ACCEPTED);

        assertThat(replies).isEmpty();
    }

    @Test
    void anIgnoredReplyDoesNotStopTheListener() {
        assertThatCode(() -> new SeatReplyListener((venue, reply) -> false).onMessage(TOPIC, ACCEPTED))
                .doesNotThrowAnyException();
    }

    @Test
    void aFailureOfTheDatabaseDoesNotStopTheListener() {
        RecordSeatReplyUseCase failing = (venue, reply) -> {
            throw new IllegalStateException("database down");
        };

        assertThatCode(() -> new SeatReplyListener(failing).onMessage(TOPIC, ACCEPTED)).doesNotThrowAnyException();
    }
}
