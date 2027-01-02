package com.connectedgames.match.application.port.in;

import java.util.List;

import com.connectedgames.match.domain.VenueId;
import com.connectedgames.match.domain.match.TableActivity;

public interface GetTablesActivityUseCase {

    List<TableActivity> getTablesActivity(Caller caller, VenueId venueId);
}
