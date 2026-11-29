package com.connectedgames.tournament.application;

import java.time.Clock;
import java.time.Instant;

import com.connectedgames.tournament.application.port.in.Caller;
import com.connectedgames.tournament.application.port.in.ManualResult;
import com.connectedgames.tournament.application.port.in.RecordResultUseCase;
import com.connectedgames.tournament.application.port.out.TournamentRepository;
import com.connectedgames.tournament.domain.ResultSource;
import com.connectedgames.tournament.domain.TournamentId;
import com.connectedgames.tournament.domain.TournamentMatchId;
import com.connectedgames.tournament.domain.match.Outcome;
import com.connectedgames.tournament.domain.match.TournamentMatch;
import com.connectedgames.tournament.domain.tournament.Tournament;

public final class RecordResultService implements RecordResultUseCase {

    private final TournamentRepository tournaments;
    private final Clock clock;

    public RecordResultService(TournamentRepository tournaments, Clock clock) {
        this.tournaments = tournaments;
        this.clock = clock;
    }

    @Override
    public TournamentMatch record(Caller caller, TournamentId id, TournamentMatchId matchId, ManualResult result) {
        Tournament tournament = Access.loadAsManager(tournaments, caller, id);
        Instant now = clock.instant();
        Outcome outcome = new Outcome(result.winnerSide(), result.redScore(), result.blueScore(),
                ResultSource.MANUAL, null, now);
        Tournament updated = tournament.recordResult(matchId, outcome, now);
        if (!updated.equals(tournament)) {
            tournaments.save(updated);
        }
        return updated.bracket().find(matchId).orElseThrow();
    }
}
