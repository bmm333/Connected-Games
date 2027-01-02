package com.connectedgames.catalog.domain.gametype;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

public record SensorList(List<Sensor> sensors) {

    public static final int MAX_SENSORS = 16;

    public SensorList {
        Objects.requireNonNull(sensors, "sensors");
        sensors = List.copyOf(sensors);
        if (sensors.size() > MAX_SENSORS) {
            throw new IllegalArgumentException("A game type has at most " + MAX_SENSORS + " sensors");
        }
        Set<String> names = new HashSet<>();
        for (Sensor sensor : sensors) {
            if (!names.add(sensor.name().toLowerCase(Locale.ROOT))) {
                throw new IllegalArgumentException("Two sensors are named " + sensor.name());
            }
        }
    }
}
