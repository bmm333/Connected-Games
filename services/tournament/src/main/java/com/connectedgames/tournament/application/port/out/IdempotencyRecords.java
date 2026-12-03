package com.connectedgames.tournament.application.port.out;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface IdempotencyRecords {

    boolean claim(IdempotencyClaim claim, Instant expiredBefore);

    Optional<FirstCall> find(String subject, UUID key);

    int purge(Instant createdBefore);

    record IdempotencyClaim(String subject, UUID key, String fingerprint, UUID resourceId, Instant createdAt) {
    }

    record FirstCall(String fingerprint, UUID resourceId) {
    }
}
