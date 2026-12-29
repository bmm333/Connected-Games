package com.connectedgames.match.application.port.in;

import com.connectedgames.match.domain.seat.SeatRequest;
import com.connectedgames.match.domain.seat.SeatRequestId;

public interface GetSeatRequestUseCase {

    SeatRequest getSeatRequest(Caller caller, SeatRequestId id);
}
