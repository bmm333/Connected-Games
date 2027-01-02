package com.connectedgames.catalog.application.port.in;

import com.connectedgames.catalog.domain.gametype.GameMode;

public record NewGameType(String name, GameMode mode, int participantsPerSide, int pointsToWin) {
}
