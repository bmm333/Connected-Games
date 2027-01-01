package com.connectedgames.catalog.adapters.out.persistence;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

interface VenueJpaRepository extends JpaRepository<VenueEntity, UUID> {
    List<VenueEntity> findAllByOrderByName();
    List<VenueEntity> findByCityIgnoreCaseOrderByName(String city);
    List<VenueEntity> findByOrganizationIdOrderByName(UUID organizationId);
    List<VenueEntity> findByCityIgnoreCaseAndOrganizationIdOrderByName(String city, UUID organizationId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select v from VenueEntity v where v.id = :id")
    Optional<VenueEntity> findByIdForUpdate(@Param("id") UUID id);
}
