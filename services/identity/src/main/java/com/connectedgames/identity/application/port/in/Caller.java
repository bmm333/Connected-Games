package com.connectedgames.identity.application.port.in;

import java.util.Objects;
import java.util.Set;
import java.util.UUID;

public record Caller(Set<UUID> managedVenues, boolean platformAdmin) {

    public Caller {
        Objects.requireNonNull(managedVenues, "managedVenues");
        managedVenues = Set.copyOf(managedVenues);
    }

    public boolean manages(UUID venueId) {
        return platformAdmin || managedVenues.contains(venueId);
    }
}
