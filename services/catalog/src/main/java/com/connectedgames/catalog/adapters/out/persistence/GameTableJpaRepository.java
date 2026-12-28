package com.connectedgames.catalog.adapters.out.persistence;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

interface GameTableJpaRepository extends JpaRepository<GameTableEntity, UUID> {
    Optional<GameTableEntity> findByQrCode(String qrCode);
    List<GameTableEntity> findByVenueIdOrderByName(UUID venueId);
    boolean existsByVenueIdAndName(UUID venueId, String name);
    boolean existsByGameTypeId(UUID gameTypeId);
    boolean existsByVenueId(UUID venueId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from GameTableEntity t where t.id = :id")
    Optional<GameTableEntity> findByIdForUpdate(@Param("id") UUID id);
}
