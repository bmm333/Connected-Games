package com.connectedgames.match.application.port.out;

import com.connectedgames.match.domain.PlayerId;
import com.connectedgames.match.domain.Side;
import com.connectedgames.match.domain.TableId;
import com.connectedgames.match.domain.VenueId;
import com.connectedgames.match.domain.seat.DisplayName;
import com.connectedgames.match.domain.seat.JoinCode;
import com.connectedgames.match.domain.seat.SeatRequestId;

public sealed interface SeatCommand {

    SeatRequestId commandId();

    VenueId venueId();

    TableId tableId();

    PlayerId participantId();

    record JoinSide(SeatRequestId commandId, VenueId venueId, TableId tableId, PlayerId participantId, Side side,
                    DisplayName displayName, JoinCode joinCode) implements SeatCommand {
    }

    record LeaveSide(SeatRequestId commandId, VenueId venueId, TableId tableId, PlayerId participantId)
            implements SeatCommand {
    }
}
