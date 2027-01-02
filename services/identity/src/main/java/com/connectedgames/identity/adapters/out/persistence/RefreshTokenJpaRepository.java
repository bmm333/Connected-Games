package com.connectedgames.identity.adapters.out.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

interface RefreshTokenJpaRepository extends JpaRepository<RefreshTokenEntity, String> {

    /** @return 1 if this call marked the token, 0 if it was already used */
    @Transactional
    @Modifying
    @Query("update RefreshTokenEntity t set t.usedAt = :usedAt where t.tokenHash = :tokenHash and t.usedAt is null")
    int markUsed(@Param("tokenHash") String tokenHash, @Param("usedAt") Instant usedAt);

    @Transactional
    @Modifying
    @Query("update RefreshTokenEntity t set t.replacedBy = :successor where t.tokenHash = :tokenHash")
    int recordSuccessor(@Param("tokenHash") String tokenHash, @Param("successor") String successor);

    @Transactional
    @Modifying
    @Query("update RefreshTokenEntity t set t.retriedAt = :at where t.tokenHash = :tokenHash and t.retriedAt is null")
    int claimRetry(@Param("tokenHash") String tokenHash, @Param("at") Instant at);

    @Transactional
    @Modifying
    @Query("update RefreshTokenEntity t set t.usedAt = coalesce(t.usedAt, :at), t.retriedAt = coalesce(t.retriedAt, :at) "
            + "where t.tokenHash = :tokenHash")
    int invalidate(@Param("tokenHash") String tokenHash, @Param("at") Instant at);
}
