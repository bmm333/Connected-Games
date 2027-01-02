package com.connectedgames.tournament.application.port.out;

import java.util.Map;
import java.util.Objects;

import com.connectedgames.tournament.application.port.in.Page;
import com.connectedgames.tournament.domain.GameTypeId;
import com.connectedgames.tournament.domain.OrganizationId;
import com.connectedgames.tournament.domain.PlayerId;
import com.connectedgames.tournament.domain.VenueId;
import com.connectedgames.tournament.domain.tournament.TournamentStatus;

public record TournamentSearch(TournamentStatus status, GameTypeId gameTypeId, VenueId venueId,
                               OrganizationId organizationId, PlayerId registeredPlayer,
                               Map<VenueId, OrganizationId> draftsAt, boolean allDrafts, Page page) {

    public TournamentSearch {
        Objects.requireNonNull(draftsAt, "draftsAt");
        Objects.requireNonNull(page, "page");
        draftsAt = Map.copyOf(draftsAt);
    }
}
