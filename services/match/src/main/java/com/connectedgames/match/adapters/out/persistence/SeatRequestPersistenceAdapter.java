package com.connectedgames.match.adapters.out.persistence;

import java.util.Optional;

import org.springframework.stereotype.Component;

import com.connectedgames.match.application.port.out.SeatRequestRepository;
import com.connectedgames.match.domain.seat.SeatRequest;
import com.connectedgames.match.domain.seat.SeatRequestId;

@Component
class SeatRequestPersistenceAdapter implements SeatRequestRepository {

    private final SeatRequestJpaRepository jpa;

    SeatRequestPersistenceAdapter(SeatRequestJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public Optional<SeatRequest> findById(SeatRequestId id) {
        return jpa.findById(id.value()).map(SeatRequestEntity::toDomain);
    }

    @Override
    public void save(SeatRequest request) {
        jpa.save(SeatRequestEntity.from(request));
    }
}
