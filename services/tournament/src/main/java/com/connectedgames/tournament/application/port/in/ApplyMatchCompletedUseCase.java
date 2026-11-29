package com.connectedgames.tournament.application.port.in;

public interface ApplyMatchCompletedUseCase {

    MatchCompletedResult apply(CompletedMatch event);
}
