package com.connectedgames.catalog.application.port.in;

import java.util.List;

import com.connectedgames.catalog.domain.gametype.GameType;
import com.connectedgames.catalog.domain.gametype.GameTypeId;
import com.connectedgames.catalog.domain.gametype.Sensor;

public interface ManageGameTypesUseCase {

    GameType create(Caller caller, NewGameType gameType);

    GameType update(Caller caller, GameTypeId gameTypeId, GameTypeChanges changes);

    void delete(Caller caller, GameTypeId gameTypeId);

    List<Sensor> replaceSensors(Caller caller, GameTypeId gameTypeId, List<Sensor> sensors);
}
