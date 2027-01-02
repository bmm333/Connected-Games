package com.connectedgames.match.application;

import java.time.Clock;

import com.connectedgames.match.application.port.in.RecordHubStatusUseCase;
import com.connectedgames.match.application.port.out.HubStateRepository;
import com.connectedgames.match.domain.VenueId;
import com.connectedgames.match.domain.hub.HubStatus;

public final class RecordHubStatusService implements RecordHubStatusUseCase {

    private final HubStateRepository hubs;
    private final Clock clock;

    public RecordHubStatusService(HubStateRepository hubs, Clock clock) {
        this.hubs = hubs;
        this.clock = clock;
    }

    @Override
    public void record(VenueId venueId, HubStatus status) {
        hubs.recordStatus(venueId, status, clock.instant());
    }
}
