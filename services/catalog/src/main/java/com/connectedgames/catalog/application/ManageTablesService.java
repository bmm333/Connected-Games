package com.connectedgames.catalog.application;

import java.util.UUID;
import java.util.function.Supplier;
import java.util.random.RandomGenerator;

import com.connectedgames.catalog.application.port.in.Caller;
import com.connectedgames.catalog.application.port.in.ManageTablesUseCase;
import com.connectedgames.catalog.application.port.in.NewTable;
import com.connectedgames.catalog.application.port.in.TableChanges;
import com.connectedgames.catalog.application.port.out.GameTypeRepository;
import com.connectedgames.catalog.application.port.out.LiveMatches;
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
    private final LiveMatches liveMatches;
    private final Supplier<UUID> ids;
    private final RandomGenerator random;

    public ManageTablesService(VenueRepository venues, TableRepository tables, GameTypeRepository gameTypes,
                               LiveMatches liveMatches, Supplier<UUID> ids, RandomGenerator random) {
        this.venues = venues;
        this.tables = tables;
        this.gameTypes = gameTypes;
        this.liveMatches = liveMatches;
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

    @Override
    public Table update(Caller caller, TableId tableId, TableChanges changes) {
        Table table = managedTable(caller, tableId);
        if (changes.isEmpty()) {
            throw new InvalidRequestException("Nothing to change");
        }
        if (changes.status().filter(status -> status == TableStatus.OCCUPIED).isPresent()) {
            throw new InvalidRequestException("A table becomes OCCUPIED only through a match");
        }
        Table changed = changed(table, changes);
        if (!changed.gameTypeId().equals(table.gameTypeId())) {
            if (gameTypes.findById(changed.gameTypeId()).isEmpty()) {
                throw new InvalidRequestException("Game type " + changed.gameTypeId().value() + " does not exist");
            }
            requireNotInUse(table, "A table in use cannot change game");
        }
        if (!changed.name().equals(table.name()) && tables.existsByVenueAndName(table.venueId(), changed.name())) {
            throw new ConflictException("The venue already has a table named " + changed.name());
        }
        tables.save(changed);
        return changed;
    }

    @Override
    public void delete(Caller caller, TableId tableId) {
        Table table = managedTable(caller, tableId);
        requireNotInUse(table, "A table in use cannot be deleted");
        tables.delete(table.id());
    }

    private void requireNotInUse(Table table, String refusal) {
        if (table.isInUse() || liveMatches.isPlaying(table.id())) {
            throw new ConflictException(refusal);
        }
    }

    private Table managedTable(Caller caller, TableId tableId) {
        Table table = tables.findByIdForUpdate(tableId)
                .orElseThrow(() -> new NotFoundException("Table " + tableId.value() + " does not exist"));
        Access.requireManagerOf(caller, table.venueId());
        return table;
    }

    private static Table changed(Table table, TableChanges changes) {
        try {
            Table changed = changes.name().map(table::renamed).orElse(table);
            changed = changes.gameTypeId().map(changed::withGameType).orElse(changed);
            return changes.status().map(changed::withStatus).orElse(changed);
        } catch (IllegalArgumentException e) {
            throw new InvalidRequestException(e.getMessage());
        }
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
