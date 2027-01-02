package com.connectedgames.match.application;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.connectedgames.match.application.port.out.HubStateRepository;
import com.connectedgames.match.domain.VenueId;
import com.connectedgames.match.domain.hub.HubState;
import com.connectedgames.match.domain.hub.HubStatus;

class InMemoryHubStates implements HubStateRepository {

    private final Map<VenueId, HubState> states = new HashMap<>();

    @Override
    public void recordPresence(VenueId venueId, boolean online, Instant at) {
        HubState state = states.get(venueId);
        if (state == null) {
            states.put(venueId, new HubState(venueId, online, at, null, null));
        } else if (state.online() != online) {
            states.put(venueId, new HubState(venueId, online, at, state.lastStatusAt(), state.status()));
        }
    }

    @Override
    public void recordStatus(VenueId venueId, HubStatus status, Instant at) {
        HubState state = states.get(venueId);
        if (state == null) {
            states.put(venueId, new HubState(venueId, false, at, at, status));
        } else if (state.lastStatusAt() == null || !state.lastStatusAt().isAfter(at)) {
            states.put(venueId, new HubState(venueId, state.online(), state.since(), at, status));
        }
    }

    @Override
    public Optional<HubState> findByVenue(VenueId venueId) {
        return Optional.ofNullable(states.get(venueId));
    }

    @Override
    public List<HubState> findAll() {
        return new ArrayList<>(states.values());
    }
}
