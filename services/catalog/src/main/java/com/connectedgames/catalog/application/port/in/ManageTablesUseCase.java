package com.connectedgames.catalog.application.port.in;

import com.connectedgames.catalog.domain.table.Table;
import com.connectedgames.catalog.domain.venue.VenueId;

public interface ManageTablesUseCase {

    Table create(Caller caller, VenueId venueId, NewTable table);
}
