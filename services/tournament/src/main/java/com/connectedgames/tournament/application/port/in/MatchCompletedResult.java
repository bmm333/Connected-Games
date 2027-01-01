package com.connectedgames.tournament.application.port.in;

import com.connectedgames.tournament.domain.TournamentId;
import com.connectedgames.tournament.domain.match.RejectionReason;

public sealed interface MatchCompletedResult {

    record Applied(TournamentId tournamentId) implements MatchCompletedResult {
    }

    record Unchanged(TournamentId tournamentId) implements MatchCompletedResult {
    }

    record Rejected(TournamentId tournamentId, RejectionReason reason) implements MatchCompletedResult {
    }

    record Ignored(String reason) implements MatchCompletedResult {
    }

    record Discarded(String reason) implements MatchCompletedResult {
    }
}
