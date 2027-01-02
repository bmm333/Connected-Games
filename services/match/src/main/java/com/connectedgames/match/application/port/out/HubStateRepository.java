package com.connectedgames.match.application.port.out;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import com.connectedgames.match.domain.VenueId;
import com.connectedgames.match.domain.hub.HubState;
import com.connectedgames.match.domain.hub.HubStatus;

public interface HubStateRepository {

    void recordPresence(VenueId venueId, boolean online, Instant at);

    void recordStatus(VenueId venueId, HubStatus status, Instant at);

    Optional<HubState> findByVenue(VenueId venueId);

    List<HubState> findAll();
}
