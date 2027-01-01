package com.connectedgames.tournament.application.port.in;

import java.util.Map;
import java.util.Objects;
import java.util.Set;

import com.connectedgames.tournament.domain.OrganizationId;
import com.connectedgames.tournament.domain.PlayerId;
import com.connectedgames.tournament.domain.VenueId;

public record Caller(Map<VenueId, OrganizationId> managedVenues, boolean platformAdmin, PlayerId playerId) {

    public Caller {
        Objects.requireNonNull(managedVenues, "managedVenues");
        managedVenues = Map.copyOf(managedVenues);
    }

    public boolean manages(OrganizationId organization, VenueId venue) {
        return platformAdmin || organization.equals(managedVenues.get(venue));
    }

    public boolean managesAll(OrganizationId organization, Set<VenueId> venues) {
        return platformAdmin || (!venues.isEmpty() && venues.stream().allMatch(venue -> manages(organization, venue)));
    }

    public boolean managesAny(OrganizationId organization, Set<VenueId> venues) {
        return platformAdmin || venues.stream().anyMatch(venue -> manages(organization, venue));
    }

    public boolean is(PlayerId other) {
        return playerId != null && playerId.equals(other);
    }
}
