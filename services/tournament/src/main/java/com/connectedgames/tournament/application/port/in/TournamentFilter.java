package com.connectedgames.tournament.application.port.in;

import java.util.Objects;

import com.connectedgames.tournament.domain.GameTypeId;
import com.connectedgames.tournament.domain.OrganizationId;
import com.connectedgames.tournament.domain.VenueId;
import com.connectedgames.tournament.domain.tournament.TournamentStatus;

public record TournamentFilter(TournamentStatus status, GameTypeId gameTypeId, VenueId venueId,
                               OrganizationId organizationId, boolean mine, Page page) {

    public TournamentFilter {
        Objects.requireNonNull(page, "page");
    }
}
