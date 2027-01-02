package com.connectedgames.catalog.application.port.out;

import com.connectedgames.catalog.domain.gametype.GameTypeId;
import com.connectedgames.catalog.domain.table.QrCode;
import com.connectedgames.catalog.domain.table.Table;
import com.connectedgames.catalog.domain.table.TableId;
import com.connectedgames.catalog.domain.venue.VenueId;

import java.util.List;
import java.util.Optional;

public interface TableRepository{
    Optional<Table> findByIdForUpdate(TableId id);
    Optional<Table> findByCode(QrCode code);
    List<Table> findByVenue(VenueId venueId);
    boolean existsByVenueAndName(VenueId venueId, String name);
    boolean existsByGameType(GameTypeId gameTypeId);
    boolean existsByVenue(VenueId venueId);
    void save(Table table);
    void delete(TableId id);
}
