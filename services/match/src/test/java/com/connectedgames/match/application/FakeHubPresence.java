package com.connectedgames.match.application;

import java.util.HashMap;
import java.util.Map;

import com.connectedgames.match.application.port.out.HubPresenceStore;
import com.connectedgames.match.domain.VenueId;

class FakeHubPresence implements HubPresenceStore {

    private final Map<VenueId, Boolean> online = new HashMap<>();

    @Override
    public void record(VenueId venueId, boolean isOnline) {
        online.put(venueId, isOnline);
    }

    @Override
    public boolean isOnline(VenueId venueId) {
        return online.getOrDefault(venueId, false);
    }
}
