package com.connectedgames.tournament.adapters.out.persistence;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;

interface TournamentJpaRepository extends JpaRepository<TournamentEntity, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from TournamentEntity t where t.id = :id")
    Optional<TournamentEntity> findByIdForUpdate(@Param("id") UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from TournamentEntity t "
            + "where t.id = (select m.tournament.id from TournamentMatchEntity m where m.id = :matchId)")
    Optional<TournamentEntity> findByMatchIdForUpdate(@Param("matchId") UUID matchId);
}
