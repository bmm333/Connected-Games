package com.connectedgames.catalog.domain.gametype;

import java.util.Objects;

public record Sensor(String name, SensorKind kind, SensorSignal signal, Side side) {

    public static final int MAX_NAME_LENGTH = 40;

    public Sensor {
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(signal, "signal");
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Name of the sensor is mandatory");
        }
        name = name.strip();
        if (name.codePointCount(0, name.length()) > MAX_NAME_LENGTH) {
            throw new IllegalArgumentException("Name of the sensor is longer than " + MAX_NAME_LENGTH + " characters");
        }
        if (name.chars().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException("Name of the sensor has control characters");
        }
        if (signal == SensorSignal.SCORE && side == null) {
            throw new IllegalArgumentException("The score sensor " + name + " needs the side that gets the point");
        }
        if (signal != SensorSignal.SCORE && side != null) {
            throw new IllegalArgumentException("Only a score sensor has a side, not " + name);
        }
    }
}
