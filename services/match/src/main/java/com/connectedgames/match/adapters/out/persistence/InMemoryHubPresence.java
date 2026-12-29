package com.connectedgames.match.adapters.out.persistence;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Component;

import com.connectedgames.match.application.port.out.HubPresenceStore;
import com.connectedgames.match.domain.VenueId;

@Component
class InMemoryHubPresence implements HubPresenceStore {

    private final Map<VenueId, Boolean> online = new ConcurrentHashMap<>();

    @Override
    public void record(VenueId venueId, boolean isOnline) {
        online.put(venueId, isOnline);
    }

    @Override
    public boolean isOnline(VenueId venueId) {
        return online.getOrDefault(venueId, false);
    }
}
