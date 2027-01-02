package com.connectedgames.match.application;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

import com.connectedgames.match.application.port.in.Caller;
import com.connectedgames.match.application.port.in.GetHubStateUseCase;
import com.connectedgames.match.application.port.in.GetTablesActivityUseCase;
import com.connectedgames.match.application.port.in.ListHubStatesUseCase;
import com.connectedgames.match.application.port.out.HubStateRepository;
import com.connectedgames.match.application.port.out.TableActivityRepository;
import com.connectedgames.match.domain.VenueId;
import com.connectedgames.match.domain.hub.HubState;
import com.connectedgames.match.domain.match.TableActivity;

public final class MonitoringService implements GetHubStateUseCase, ListHubStatesUseCase, GetTablesActivityUseCase {

    private final HubStateRepository hubs;
    private final TableActivityRepository tables;
    private final Clock clock;

    public MonitoringService(HubStateRepository hubs, TableActivityRepository tables, Clock clock) {
        this.hubs = hubs;
        this.tables = tables;
        this.clock = clock;
    }

    @Override
    public HubState getHubState(Caller caller, VenueId venueId) {
        mustManage(caller, venueId);
        return hubs.findByVenue(venueId).map(state -> state.seenAt(clock.instant()))
                .orElseThrow(HubStateNotFoundException::new);
    }

    @Override
    public List<HubState> listHubStates(Caller caller) {
        if (!caller.platformAdmin()) {
            throw new NotAManagerException();
        }
        Instant now = clock.instant();
        return hubs.findAll().stream().map(state -> state.seenAt(now)).sorted(HubState.OFFLINE_FIRST).toList();
    }

    @Override
    public List<TableActivity> getTablesActivity(Caller caller, VenueId venueId) {
        mustManage(caller, venueId);
        return tables.findByVenue(venueId).stream().sorted(TableActivity.MOST_RECENT_FIRST).toList();
    }

    private static void mustManage(Caller caller, VenueId venueId) {
        if (!caller.manages(venueId)) {
            throw new NotAManagerException();
        }
    }
}
