package com.connectedgames.match.adapters.out.persistence;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

interface SeatRequestJpaRepository extends JpaRepository<SeatRequestEntity, UUID> {
}
