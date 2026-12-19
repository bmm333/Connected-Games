package com.connectedgames.match.adapters.out.persistence;

import com.connectedgames.match.domain.match.MatchStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

interface MatchJpaRepository extends JpaRepository<MatchEntity, UUID> {

    // A lock on a number, not on a row: the first event of a match has no row to lock yet.
    // The number is a hash of the match id: two matches with the same hash only wait for each other.
    // xact: Postgres releases it at commit or rollback, also when the copy dies.
    @Query(value = "select 1 from pg_advisory_xact_lock(hashtextextended(cast(:id as text), 0))", nativeQuery = true)
    int lock(@Param("id") UUID id);

    Optional<MatchEntity> findFirstByTableIdAndStatusOrderByStartedAtDesc(UUID tableId, MatchStatus status);
}
