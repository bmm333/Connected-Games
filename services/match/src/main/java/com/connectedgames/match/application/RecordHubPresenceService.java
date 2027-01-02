package com.connectedgames.match.application;

import java.time.Clock;

import com.connectedgames.match.application.port.in.RecordHubPresenceUseCase;
import com.connectedgames.match.application.port.out.HubStateRepository;
import com.connectedgames.match.domain.VenueId;

public final class RecordHubPresenceService implements RecordHubPresenceUseCase {

    private final HubStateRepository hubs;
    private final Clock clock;

    public RecordHubPresenceService(HubStateRepository hubs, Clock clock) {
        this.hubs = hubs;
        this.clock = clock;
    }

    @Override
    public void record(VenueId venueId, boolean online) {
        hubs.recordPresence(venueId, online, clock.instant());
    }
}
