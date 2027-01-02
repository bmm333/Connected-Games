package com.connectedgames.match.application;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.connectedgames.match.application.port.in.SeatReply;
import com.connectedgames.match.domain.PlayerId;
import com.connectedgames.match.domain.Side;
import com.connectedgames.match.domain.TableId;
import com.connectedgames.match.domain.VenueId;
import com.connectedgames.match.domain.seat.RefusalReason;
import com.connectedgames.match.domain.seat.SeatRequest;
import com.connectedgames.match.domain.seat.SeatRequestId;
import com.connectedgames.match.domain.seat.SeatRequestStatus;

import static org.assertj.core.api.Assertions.assertThat;

class RecordSeatReplyServiceTest {

    private static final Instant CREATED = Instant.parse("2026-12-29T20:00:00Z");
    private static final VenueId VENUE = new VenueId(UUID.randomUUID());
    private static final TableId TABLE = new TableId(UUID.randomUUID());
    private static final SeatRequest PENDING = SeatRequest.join(new SeatRequestId(UUID.randomUUID()), VENUE, TABLE,
            new PlayerId("player-1"), Side.RED, CREATED);

    private final InMemorySeatRequestRepository requests = new InMemorySeatRequestRepository();

    private RecordSeatReplyService at(Instant now) {
        return new RecordSeatReplyService(requests);
    }

    private SeatRequest saved() {
        return requests.findById(PENDING.id()).orElseThrow();
    }

    @Test
    void anAcceptedReplyIsKept() {
        requests.save(PENDING);

        boolean recorded = at(CREATED.plusSeconds(2)).record(VENUE, new SeatReply.Accepted(PENDING.id(), TABLE));

        assertThat(recorded).isTrue();
        assertThat(saved().status()).isEqualTo(SeatRequestStatus.ACCEPTED);
    }

    @Test
    void aRefusalIsKeptWithItsReason() {
        requests.save(PENDING);

        at(CREATED.plusSeconds(2)).record(VENUE, new SeatReply.Refused(PENDING.id(), TABLE, RefusalReason.BAD_CODE));

        assertThat(saved().status()).isEqualTo(SeatRequestStatus.REFUSED);
        assertThat(saved().reason()).isEqualTo(RefusalReason.BAD_CODE);
    }

    @Test
    void aReplyToAnUnknownRequestIsIgnored() {
        boolean recorded = at(CREATED).record(VENUE, new SeatReply.Accepted(new SeatRequestId(UUID.randomUUID()), TABLE));

        assertThat(recorded).isFalse();
        assertThat(requests.count()).isZero();
    }

    @Test
    void aSecondReplyIsIgnored() {
        requests.save(PENDING);
        at(CREATED.plusSeconds(1)).record(VENUE, new SeatReply.Accepted(PENDING.id(), TABLE));
        int saves = requests.saves;

        boolean recorded = at(CREATED.plusSeconds(2))
                .record(VENUE, new SeatReply.Refused(PENDING.id(), TABLE, RefusalReason.SIDE_TAKEN));

        assertThat(recorded).isFalse();
        assertThat(requests.saves).isEqualTo(saves);
        assertThat(saved().status()).isEqualTo(SeatRequestStatus.ACCEPTED);
    }

    @Test
    void aReplyAfter30SecondsStillCountsBecauseTheHubMaySeatThePlayerLate() {
        requests.save(PENDING);

        boolean recorded = at(CREATED.plusSeconds(90)).record(VENUE, new SeatReply.Accepted(PENDING.id(), TABLE));

        assertThat(recorded).isTrue();
        assertThat(saved().status()).isEqualTo(SeatRequestStatus.ACCEPTED);
    }

    @Test
    void theHubOfAnotherVenueCannotAnswer() {
        requests.save(PENDING);

        boolean recorded = at(CREATED.plusSeconds(1))
                .record(new VenueId(UUID.randomUUID()), new SeatReply.Accepted(PENDING.id(), TABLE));

        assertThat(recorded).isFalse();
        assertThat(saved().status()).isEqualTo(SeatRequestStatus.PENDING);
    }

    @Test
    void aReplyForAnotherTableIsIgnored() {
        requests.save(PENDING);

        boolean recorded = at(CREATED.plusSeconds(1))
                .record(VENUE, new SeatReply.Accepted(PENDING.id(), new TableId(UUID.randomUUID())));

        assertThat(recorded).isFalse();
        assertThat(saved().status()).isEqualTo(SeatRequestStatus.PENDING);
    }
}
