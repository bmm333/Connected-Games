package com.connectedgames.tournament.application;

import java.time.Clock;
import java.util.Optional;

import com.connectedgames.tournament.application.port.in.ApplyMatchCompletedUseCase;
import com.connectedgames.tournament.application.port.in.CompletedMatch;
import com.connectedgames.tournament.application.port.in.MatchCompletedResult;
import com.connectedgames.tournament.application.port.out.TournamentRepository;
import com.connectedgames.tournament.domain.ResultSource;
import com.connectedgames.tournament.domain.bracket.ResultNotAllowedException;
import com.connectedgames.tournament.domain.match.Outcome;
import com.connectedgames.tournament.domain.match.TournamentMatch;
import com.connectedgames.tournament.domain.tournament.Tournament;
import com.connectedgames.tournament.domain.tournament.TournamentConflictException;

public final class ApplyMatchCompletedService implements ApplyMatchCompletedUseCase {

    private final TournamentRepository tournaments;
    private final Clock clock;

    public ApplyMatchCompletedService(TournamentRepository tournaments, Clock clock) {
        this.tournaments = tournaments;
        this.clock = clock;
    }

    @Override
    public MatchCompletedResult apply(CompletedMatch event) {
        if (event.tournamentMatchId() == null) {
            return new MatchCompletedResult.Ignored("The match is not part of a tournament");
        }
        if (event.cancelled()) {
            return new MatchCompletedResult.Ignored("The match was cancelled");
        }
        Optional<Tournament> found = tournaments.findByTournamentMatchIdForUpdate(event.tournamentMatchId());
        if (found.isEmpty()) {
            return new MatchCompletedResult.Discarded("The tournament match does not exist");
        }
        Tournament tournament = found.get();
        if (!tournament.organizationId().equals(event.tenantId())) {
            return new MatchCompletedResult.Discarded("The tournament belongs to another organization");
        }
        TournamentMatch match = tournament.bracket().find(event.tournamentMatchId()).orElseThrow();
        if (!playedBy(match, event)) {
            return new MatchCompletedResult.Discarded("The participants are not those of the tournament match");
        }
        try {
            Outcome outcome = new Outcome(event.winnerSide(), event.redScore(), event.blueScore(),
                    ResultSource.MATCH, event.matchId(), event.endedAt());
            Tournament updated = tournament.recordResult(event.tournamentMatchId(), outcome, clock.instant());
            if (updated.equals(tournament)) {
                return new MatchCompletedResult.Unchanged(tournament.id());
            }
            tournaments.save(updated);
            return new MatchCompletedResult.Applied(tournament.id());
        } catch (IllegalArgumentException | ResultNotAllowedException | TournamentConflictException e) {
            return new MatchCompletedResult.Discarded(e.getMessage());
        }
    }

    private static boolean playedBy(TournamentMatch match, CompletedMatch event) {
        return match.red() != null && match.blue() != null
                && match.red().id().equals(event.red()) && match.blue().id().equals(event.blue());
    }
}
