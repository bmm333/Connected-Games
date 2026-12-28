package com.connectedgames.catalog.application;

import com.connectedgames.catalog.application.port.out.TableRepository;
import com.connectedgames.catalog.domain.gametype.GameTypeId;
import com.connectedgames.catalog.domain.table.QrCode;
import com.connectedgames.catalog.domain.table.Table;
import com.connectedgames.catalog.domain.table.TableId;
import com.connectedgames.catalog.domain.venue.VenueId;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

class InMemoryTableRepository implements TableRepository{
    private final List<Table> tables=new ArrayList<>();
    void add(Table table) { tables.add(table); }
    @Override
    public Optional<Table> findByIdForUpdate(TableId id)
    {
        return tables.stream().filter(t -> t.id().equals(id)).findFirst();
    }
    @Override
    public Optional<Table> findByCode(QrCode code)
    {
        return tables.stream().filter(t -> t.code().equals(code)).findFirst();
    }
    @Override
    public List<Table> findByVenue(VenueId venueId)
    {
        return tables.stream().filter( t -> t.venueId().equals(venueId)).toList();
    }
    @Override
    public boolean existsByVenueAndName(VenueId venueId, String name)
    {
        return tables.stream().anyMatch(t -> t.venueId().equals(venueId) && t.name().equals(name));
    }
    @Override
    public boolean existsByGameType(GameTypeId gameTypeId)
    {
        return tables.stream().anyMatch(t -> t.gameTypeId().equals(gameTypeId));
    }
    @Override
    public boolean existsByVenue(VenueId venueId)
    {
        return tables.stream().anyMatch(t -> t.venueId().equals(venueId));
    }
    @Override
    public void save(Table table)
    {
        delete(table.id());
        tables.add(table);
    }
    @Override
    public void delete(TableId id)
    {
        tables.removeIf(t -> t.id().equals(id));
    }

}
