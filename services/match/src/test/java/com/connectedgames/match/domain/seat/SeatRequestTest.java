package com.connectedgames.match.domain.seat;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.connectedgames.match.domain.PlayerId;
import com.connectedgames.match.domain.Side;
import com.connectedgames.match.domain.TableId;
import com.connectedgames.match.domain.VenueId;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SeatRequestTest {

    private static final Instant AT = Instant.parse("2026-12-29T20:00:00Z");
    private static final SeatRequestId ID = new SeatRequestId(UUID.randomUUID());
    private static final VenueId VENUE = new VenueId(UUID.randomUUID());
    private static final TableId TABLE = new TableId(UUID.randomUUID());
    private static final PlayerId PLAYER = new PlayerId("player-1");

    private static SeatRequest join() {
        return SeatRequest.join(ID, VENUE, TABLE, PLAYER, Side.RED, AT);
    }

    @Test
    void aJoinStartsPendingWithItsSide() {
        SeatRequest request = join();

        assertThat(request.kind()).isEqualTo(SeatRequestKind.JOIN);
        assertThat(request.side()).isEqualTo(Side.RED);
        assertThat(request.status()).isEqualTo(SeatRequestStatus.PENDING);
        assertThat(request.reason()).isNull();
        assertThat(request.createdAt()).isEqualTo(AT);
    }

    @Test
    void aLeaveStartsPendingWithoutSide() {
        SeatRequest request = SeatRequest.leave(ID, VENUE, TABLE, PLAYER, AT);

        assertThat(request.kind()).isEqualTo(SeatRequestKind.LEAVE);
        assertThat(request.side()).isNull();
        assertThat(request.status()).isEqualTo(SeatRequestStatus.PENDING);
    }

    @Test
    void aJoinWithoutSideIsRefused() {
        assertThatThrownBy(() -> SeatRequest.join(ID, VENUE, TABLE, PLAYER, null, AT))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aLeaveWithASideIsRefused() {
        assertThatThrownBy(() -> new SeatRequest(ID, VENUE, TABLE, PLAYER, SeatRequestKind.LEAVE, Side.BLUE,
                SeatRequestStatus.PENDING, null, AT)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void onlyARefusalHasAReason() {
        assertThatThrownBy(() -> new SeatRequest(ID, VENUE, TABLE, PLAYER, SeatRequestKind.JOIN, Side.RED,
                SeatRequestStatus.REFUSED, null, AT)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new SeatRequest(ID, VENUE, TABLE, PLAYER, SeatRequestKind.JOIN, Side.RED,
                SeatRequestStatus.ACCEPTED, RefusalReason.BAD_CODE, AT)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void itBelongsToThePlayerThatMadeIt() {
        assertThat(join().isOf(new PlayerId("player-1"))).isTrue();
        assertThat(join().isOf(new PlayerId("player-2"))).isFalse();
    }

    @Test
    void itWaitsForAnAnswerFor30Seconds() {
        assertThat(join().isPendingAt(AT.plusSeconds(30).minusMillis(1))).isTrue();
        assertThat(join().isPendingAt(AT.plusSeconds(30))).isFalse();
    }

    @Test
    void beforeThe30SecondsItReadsPending() {
        SeatRequest seen = join().seenAt(AT.plusSeconds(29));

        assertThat(seen.status()).isEqualTo(SeatRequestStatus.PENDING);
        assertThat(seen.reason()).isNull();
    }

    @Test
    void after30SecondsWithoutAnswerItReadsRefusedWithNoAnswer() {
        SeatRequest seen = join().seenAt(AT.plusSeconds(30));

        assertThat(seen.status()).isEqualTo(SeatRequestStatus.REFUSED);
        assertThat(seen.reason()).isEqualTo(RefusalReason.NO_ANSWER);
        assertThat(seen.id()).isEqualTo(ID);
        assertThat(seen.side()).isEqualTo(Side.RED);
    }

    @Test
    void anAnswerDoesNotChangeWithTime() {
        SeatRequest accepted = join().accept();

        assertThat(accepted.seenAt(AT.plusSeconds(3600))).isEqualTo(accepted);
    }

    @Test
    void theHubAcceptsIt() {
        SeatRequest accepted = join().accept();

        assertThat(accepted.status()).isEqualTo(SeatRequestStatus.ACCEPTED);
        assertThat(accepted.reason()).isNull();
    }

    @Test
    void theHubRefusesItWithItsReason() {
        SeatRequest refused = join().refuse(RefusalReason.SIDE_TAKEN);

        assertThat(refused.status()).isEqualTo(SeatRequestStatus.REFUSED);
        assertThat(refused.reason()).isEqualTo(RefusalReason.SIDE_TAKEN);
    }

    @Test
    void aRequestIsAnsweredOnce() {
        SeatRequest accepted = join().accept();

        assertThatThrownBy(() -> accepted.refuse(RefusalReason.BAD_CODE))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> accepted.accept()).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void anAnswerAfter30SecondsStillCountsAndReplacesTheNoAnswer() {
        SeatRequest late = join();

        assertThat(late.seenAt(AT.plusSeconds(31)).reason()).isEqualTo(RefusalReason.NO_ANSWER);
        assertThat(late.accept().seenAt(AT.plusSeconds(90)).status()).isEqualTo(SeatRequestStatus.ACCEPTED);
    }
}
