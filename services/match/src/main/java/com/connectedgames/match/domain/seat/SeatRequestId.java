package com.connectedgames.match.domain.seat;

import java.util.Objects;
import java.util.UUID;

public record SeatRequestId(UUID value) {
    public SeatRequestId { Objects.requireNonNull(value); }
}
