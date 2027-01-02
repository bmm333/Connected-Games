package com.connectedgames.catalog.adapters.out.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

interface SensorJpaRepository extends JpaRepository<SensorEntity, UUID> {
    List<SensorEntity> findByGameTypeIdOrderByOrdinal(UUID gameTypeId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from SensorEntity s where s.gameTypeId = :gameTypeId")
    void deleteByGameTypeId(@Param("gameTypeId") UUID gameTypeId);
}
