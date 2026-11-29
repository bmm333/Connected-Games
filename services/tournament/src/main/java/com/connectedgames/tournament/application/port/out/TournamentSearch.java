package com.connectedgames.tournament.application.port.out;

import java.util.Objects;
import java.util.Set;

import com.connectedgames.tournament.application.port.in.Page;
import com.connectedgames.tournament.domain.GameTypeId;
import com.connectedgames.tournament.domain.OrganizationId;
import com.connectedgames.tournament.domain.PlayerId;
import com.connectedgames.tournament.domain.VenueId;
import com.connectedgames.tournament.domain.tournament.TournamentStatus;

public record TournamentSearch(TournamentStatus status, GameTypeId gameTypeId, VenueId venueId,
                               OrganizationId organizationId, PlayerId registeredPlayer,
                               Set<OrganizationId> draftsOf, Page page) {

    public TournamentSearch {
        Objects.requireNonNull(draftsOf, "draftsOf");
        Objects.requireNonNull(page, "page");
        draftsOf = Set.copyOf(draftsOf);
    }
}
