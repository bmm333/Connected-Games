package com.connectedgames.catalog.application.port.in;

import java.util.Objects;
import java.util.Set;

import com.connectedgames.catalog.domain.venue.VenueId;

public record Caller(Set<VenueId> managedVenues, boolean gameAdmin, boolean platformAdmin) {

    public Caller {
        Objects.requireNonNull(managedVenues, "managedVenues");
        managedVenues = Set.copyOf(managedVenues);
    }

    public boolean manages(VenueId venueId) {
        return managedVenues.contains(venueId);
    }
}
