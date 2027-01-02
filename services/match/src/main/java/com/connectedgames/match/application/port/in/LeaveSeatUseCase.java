package com.connectedgames.match.application.port.in;

import com.connectedgames.match.domain.TableId;
import com.connectedgames.match.domain.VenueId;
import com.connectedgames.match.domain.seat.SeatRequest;

public interface LeaveSeatUseCase {

    SeatRequest leaveSeat(Caller caller, VenueId venueId, TableId tableId);
}
