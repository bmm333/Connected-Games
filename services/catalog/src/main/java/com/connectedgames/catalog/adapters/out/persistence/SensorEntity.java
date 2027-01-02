package com.connectedgames.catalog.adapters.out.persistence;

import com.connectedgames.catalog.domain.gametype.Sensor;
import com.connectedgames.catalog.domain.gametype.SensorKind;
import com.connectedgames.catalog.domain.gametype.SensorSignal;
import com.connectedgames.catalog.domain.gametype.Side;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.util.UUID;

@Entity
@Table(name = "game_type_sensor")
class SensorEntity {

    @Id
    private UUID id;
    private UUID gameTypeId;
    private int ordinal;
    private String name;
    @Enumerated(EnumType.STRING)
    private SensorKind kind;
    @Enumerated(EnumType.STRING)
    private SensorSignal signal;
    @Enumerated(EnumType.STRING)
    private Side side;

    protected SensorEntity() {
    }

    static SensorEntity of(UUID gameTypeId, int ordinal, Sensor sensor) {
        SensorEntity entity = new SensorEntity();
        entity.id = UUID.randomUUID();
        entity.gameTypeId = gameTypeId;
        entity.ordinal = ordinal;
        entity.name = sensor.name();
        entity.kind = sensor.kind();
        entity.signal = sensor.signal();
        entity.side = sensor.side();
        return entity;
    }

    Sensor toDomain() {
        return new Sensor(name, kind, signal, side);
    }
}
