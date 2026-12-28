package com.connectedgames.catalog.domain.table;

import com.connectedgames.catalog.domain.gametype.GameTypeId;
import com.connectedgames.catalog.domain.venue.VenueId;

import java.util.Objects;

public record Table(TableId id,VenueId venueId,String name,QrCode code,GameTypeId gameTypeId,TableStatus status) {
    public static final int MAX_NAME_LENGTH = 60;

    public Table{
        Objects.requireNonNull(id,"id");
        Objects.requireNonNull(venueId,"venueId");
        Objects.requireNonNull(code,"code");
        Objects.requireNonNull(gameTypeId,"gameTypeId");
        Objects.requireNonNull(status,"status");
        if(name==null||name.isBlank()) throw new IllegalArgumentException("Name of table is mandatory");
        name = name.strip();
        if(name.codePointCount(0, name.length()) > MAX_NAME_LENGTH)
            throw new IllegalArgumentException("Name of table is longer than " + MAX_NAME_LENGTH + " characters");
        if(name.chars().anyMatch(Character::isISOControl))
            throw new IllegalArgumentException("Name of table has control characters");
    }

    public boolean isAvailable()
    {
        return status==TableStatus.FREE;
    }

    public boolean isInUse() {
        return status == TableStatus.OCCUPIED;
    }

    public Table renamed(String newName) {
        return new Table(id, venueId, newName, code, gameTypeId, status);
    }

    public Table withGameType(GameTypeId newGameTypeId) {
        return new Table(id, venueId, name, code, newGameTypeId, status);
    }

    public Table withStatus(TableStatus newStatus) {
        return new Table(id, venueId, name, code, gameTypeId, newStatus);
    }
}
