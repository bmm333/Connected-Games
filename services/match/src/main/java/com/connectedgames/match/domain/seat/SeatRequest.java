package com.connectedgames.match.domain.seat;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;

import com.connectedgames.match.domain.PlayerId;
import com.connectedgames.match.domain.Side;
import com.connectedgames.match.domain.TableId;
import com.connectedgames.match.domain.VenueId;

public record SeatRequest(SeatRequestId id, VenueId venueId, TableId tableId, PlayerId playerId,
                          SeatRequestKind kind, Side side, SeatRequestStatus status, RefusalReason reason,
                          Instant createdAt) {

    public static final Duration ANSWER_TIME = Duration.ofSeconds(30);

    public SeatRequest {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(venueId, "venueId");
        Objects.requireNonNull(tableId, "tableId");
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(createdAt, "createdAt");
        if ((kind == SeatRequestKind.JOIN) != (side != null)) {
            throw new IllegalArgumentException("A JOIN has a side, a LEAVE has none");
        }
        if ((status == SeatRequestStatus.REFUSED) != (reason != null)) {
            throw new IllegalArgumentException("A refused request has a reason, any other has none");
        }
    }

    public static SeatRequest join(SeatRequestId id, VenueId venueId, TableId tableId, PlayerId playerId, Side side,
                                   Instant at) {
        return new SeatRequest(id, venueId, tableId, playerId, SeatRequestKind.JOIN, side,
                SeatRequestStatus.PENDING, null, at);
    }

    public static SeatRequest leave(SeatRequestId id, VenueId venueId, TableId tableId, PlayerId playerId,
                                    Instant at) {
        return new SeatRequest(id, venueId, tableId, playerId, SeatRequestKind.LEAVE, null,
                SeatRequestStatus.PENDING, null, at);
    }

    public boolean isOf(PlayerId player) {
        return playerId.equals(player);
    }

    public boolean isPendingAt(Instant now) {
        return status == SeatRequestStatus.PENDING && now.isBefore(createdAt.plus(ANSWER_TIME));
    }

    public SeatRequest seenAt(Instant now) {
        if (status != SeatRequestStatus.PENDING || isPendingAt(now)) {
            return this;
        }
        return answered(SeatRequestStatus.REFUSED, RefusalReason.NO_ANSWER);
    }

    public boolean isWaiting() {
        return status == SeatRequestStatus.PENDING;
    }

    public SeatRequest accept() {
        requireWaiting();
        return answered(SeatRequestStatus.ACCEPTED, null);
    }

    public SeatRequest refuse(RefusalReason why) {
        Objects.requireNonNull(why, "why");
        requireWaiting();
        return answered(SeatRequestStatus.REFUSED, why);
    }

    private void requireWaiting() {
        if (!isWaiting()) {
            throw new IllegalStateException("The request " + id.value() + " is not waiting for an answer");
        }
    }

    private SeatRequest answered(SeatRequestStatus newStatus, RefusalReason why) {
        return new SeatRequest(id, venueId, tableId, playerId, kind, side, newStatus, why, createdAt);
    }
}
