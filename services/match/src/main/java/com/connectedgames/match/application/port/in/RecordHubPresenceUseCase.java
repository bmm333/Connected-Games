package com.connectedgames.match.application.port.in;

import com.connectedgames.match.domain.VenueId;

public interface RecordHubPresenceUseCase {

    void record(VenueId venueId, boolean online);
}
