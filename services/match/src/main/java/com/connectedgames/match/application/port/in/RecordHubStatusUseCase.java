package com.connectedgames.match.application.port.in;

import com.connectedgames.match.domain.VenueId;
import com.connectedgames.match.domain.hub.HubStatus;

public interface RecordHubStatusUseCase {

    void record(VenueId venueId, HubStatus status);
}
