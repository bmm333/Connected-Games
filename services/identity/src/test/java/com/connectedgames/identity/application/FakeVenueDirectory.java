package com.connectedgames.identity.application;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.connectedgames.identity.application.port.out.CatalogUnavailableException;
import com.connectedgames.identity.application.port.out.VenueDirectory;

class FakeVenueDirectory implements VenueDirectory {

    private final Map<UUID, UUID> organizations = new HashMap<>();
    private boolean down;

    void add(UUID venueId, UUID organizationId) {
        organizations.put(venueId, organizationId);
    }

    void goDown() {
        down = true;
    }

    @Override
    public Optional<UUID> organizationOf(UUID venueId) {
        if (down) {
            throw new CatalogUnavailableException("The catalog does not answer", null);
        }
        return Optional.ofNullable(organizations.get(venueId));
    }
}
