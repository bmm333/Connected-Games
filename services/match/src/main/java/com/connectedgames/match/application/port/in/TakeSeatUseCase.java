package com.connectedgames.match.application.port.in;

import com.connectedgames.match.domain.seat.SeatRequest;

public interface TakeSeatUseCase {

    SeatRequest takeSeat(Caller caller, TakeSeat seat);
}
