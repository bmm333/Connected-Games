package com.connectedgames.tournament.application;

import java.util.Comparator;
import java.util.List;

import com.connectedgames.tournament.application.port.in.Caller;
import com.connectedgames.tournament.application.port.in.MatchFilter;
import com.connectedgames.tournament.application.port.in.Page;
import com.connectedgames.tournament.application.port.in.QueryTournamentsUseCase;
import com.connectedgames.tournament.application.port.in.TournamentFilter;
import com.connectedgames.tournament.application.port.out.TournamentRepository;
import com.connectedgames.tournament.application.port.out.TournamentSearch;
import com.connectedgames.tournament.domain.ParticipantId;
import com.connectedgames.tournament.domain.PlayerId;
import com.connectedgames.tournament.domain.TournamentId;
import com.connectedgames.tournament.domain.TournamentMatchId;
import com.connectedgames.tournament.domain.bracket.UnknownTournamentMatchException;
import com.connectedgames.tournament.domain.match.TournamentMatch;
import com.connectedgames.tournament.domain.registration.Registration;
import com.connectedgames.tournament.domain.standing.Standing;
import com.connectedgames.tournament.domain.tournament.Tournament;

public final class QueryTournamentsService implements QueryTournamentsUseCase {

    private final TournamentRepository tournaments;

    public QueryTournamentsService(TournamentRepository tournaments) {
        this.tournaments = tournaments;
    }

    @Override
    public Tournament get(Caller caller, TournamentId id) {
        return Access.load(tournaments, caller, id);
    }

    @Override
    public List<Tournament> list(Caller caller, TournamentFilter filter) {
        PlayerId registeredPlayer = null;
        if (filter.mine()) {
            if (caller.playerId() == null) {
                return List.of();
            }
            registeredPlayer = caller.playerId();
        }
        return tournaments.search(new TournamentSearch(filter.status(), filter.gameTypeId(), filter.venueId(),
                filter.organizationId(), registeredPlayer, caller.managerOf(), filter.page()));
    }

    @Override
    public List<Registration> registrations(Caller caller, TournamentId id, Page page) {
        return page.slice(Access.load(tournaments, caller, id).registrations().stream()
                .sorted(Comparator.comparing(Registration::registeredAt))
                .toList());
    }

    @Override
    public List<TournamentMatch> matches(Caller caller, TournamentId id, MatchFilter filter) {
        Tournament tournament = Access.load(tournaments, caller, id);
        if (tournament.bracket() == null) {
            return List.of();
        }
        return filter.page().slice(tournament.bracket().matches().stream()
                .filter(match -> filter.round() == null || match.round() == filter.round())
                .filter(match -> filter.status() == null || match.status() == filter.status())
                .filter(match -> filter.participantId() == null || plays(match, filter.participantId()))
                .sorted(Comparator.comparingInt(TournamentMatch::round).thenComparingInt(TournamentMatch::slot))
                .toList());
    }

    @Override
    public TournamentMatch match(Caller caller, TournamentId id, TournamentMatchId matchId) {
        Tournament tournament = Access.load(tournaments, caller, id);
        if (tournament.bracket() == null) {
            throw new UnknownTournamentMatchException(matchId);
        }
        return tournament.bracket().find(matchId).orElseThrow(() -> new UnknownTournamentMatchException(matchId));
    }

    @Override
    public List<Standing> standings(Caller caller, TournamentId id) {
        return Access.load(tournaments, caller, id).standings();
    }

    private static boolean plays(TournamentMatch match, ParticipantId participantId) {
        return (match.red() != null && match.red().id().equals(participantId))
                || (match.blue() != null && match.blue().id().equals(participantId));
    }
}
