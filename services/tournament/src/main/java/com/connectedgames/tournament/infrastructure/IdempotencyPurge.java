package com.connectedgames.tournament.infrastructure;

import java.time.Clock;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;

import com.connectedgames.tournament.application.port.in.Idempotency;
import com.connectedgames.tournament.application.port.out.IdempotencyRecords;

class IdempotencyPurge {

    private static final Logger log = LoggerFactory.getLogger(IdempotencyPurge.class);

    private final IdempotencyRecords records;
    private final Clock clock;

    IdempotencyPurge(IdempotencyRecords records, Clock clock) {
        this.records = records;
        this.clock = clock;
    }

    @Scheduled(initialDelayString = "PT1M", fixedDelayString = "PT1H")
    void purge() {
        int removed = records.purge(clock.instant().minus(Idempotency.WINDOW));
        if (removed > 0) {
            log.info("Removed {} expired idempotency keys", removed);
        }
    }
}
