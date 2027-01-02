package com.connectedgames.tournament.application.port.in;

import java.util.List;

import com.connectedgames.tournament.domain.TournamentId;
import com.connectedgames.tournament.domain.TournamentMatchId;
import com.connectedgames.tournament.domain.match.RejectedResult;
import com.connectedgames.tournament.domain.match.TournamentMatch;
import com.connectedgames.tournament.domain.registration.Registration;
import com.connectedgames.tournament.domain.standing.Standing;
import com.connectedgames.tournament.domain.tournament.Tournament;

public interface QueryTournamentsUseCase {

    Tournament get(Caller caller, TournamentId id);

    List<Tournament> list(Caller caller, TournamentFilter filter);

    List<Registration> registrations(Caller caller, TournamentId id, Page page);

    List<TournamentMatch> matches(Caller caller, TournamentId id, MatchFilter filter);

    TournamentMatch match(Caller caller, TournamentId id, TournamentMatchId matchId);

    List<Standing> standings(Caller caller, TournamentId id);

    List<RejectedResult> rejectedResults(Caller caller, TournamentId id, Page page);
}
