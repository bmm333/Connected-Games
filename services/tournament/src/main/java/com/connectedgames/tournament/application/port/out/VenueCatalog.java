package com.connectedgames.tournament.application.port.out;

import java.util.Optional;

import com.connectedgames.tournament.domain.OrganizationId;
import com.connectedgames.tournament.domain.VenueId;

public interface VenueCatalog {

    Optional<OrganizationId> organizationOf(VenueId venue);
}
