package com.connectedgames.tournament.application.port.in;

import com.connectedgames.tournament.domain.TournamentId;

public sealed interface MatchCompletedResult {

    record Applied(TournamentId tournamentId) implements MatchCompletedResult {
    }

    record Unchanged(TournamentId tournamentId) implements MatchCompletedResult {
    }

    record Ignored(String reason) implements MatchCompletedResult {
    }

    record Discarded(String reason) implements MatchCompletedResult {
    }
}
