package com.connectedgames.tournament.application;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.connectedgames.tournament.application.port.out.IdempotencyRecords;

public final class InMemoryIdempotencyRecords implements IdempotencyRecords {

    private record Stored(String fingerprint, UUID resourceId, Instant createdAt) {
    }

    private final Map<String, Stored> rows = new HashMap<>();

    private static String keyOf(String subject, UUID key) {
        return subject + "|" + key;
    }

    @Override
    public boolean claim(IdempotencyClaim claim, Instant expiredBefore) {
        String row = keyOf(claim.subject(), claim.key());
        Stored existing = rows.get(row);
        if (existing != null && !existing.createdAt().isBefore(expiredBefore)) {
            return false;
        }
        rows.put(row, new Stored(claim.fingerprint(), claim.resourceId(), claim.createdAt()));
        return true;
    }

    @Override
    public Optional<FirstCall> find(String subject, UUID key) {
        return Optional.ofNullable(rows.get(keyOf(subject, key)))
                .map(stored -> new FirstCall(stored.fingerprint(), stored.resourceId()));
    }

    @Override
    public int purge(Instant createdBefore) {
        int before = rows.size();
        rows.values().removeIf(stored -> stored.createdAt().isBefore(createdBefore));
        return before - rows.size();
    }

    public int size() {
        return rows.size();
    }
}
