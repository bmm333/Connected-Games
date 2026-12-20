package com.connectedgames.match.adapters.out.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

interface OutboxEventJpaRepository extends JpaRepository<OutboxEventEntity, Long> {

    boolean existsByTypeAndMatchId(String type, UUID matchId);

    // Several copies of match read this table at the same time. FOR UPDATE keeps the rows locked until the publisher
    // commits. SKIP LOCKED makes a copy pass over the rows another copy holds, instead of waiting for them.
    // Native SQL, so the schema is written here: a native query does not use the default_schema of Hibernate.
    @Query(value = """
        select * from match.outbox_event
        where published_at is null
        order by seq
        limit :limit
        for update skip locked
        """, nativeQuery = true)
    List<OutboxEventEntity> lockUnpublished(@Param("limit") int limit);

    /** Joins the transaction of the publisher: the mark is saved together with the release of the lock. */
    @Transactional
    @Modifying
    @Query("update OutboxEventEntity e set e.publishedAt = :at where e.eventId = :eventId and e.publishedAt is null")
    int markPublished(@Param("eventId") UUID eventId, @Param("at") Instant at);
}
