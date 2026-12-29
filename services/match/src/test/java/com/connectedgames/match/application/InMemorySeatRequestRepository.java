package com.connectedgames.match.application;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import com.connectedgames.match.application.port.out.SeatRequestRepository;
import com.connectedgames.match.domain.seat.SeatRequest;
import com.connectedgames.match.domain.seat.SeatRequestId;

class InMemorySeatRequestRepository implements SeatRequestRepository {

    private final Map<SeatRequestId, SeatRequest> requests = new HashMap<>();
    int saves;

    @Override
    public Optional<SeatRequest> findById(SeatRequestId id) {
        return Optional.ofNullable(requests.get(id));
    }

    @Override
    public void save(SeatRequest request) {
        saves++;
        requests.put(request.id(), request);
    }

    int count() {
        return requests.size();
    }
}
