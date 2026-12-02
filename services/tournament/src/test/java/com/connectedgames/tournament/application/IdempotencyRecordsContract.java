package com.connectedgames.tournament.application;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.connectedgames.tournament.application.port.out.IdempotencyRecords;
import com.connectedgames.tournament.application.port.out.IdempotencyRecords.FirstCall;
import com.connectedgames.tournament.application.port.out.IdempotencyRecords.IdempotencyClaim;

import static org.assertj.core.api.Assertions.assertThat;

public abstract class IdempotencyRecordsContract {

    protected static final UUID KEY = new UUID(5, 1);
    protected static final Instant T0 = Instant.parse("2026-11-28T10:00:00Z");
    protected static final Instant EXPIRED_BEFORE = T0.minusSeconds(3600);

    protected IdempotencyRecords records;

    protected abstract IdempotencyRecords newRecords();

    @BeforeEach
    void create() {
        records = newRecords();
    }

    protected static IdempotencyClaim claim(String subject, UUID key, String fingerprint, UUID resource,
                                            Instant createdAt) {
        return new IdempotencyClaim(subject, key, fingerprint, resource, createdAt);
    }

    @Test
    void theFirstClaimWins() {
        assertThat(records.claim(claim("user-1", KEY, "fp-a", new UUID(9, 1), T0), EXPIRED_BEFORE)).isTrue();
    }

    @Test
    void whatWasClaimedCanBeFound() {
        records.claim(claim("user-1", KEY, "fp-a", new UUID(9, 1), T0), EXPIRED_BEFORE);

        assertThat(records.find("user-1", KEY)).contains(new FirstCall("fp-a", new UUID(9, 1)));
    }

    @Test
    void nothingIsFoundBeforeAClaim() {
        assertThat(records.find("user-1", KEY)).isEmpty();
    }

    @Test
    void aSecondClaimOfALiveKeyLosesAndKeepsTheFirst() {
        records.claim(claim("user-1", KEY, "fp-a", new UUID(9, 1), T0), EXPIRED_BEFORE);

        boolean second = records.claim(claim("user-1", KEY, "fp-b", new UUID(9, 2), T0.plusSeconds(5)),
                EXPIRED_BEFORE);

        assertThat(second).isFalse();
        assertThat(records.find("user-1", KEY)).contains(new FirstCall("fp-a", new UUID(9, 1)));
    }

    @Test
    void theSameKeyOfAnotherSubjectIsAnotherRecord() {
        records.claim(claim("user-1", KEY, "fp-a", new UUID(9, 1), T0), EXPIRED_BEFORE);

        boolean other = records.claim(claim("user-2", KEY, "fp-b", new UUID(9, 2), T0), EXPIRED_BEFORE);

        assertThat(other).isTrue();
        assertThat(records.find("user-1", KEY)).contains(new FirstCall("fp-a", new UUID(9, 1)));
        assertThat(records.find("user-2", KEY)).contains(new FirstCall("fp-b", new UUID(9, 2)));
    }

    @Test
    void anotherKeyOfTheSameSubjectIsAnotherRecord() {
        records.claim(claim("user-1", KEY, "fp-a", new UUID(9, 1), T0), EXPIRED_BEFORE);

        boolean other = records.claim(claim("user-1", new UUID(5, 2), "fp-b", new UUID(9, 2), T0), EXPIRED_BEFORE);

        assertThat(other).isTrue();
        assertThat(records.find("user-1", new UUID(5, 2))).contains(new FirstCall("fp-b", new UUID(9, 2)));
    }

    @Test
    void anExpiredKeyIsTakenOver() {
        records.claim(claim("user-1", KEY, "fp-a", new UUID(9, 1), T0), EXPIRED_BEFORE);

        boolean second = records.claim(claim("user-1", KEY, "fp-b", new UUID(9, 2), T0.plusSeconds(7200)),
                T0.plusSeconds(1));

        assertThat(second).isTrue();
        assertThat(records.find("user-1", KEY)).contains(new FirstCall("fp-b", new UUID(9, 2)));
    }

    @Test
    void aKeyCreatedExactlyAtTheLimitIsStillLive() {
        records.claim(claim("user-1", KEY, "fp-a", new UUID(9, 1), T0), EXPIRED_BEFORE);

        boolean second = records.claim(claim("user-1", KEY, "fp-b", new UUID(9, 2), T0.plusSeconds(7200)), T0);

        assertThat(second).isFalse();
        assertThat(records.find("user-1", KEY)).contains(new FirstCall("fp-a", new UUID(9, 1)));
    }

    @Test
    void aTakenOverKeyIsLiveAgain() {
        records.claim(claim("user-1", KEY, "fp-a", new UUID(9, 1), T0), EXPIRED_BEFORE);
        records.claim(claim("user-1", KEY, "fp-b", new UUID(9, 2), T0.plusSeconds(7200)), T0.plusSeconds(1));

        boolean third = records.claim(claim("user-1", KEY, "fp-c", new UUID(9, 3), T0.plusSeconds(7300)),
                T0.plusSeconds(1));

        assertThat(third).isFalse();
        assertThat(records.find("user-1", KEY)).contains(new FirstCall("fp-b", new UUID(9, 2)));
    }

    @Test
    void purgeRemovesTheOlderKeysAndCountsThem() {
        records.claim(claim("user-1", new UUID(5, 1), "fp", new UUID(9, 1), T0.minusSeconds(10)), EXPIRED_BEFORE);
        records.claim(claim("user-1", new UUID(5, 2), "fp", new UUID(9, 2), T0.minusSeconds(5)), EXPIRED_BEFORE);
        records.claim(claim("user-1", new UUID(5, 3), "fp", new UUID(9, 3), T0), EXPIRED_BEFORE);
        records.claim(claim("user-1", new UUID(5, 4), "fp", new UUID(9, 4), T0.plusSeconds(5)), EXPIRED_BEFORE);

        int removed = records.purge(T0);

        assertThat(removed).isEqualTo(2);
        assertThat(records.find("user-1", new UUID(5, 1))).isEmpty();
        assertThat(records.find("user-1", new UUID(5, 2))).isEmpty();
        assertThat(records.find("user-1", new UUID(5, 3))).isPresent();
        assertThat(records.find("user-1", new UUID(5, 4))).isPresent();
    }

    @Test
    void purgeOfNothingRemovesNothing() {
        assertThat(records.purge(T0)).isZero();
    }

    @Test
    void aPurgedKeyCanBeClaimedAgain() {
        records.claim(claim("user-1", KEY, "fp-a", new UUID(9, 1), T0.minusSeconds(10)), EXPIRED_BEFORE);
        records.purge(T0);

        boolean again = records.claim(claim("user-1", KEY, "fp-b", new UUID(9, 2), T0), EXPIRED_BEFORE);

        assertThat(again).isTrue();
        assertThat(records.find("user-1", KEY)).contains(new FirstCall("fp-b", new UUID(9, 2)));
    }
}
