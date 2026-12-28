package com.connectedgames.catalog.application;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.connectedgames.catalog.application.port.out.SensorRepository;
import com.connectedgames.catalog.domain.gametype.GameTypeId;
import com.connectedgames.catalog.domain.gametype.Sensor;
import com.connectedgames.catalog.domain.gametype.SensorList;

class InMemorySensorRepository implements SensorRepository {

    private final Map<GameTypeId, List<Sensor>> sensors = new HashMap<>();

    @Override
    public List<Sensor> findByGameType(GameTypeId gameTypeId) {
        return sensors.getOrDefault(gameTypeId, List.of());
    }

    @Override
    public void replace(GameTypeId gameTypeId, SensorList list) {
        sensors.put(gameTypeId, list.sensors());
    }
}
