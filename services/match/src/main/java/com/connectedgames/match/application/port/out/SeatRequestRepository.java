package com.connectedgames.match.application.port.out;

import java.util.Optional;

import com.connectedgames.match.domain.seat.SeatRequest;
import com.connectedgames.match.domain.seat.SeatRequestId;

public interface SeatRequestRepository {

    Optional<SeatRequest> findById(SeatRequestId id);

    void save(SeatRequest request);
}
