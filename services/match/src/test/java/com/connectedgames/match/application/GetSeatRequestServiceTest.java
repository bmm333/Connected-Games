package com.connectedgames.match.application;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.connectedgames.match.application.port.in.Caller;
import com.connectedgames.match.domain.PlayerId;
import com.connectedgames.match.domain.Side;
import com.connectedgames.match.domain.TableId;
import com.connectedgames.match.domain.VenueId;
import com.connectedgames.match.domain.seat.RefusalReason;
import com.connectedgames.match.domain.seat.SeatRequest;
import com.connectedgames.match.domain.seat.SeatRequestId;
import com.connectedgames.match.domain.seat.SeatRequestStatus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GetSeatRequestServiceTest {

    private static final Instant CREATED = Instant.parse("2026-12-29T20:00:00Z");
    private static final String OWNER = "player-1";
    private static final SeatRequest PENDING = SeatRequest.join(new SeatRequestId(UUID.randomUUID()),
            new VenueId(UUID.randomUUID()), new TableId(UUID.randomUUID()), new PlayerId(OWNER), Side.RED, CREATED);

    private final InMemorySeatRequestRepository requests = new InMemorySeatRequestRepository();

    private GetSeatRequestService at(Instant now) {
        return new GetSeatRequestService(requests, Clock.fixed(now, ZoneOffset.UTC));
    }

    @Test
    void theOwnerReadsItsRequest() {
        requests.save(PENDING);

        assertThat(at(CREATED.plusSeconds(5)).getSeatRequest(new Caller("GUEST", OWNER), PENDING.id()))
                .isEqualTo(PENDING);
    }

    @Test
    void forAnotherPlayerItDoesNotExist() {
        requests.save(PENDING);

        assertThatThrownBy(() -> at(CREATED).getSeatRequest(new Caller("USER", "player-2"), PENDING.id()))
                .isInstanceOf(SeatRequestNotFoundException.class);
    }

    @Test
    void forADisplayItDoesNotExist() {
        requests.save(PENDING);

        assertThatThrownBy(() -> at(CREATED).getSeatRequest(new Caller("DEVICE", OWNER), PENDING.id()))
                .isInstanceOf(SeatRequestNotFoundException.class);
    }

    @Test
    void anUnknownRequestDoesNotExist() {
        assertThatThrownBy(() -> at(CREATED).getSeatRequest(new Caller("GUEST", OWNER),
                new SeatRequestId(UUID.randomUUID()))).isInstanceOf(SeatRequestNotFoundException.class);
    }

    @Test
    void after30SecondsWithoutAnswerItIsRefusedWithNoAnswer() {
        requests.save(PENDING);

        SeatRequest read = at(CREATED.plusSeconds(30)).getSeatRequest(new Caller("GUEST", OWNER), PENDING.id());

        assertThat(read.status()).isEqualTo(SeatRequestStatus.REFUSED);
        assertThat(read.reason()).isEqualTo(RefusalReason.NO_ANSWER);
    }

    @Test
    void anAnsweredRequestReadsAsAnswered() {
        requests.save(PENDING.accept());

        SeatRequest read = at(CREATED.plusSeconds(600)).getSeatRequest(new Caller("GUEST", OWNER), PENDING.id());

        assertThat(read.status()).isEqualTo(SeatRequestStatus.ACCEPTED);
    }
}
