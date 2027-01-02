package com.connectedgames.match.application.port.in;

import java.util.List;

import com.connectedgames.match.domain.hub.HubState;

public interface ListHubStatesUseCase {

    List<HubState> listHubStates(Caller caller);
}
