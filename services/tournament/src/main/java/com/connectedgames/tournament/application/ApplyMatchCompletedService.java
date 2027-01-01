package com.connectedgames.tournament.application;

import java.time.Clock;
import java.util.Optional;

import com.connectedgames.tournament.application.port.in.ApplyMatchCompletedUseCase;
import com.connectedgames.tournament.application.port.in.CompletedMatch;
import com.connectedgames.tournament.application.port.in.MatchCompletedResult;
import com.connectedgames.tournament.application.port.out.RejectedResults;
import com.connectedgames.tournament.application.port.out.TournamentRepository;
import com.connectedgames.tournament.domain.ResultSource;
import com.connectedgames.tournament.domain.bracket.ResultNotAllowedException;
import com.connectedgames.tournament.domain.match.MatchTable;
import com.connectedgames.tournament.domain.match.Outcome;
import com.connectedgames.tournament.domain.match.RejectedResult;
import com.connectedgames.tournament.domain.match.RejectionReason;
import com.connectedgames.tournament.domain.match.TournamentMatch;
import com.connectedgames.tournament.domain.tournament.Tournament;
import com.connectedgames.tournament.domain.tournament.TournamentConflictException;

public final class ApplyMatchCompletedService implements ApplyMatchCompletedUseCase {

    private final TournamentRepository tournaments;
    private final RejectedResults rejected;
    private final Clock clock;

    public ApplyMatchCompletedService(TournamentRepository tournaments, RejectedResults rejected, Clock clock) {
        this.tournaments = tournaments;
        this.rejected = rejected;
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
        TournamentMatch match = tournament.bracket().find(event.tournamentMatchId()).orElseThrow();
        if (tournament.organizationId().equals(event.tenantId()) && alreadyRecorded(match, event)) {
            return new MatchCompletedResult.Unchanged(tournament.id());
        }
        Optional<RejectionReason> earlier = rejected.reasonOf(event.matchId());
        if (earlier.isPresent()) {
            return new MatchCompletedResult.Rejected(tournament.id(), earlier.get());
        }
        Optional<RejectionReason> reason = rejectionOf(tournament, match, event);
        if (reason.isPresent()) {
            return reject(tournament, event, reason.get());
        }
        try {
            Outcome outcome = new Outcome(event.winnerSide(), event.redScore(), event.blueScore(),
                    ResultSource.MATCH, event.matchId(), event.endedAt(), match.table());
            Tournament updated = tournament.recordResult(event.tournamentMatchId(), outcome, clock.instant());
            if (updated.equals(tournament)) {
                return new MatchCompletedResult.Unchanged(tournament.id());
            }
            tournaments.save(updated);
            return new MatchCompletedResult.Applied(tournament.id());
        } catch (ResultNotAllowedException e) {
            return reject(tournament, event, RejectionReason.ALREADY_PLAYED);
        } catch (IllegalArgumentException | TournamentConflictException e) {
            return new MatchCompletedResult.Discarded(e.getMessage());
        }
    }

    private MatchCompletedResult reject(Tournament tournament, CompletedMatch event, RejectionReason reason) {
        rejected.add(tournament.id(), rejectedResult(event, reason));
        return new MatchCompletedResult.Rejected(tournament.id(), reason);
    }

    private static boolean alreadyRecorded(TournamentMatch match, CompletedMatch event) {
        Outcome outcome = match.outcome();
        return outcome != null && outcome.source() == ResultSource.MATCH && event.matchId().equals(outcome.matchId());
    }

    private static Optional<RejectionReason> rejectionOf(Tournament tournament, TournamentMatch match,
                                                         CompletedMatch event) {
        if (!tournament.organizationId().equals(event.tenantId())) {
            return Optional.of(RejectionReason.OTHER_TENANT);
        }
        if (match.outcome() != null && match.outcome().source() != ResultSource.MANUAL) {
            return Optional.of(RejectionReason.ALREADY_PLAYED);
        }
        if (match.table() == null) {
            return Optional.of(RejectionReason.NOT_ON_A_TABLE);
        }
        if (!match.table().equals(playedAt(event))) {
            return Optional.of(RejectionReason.OTHER_TABLE);
        }
        if (!tournament.setup().gameTypeId().equals(event.gameTypeId())) {
            return Optional.of(RejectionReason.OTHER_GAME);
        }
        if (!playedBy(match, event)) {
            return Optional.of(RejectionReason.OTHER_PARTICIPANTS);
        }
        return Optional.empty();
    }

    private static MatchTable playedAt(CompletedMatch event) {
        return event.venueId() == null || event.tableId() == null ? null
                : new MatchTable(event.venueId(), event.tableId());
    }

    private RejectedResult rejectedResult(CompletedMatch event, RejectionReason reason) {
        return new RejectedResult(event.matchId(), event.tournamentMatchId(), reason, event.venueId(),
                event.tableId(), event.gameTypeId(), event.winnerSide(), event.red(), event.blue(),
                event.redScore(), event.blueScore(), event.endedAt(), clock.instant());
    }

    private static boolean playedBy(TournamentMatch match, CompletedMatch event) {
        return match.red() != null && match.blue() != null
                && match.red().id().equals(event.red()) && match.blue().id().equals(event.blue());
    }
}
