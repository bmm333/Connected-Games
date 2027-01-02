package com.connectedgames.match.application.port.in;

import com.connectedgames.match.domain.VenueId;
import com.connectedgames.match.domain.hub.HubState;

public interface GetHubStateUseCase {

    HubState getHubState(Caller caller, VenueId venueId);
}
