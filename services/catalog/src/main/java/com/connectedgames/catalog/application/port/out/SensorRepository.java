package com.connectedgames.catalog.application.port.out;

import java.util.List;

import com.connectedgames.catalog.domain.gametype.GameTypeId;
import com.connectedgames.catalog.domain.gametype.Sensor;
import com.connectedgames.catalog.domain.gametype.SensorList;

public interface SensorRepository {

    List<Sensor> findByGameType(GameTypeId gameTypeId);

    void replace(GameTypeId gameTypeId, SensorList sensors);
}
