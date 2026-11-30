package com.connectedgames.tournament.application.port.in;

import com.connectedgames.tournament.domain.Side;

public record ManualResult(Side winnerSide,int redScore,int blueScore) {
}
