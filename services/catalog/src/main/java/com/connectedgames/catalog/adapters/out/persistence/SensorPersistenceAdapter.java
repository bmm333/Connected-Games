package com.connectedgames.catalog.adapters.out.persistence;

import com.connectedgames.catalog.application.port.out.SensorRepository;
import com.connectedgames.catalog.domain.gametype.GameTypeId;
import com.connectedgames.catalog.domain.gametype.Sensor;
import com.connectedgames.catalog.domain.gametype.SensorList;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.stream.IntStream;

@Component
class SensorPersistenceAdapter implements SensorRepository {

    private final SensorJpaRepository jpa;

    SensorPersistenceAdapter(SensorJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public List<Sensor> findByGameType(GameTypeId gameTypeId) {
        return jpa.findByGameTypeIdOrderByOrdinal(gameTypeId.value()).stream().map(SensorEntity::toDomain).toList();
    }

    @Override
    public void replace(GameTypeId gameTypeId, SensorList sensors) {
        jpa.deleteByGameTypeId(gameTypeId.value());
        List<Sensor> list = sensors.sensors();
        jpa.saveAllAndFlush(IntStream.range(0, list.size())
                .mapToObj(i -> SensorEntity.of(gameTypeId.value(), i, list.get(i)))
                .toList());
    }
}
