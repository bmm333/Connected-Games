package com.connectedgames.tournament.application;

import com.connectedgames.tournament.application.port.out.IdempotencyRecords;

class InMemoryIdempotencyRecordsTest extends IdempotencyRecordsContract {

    @Override
    protected IdempotencyRecords newRecords() {
        return new InMemoryIdempotencyRecords();
    }
}
