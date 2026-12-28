package com.connectedgames.catalog.application.port.in;

import com.connectedgames.catalog.domain.table.Table;
import com.connectedgames.catalog.domain.table.TableId;
import com.connectedgames.catalog.domain.venue.VenueId;

public interface ManageTablesUseCase {

    Table create(Caller caller, VenueId venueId, NewTable table);

    Table update(Caller caller, TableId tableId, TableChanges changes);

    void delete(Caller caller, TableId tableId);
}
