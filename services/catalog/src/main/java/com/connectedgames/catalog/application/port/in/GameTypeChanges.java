package com.connectedgames.catalog.application.port.in;

import java.util.Objects;
import java.util.Optional;

public record GameTypeChanges(Optional<String> name, Optional<Integer> pointsToWin) {

    public GameTypeChanges {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(pointsToWin, "pointsToWin");
    }

    public boolean isEmpty() {
        return name.isEmpty() && pointsToWin.isEmpty();
    }
}
