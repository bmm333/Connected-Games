package com.connectedgames.tournament.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.connectedgames.tournament.application.InMemoryIdempotencyRecords;
import com.connectedgames.tournament.application.port.out.IdempotencyRecords.IdempotencyClaim;

class IdempotencyPurgeTest {

    private static final Instant NOW = Instant.parse("2026-12-02T10:00:00Z");

    private final InMemoryIdempotencyRecords records = new InMemoryIdempotencyRecords();
    private final IdempotencyPurge purge = new IdempotencyPurge(records, Clock.fixed(NOW, ZoneOffset.UTC));

    private void claim(int index, Instant createdAt) {
        records.claim(new IdempotencyClaim("user-1", new UUID(5, index), "fp", new UUID(9, index), createdAt),
                createdAt.minus(Duration.ofDays(30)));
    }

    @Test
    void removesWhatIsOlderThanTheWindow() {
        claim(1, NOW.minus(Duration.ofHours(24)).minusMillis(1));
        claim(2, NOW.minus(Duration.ofHours(48)));

        purge.purge();

        assertThat(records.size()).isZero();
    }

    @Test
    void keepsWhatIsStillInsideTheWindow() {
        claim(1, NOW.minus(Duration.ofHours(24)));
        claim(2, NOW.minus(Duration.ofHours(1)));
        claim(3, NOW);

        purge.purge();

        assertThat(records.size()).isEqualTo(3);
    }

    @Test
    void doesNothingWithoutKeys() {
        purge.purge();

        assertThat(records.size()).isZero();
    }
}
