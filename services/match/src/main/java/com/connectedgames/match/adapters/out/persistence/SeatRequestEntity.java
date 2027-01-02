package com.connectedgames.match.adapters.out.persistence;

import java.time.Instant;
import java.util.UUID;

import com.connectedgames.match.domain.PlayerId;
import com.connectedgames.match.domain.Side;
import com.connectedgames.match.domain.TableId;
import com.connectedgames.match.domain.VenueId;
import com.connectedgames.match.domain.seat.RefusalReason;
import com.connectedgames.match.domain.seat.SeatRequest;
import com.connectedgames.match.domain.seat.SeatRequestId;
import com.connectedgames.match.domain.seat.SeatRequestKind;
import com.connectedgames.match.domain.seat.SeatRequestStatus;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "seat_request")
class SeatRequestEntity {

    @Id
    private UUID id;
    private UUID venueId;
    private UUID tableId;
    private String playerId;
    @Enumerated(EnumType.STRING)
    private SeatRequestKind kind;
    @Enumerated(EnumType.STRING)
    private Side side;
    @Enumerated(EnumType.STRING)
    private SeatRequestStatus status;
    @Enumerated(EnumType.STRING)
    private RefusalReason reason;
    private Instant createdAt;

    protected SeatRequestEntity() {
    }

    static SeatRequestEntity from(SeatRequest request) {
        SeatRequestEntity row = new SeatRequestEntity();
        row.id = request.id().value();
        row.venueId = request.venueId().value();
        row.tableId = request.tableId().value();
        row.playerId = request.playerId().value();
        row.kind = request.kind();
        row.side = request.side();
        row.status = request.status();
        row.reason = request.reason();
        row.createdAt = request.createdAt();
        return row;
    }

    SeatRequest toDomain() {
        return new SeatRequest(new SeatRequestId(id), new VenueId(venueId), new TableId(tableId),
                new PlayerId(playerId), kind, side, status, reason, createdAt);
    }
}
