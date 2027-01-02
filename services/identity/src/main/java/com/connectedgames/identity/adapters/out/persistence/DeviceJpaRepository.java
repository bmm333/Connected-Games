package com.connectedgames.identity.adapters.out.persistence;

import com.connectedgames.identity.domain.device.Surface;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

interface DeviceJpaRepository extends JpaRepository<DeviceEntity, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select d from DeviceEntity d where d.tableId = :tableId and d.surface = :surface")
    Optional<DeviceEntity> findByTableForUpdate(@Param("tableId") UUID tableId, @Param("surface") Surface surface);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select d from DeviceEntity d where d.id = :id")
    Optional<DeviceEntity> findByIdForUpdate(@Param("id") UUID id);

    @Query("select d from DeviceEntity d where d.venueId = :venueId order by d.lastSeenAt desc, d.id")
    List<DeviceEntity> findByVenue(@Param("venueId") UUID venueId);

    @Transactional
    @Modifying
    @Query("update DeviceEntity d set d.lastSeenAt = :at where d.id = :id and d.lastSeenAt < :at")
    int markSeen(@Param("id") UUID id, @Param("at") Instant at);
}
