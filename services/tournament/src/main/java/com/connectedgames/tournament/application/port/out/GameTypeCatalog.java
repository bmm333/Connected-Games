package com.connectedgames.tournament.application.port.out;

import java.util.OptionalInt;

import com.connectedgames.tournament.domain.GameTypeId;

public interface GameTypeCatalog {

    OptionalInt participantsPerSide(GameTypeId id);
}
