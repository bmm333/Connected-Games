package com.connectedgames.match.application.port.in;

import java.util.Objects;

import com.connectedgames.match.domain.Side;
import com.connectedgames.match.domain.TableId;
import com.connectedgames.match.domain.VenueId;

public record TakeSeat(VenueId venueId, TableId tableId, Side side, String joinCode, String displayName) {

    public TakeSeat {
        Objects.requireNonNull(venueId, "venueId");
        Objects.requireNonNull(tableId, "tableId");
        Objects.requireNonNull(side, "side");
    }
}
