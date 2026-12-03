package com.connectedgames.tournament.adapters.out.persistence;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.connectedgames.tournament.application.port.out.IdempotencyRecords;

import jakarta.persistence.EntityManager;

@Component
@Transactional
class IdempotencyPersistenceAdapter implements IdempotencyRecords {

    private final EntityManager entityManager;

    IdempotencyPersistenceAdapter(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @Override
    public boolean claim(IdempotencyClaim claim, Instant expiredBefore) {
        int written = entityManager.createNativeQuery("""
                INSERT INTO {h-schema}idempotency (subject, idempotency_key, fingerprint, resource_id, created_at)
                VALUES (:subject, :key, :fingerprint, :resourceId, :createdAt)
                ON CONFLICT (subject, idempotency_key) DO UPDATE
                SET fingerprint = EXCLUDED.fingerprint, resource_id = EXCLUDED.resource_id,
                    created_at = EXCLUDED.created_at
                WHERE {h-schema}idempotency.created_at < :expiredBefore
                """)
                .setParameter("subject", claim.subject())
                .setParameter("key", claim.key())
                .setParameter("fingerprint", claim.fingerprint())
                .setParameter("resourceId", claim.resourceId())
                .setParameter("createdAt", claim.createdAt())
                .setParameter("expiredBefore", expiredBefore)
                .executeUpdate();
        return written == 1;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<FirstCall> find(String subject, UUID key) {
        List<?> rows = entityManager.createNativeQuery("""
                SELECT fingerprint, resource_id FROM {h-schema}idempotency
                WHERE subject = :subject AND idempotency_key = :key
                """)
                .setParameter("subject", subject)
                .setParameter("key", key)
                .getResultList();
        return rows.stream()
                .map(row -> (Object[]) row)
                .map(row -> new FirstCall((String) row[0], (UUID) row[1]))
                .findFirst();
    }

    @Override
    public int purge(Instant createdBefore) {
        return entityManager.createNativeQuery("DELETE FROM {h-schema}idempotency WHERE created_at < :before")
                .setParameter("before", createdBefore)
                .executeUpdate();
    }
}
