package com.connectedgames.tournament.application;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import com.connectedgames.tournament.application.port.in.Idempotency;
import com.connectedgames.tournament.application.port.out.IdempotencyRecords;
import com.connectedgames.tournament.application.port.out.IdempotencyRecords.FirstCall;
import com.connectedgames.tournament.application.port.out.IdempotencyRecords.IdempotencyClaim;

final class Replays {
    
    private final IdempotencyRecords records;
    private final Clock clock;

    Replays(IdempotencyRecords records,Clock clock){
        this.records=records;
        this.clock=clock;
    }
    Optional<UUID> earlier(Idempotency idempotency,UUID resourceId){
        Instant now = clock.instant();
        IdempotencyClaim claim = new IdempotencyClaim(idempotency.subject(),idempotency.key(),idempotency.fingerprint(),resourceId,now);
        if(records.claim(claim,now.minus(Idempotency.WINDOW))){
            return Optional.empty();
        }
        FirstCall first=records.find(idempotency.subject(),idempotency.key())
                    .orElseThrow(() -> new IllegalStateException("The idempotency record disappeared"));
        if(!first.fingerprint().equals(idempotency.fingerprint())){
            throw new IdempotencyKeyReusedException();
        }
        return Optional.of(first.resourceId());
    }

    
}
