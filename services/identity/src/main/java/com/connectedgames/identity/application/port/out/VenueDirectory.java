package com.connectedgames.identity.application.port.out;

import java.util.Optional;
import java.util.UUID;

public interface VenueDirectory {

    Optional<UUID> organizationOf(UUID venueId);
}
