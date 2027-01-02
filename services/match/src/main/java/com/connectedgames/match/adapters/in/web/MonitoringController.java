package com.connectedgames.match.adapters.in.web;

import java.util.List;
import java.util.UUID;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import com.connectedgames.match.adapters.in.web.WebResponses.HubStateResponse;
import com.connectedgames.match.adapters.in.web.WebResponses.TableActivityResponse;
import com.connectedgames.match.application.port.in.GetHubStateUseCase;
import com.connectedgames.match.application.port.in.GetTablesActivityUseCase;
import com.connectedgames.match.application.port.in.ListHubStatesUseCase;
import com.connectedgames.match.domain.VenueId;

@RestController
class MonitoringController {

    private final GetHubStateUseCase getHubState;
    private final GetTablesActivityUseCase getTablesActivity;
    private final ListHubStatesUseCase listHubStates;

    MonitoringController(GetHubStateUseCase getHubState, GetTablesActivityUseCase getTablesActivity,
                         ListHubStatesUseCase listHubStates) {
        this.getHubState = getHubState;
        this.getTablesActivity = getTablesActivity;
        this.listHubStates = listHubStates;
    }

    @GetMapping("/venues/{venueId}/hub")
    HubStateResponse hub(@AuthenticationPrincipal Jwt token, @PathVariable UUID venueId) {
        return HubStateResponse.from(getHubState.getHubState(CallerResolver.of(token), new VenueId(venueId)));
    }

    @GetMapping("/venues/{venueId}/tables/activity")
    List<TableActivityResponse> tablesActivity(@AuthenticationPrincipal Jwt token, @PathVariable UUID venueId) {
        return getTablesActivity.getTablesActivity(CallerResolver.of(token), new VenueId(venueId)).stream()
                .map(TableActivityResponse::from)
                .toList();
    }

    @GetMapping("/hubs")
    List<HubStateResponse> hubs(@AuthenticationPrincipal Jwt token) {
        return listHubStates.listHubStates(CallerResolver.of(token)).stream()
                .map(HubStateResponse::from)
                .toList();
    }
}
