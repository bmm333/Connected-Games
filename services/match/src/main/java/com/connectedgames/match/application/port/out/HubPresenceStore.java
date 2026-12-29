package com.connectedgames.match.application.port.out;

import com.connectedgames.match.domain.VenueId;

public interface HubPresenceStore {

    void record(VenueId venueId, boolean online);

    boolean isOnline(VenueId venueId);
}
