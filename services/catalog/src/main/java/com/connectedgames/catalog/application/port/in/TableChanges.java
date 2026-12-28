package com.connectedgames.catalog.application.port.in;

import java.util.Objects;
import java.util.Optional;

import com.connectedgames.catalog.domain.gametype.GameTypeId;
import com.connectedgames.catalog.domain.table.TableStatus;

public record TableChanges(Optional<String> name, Optional<GameTypeId> gameTypeId, Optional<TableStatus> status) {

    public TableChanges {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(gameTypeId, "gameTypeId");
        Objects.requireNonNull(status, "status");
    }

    public boolean isEmpty() {
        return name.isEmpty() && gameTypeId.isEmpty() && status.isEmpty();
    }
}
