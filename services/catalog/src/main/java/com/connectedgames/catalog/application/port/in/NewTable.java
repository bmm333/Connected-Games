package com.connectedgames.catalog.application.port.in;

import java.util.Objects;

import com.connectedgames.catalog.domain.gametype.GameTypeId;

public record NewTable(String name, GameTypeId gameTypeId) {

    public NewTable {
        Objects.requireNonNull(gameTypeId, "gameTypeId");
    }
}
