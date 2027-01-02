package com.connectedgames.tournament.domain.match;

import java.util.Objects;

import com.connectedgames.tournament.domain.TableId;
import com.connectedgames.tournament.domain.VenueId;

public record MatchTable(VenueId venueId, TableId tableId) {

    public MatchTable {
        Objects.requireNonNull(venueId, "venueId");
        Objects.requireNonNull(tableId, "tableId");
    }
}
