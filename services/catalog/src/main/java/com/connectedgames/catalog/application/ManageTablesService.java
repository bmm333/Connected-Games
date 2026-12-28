package com.connectedgames.catalog.application;

import java.util.UUID;
import java.util.function.Supplier;
import java.util.random.RandomGenerator;

import com.connectedgames.catalog.application.port.in.Caller;
import com.connectedgames.catalog.application.port.in.ManageTablesUseCase;
import com.connectedgames.catalog.application.port.in.NewTable;
import com.connectedgames.catalog.application.port.out.GameTypeRepository;
import com.connectedgames.catalog.application.port.out.TableRepository;
import com.connectedgames.catalog.application.port.out.VenueRepository;
import com.connectedgames.catalog.domain.table.QrCode;
import com.connectedgames.catalog.domain.table.Table;
import com.connectedgames.catalog.domain.table.TableId;
import com.connectedgames.catalog.domain.table.TableStatus;
import com.connectedgames.catalog.domain.venue.VenueId;

public final class ManageTablesService implements ManageTablesUseCase {

    private final VenueRepository venues;
    private final TableRepository tables;
    private final GameTypeRepository gameTypes;
    private final Supplier<UUID> ids;
    private final RandomGenerator random;

    public ManageTablesService(VenueRepository venues, TableRepository tables, GameTypeRepository gameTypes,
                               Supplier<UUID> ids, RandomGenerator random) {
        this.venues = venues;
        this.tables = tables;
        this.gameTypes = gameTypes;
        this.ids = ids;
        this.random = random;
    }

    @Override
    public Table create(Caller caller, VenueId venueId, NewTable request) {
        Access.requireManagerOf(caller, venueId);
        if (venues.findById(venueId).isEmpty()) {
            throw new NotFoundException("Venue " + venueId.value() + " does not exist");
        }
        if (gameTypes.findById(request.gameTypeId()).isEmpty()) {
            throw new InvalidRequestException("Game type " + request.gameTypeId().value() + " does not exist");
        }
        Table table = newTable(venueId, request);
        if (tables.existsByVenueAndName(venueId, table.name())) {
            throw new ConflictException("The venue already has a table named " + table.name());
        }
        tables.save(table);
        return table;
    }

    private Table newTable(VenueId venueId, NewTable request) {
        try {
            return new Table(new TableId(ids.get()), venueId, request.name(), freeCode(), request.gameTypeId(),
                    TableStatus.FREE);
        } catch (IllegalArgumentException e) {
            throw new InvalidRequestException(e.getMessage());
        }
    }

    private QrCode freeCode() {
        QrCode code = QrCode.random(random);
        while (tables.findByCode(code).isPresent()) {
            code = QrCode.random(random);
        }
        return code;
    }
}
