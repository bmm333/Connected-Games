package com.connectedgames.identity.adapters.out.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

interface SessionJpaRepository extends JpaRepository<SessionEntity, UUID> {
    List<SessionEntity> findBySubjectId(UUID subjectId);

    @Transactional
    @Modifying
    @Query("update SessionEntity s set s.refreshExpiresAt = :refreshExpiresAt "
            + "where s.id = :id and s.revokedAt is null and s.refreshExpiresAt > :now")
    int extend(@Param("id") UUID id, @Param("refreshExpiresAt") Instant refreshExpiresAt, @Param("now") Instant now);
}
