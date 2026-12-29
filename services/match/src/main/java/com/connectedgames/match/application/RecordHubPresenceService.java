package com.connectedgames.match.application;

import com.connectedgames.match.application.port.in.RecordHubPresenceUseCase;
import com.connectedgames.match.application.port.out.HubPresenceStore;
import com.connectedgames.match.domain.VenueId;

public final class RecordHubPresenceService implements RecordHubPresenceUseCase {

    private final HubPresenceStore hubs;

    public RecordHubPresenceService(HubPresenceStore hubs) {
        this.hubs = hubs;
    }

    @Override
    public void record(VenueId venueId, boolean online) {
        hubs.record(venueId, online);
    }
}
