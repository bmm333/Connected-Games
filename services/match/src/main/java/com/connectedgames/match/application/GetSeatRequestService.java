package com.connectedgames.match.application;

import java.time.Clock;

import com.connectedgames.match.application.port.in.Caller;
import com.connectedgames.match.application.port.in.GetSeatRequestUseCase;
import com.connectedgames.match.application.port.out.SeatRequestRepository;
import com.connectedgames.match.domain.seat.SeatRequest;
import com.connectedgames.match.domain.seat.SeatRequestId;

public final class GetSeatRequestService implements GetSeatRequestUseCase {

    private final SeatRequestRepository requests;
    private final Clock clock;

    public GetSeatRequestService(SeatRequestRepository requests, Clock clock) {
        this.requests = requests;
        this.clock = clock;
    }

    @Override
    public SeatRequest getSeatRequest(Caller caller, SeatRequestId id) {
        return caller.player()
                .flatMap(player -> requests.findById(id).filter(request -> request.isOf(player)))
                .map(request -> request.seenAt(clock.instant()))
                .orElseThrow(SeatRequestNotFoundException::new);
    }
}
